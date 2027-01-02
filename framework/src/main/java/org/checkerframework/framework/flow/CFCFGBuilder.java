package org.checkerframework.framework.flow;

import com.sun.source.tree.AssertTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.tree.JCTree;

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.UnderlyingAST;
import org.checkerframework.dataflow.cfg.builder.CFGBuilder;
import org.checkerframework.dataflow.cfg.builder.CFGTranslationPhaseOne;
import org.checkerframework.dataflow.cfg.builder.CFGTranslationPhaseThree;
import org.checkerframework.dataflow.cfg.builder.CFGTranslationPhaseTwo;
import org.checkerframework.dataflow.cfg.builder.PhaseOneResult;
import org.checkerframework.framework.source.AssumeAssertions;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * A control-flow graph builder (see {@link CFGBuilder}) that knows about the Checker Framework
 * annotations and their representation as {@link AnnotatedTypeMirror}s.
 */
public class CFCFGBuilder extends CFGBuilder {
    /** This class should never be instantiated. Protected to still allow subclasses. */
    protected CFCFGBuilder() {}

    /** Build the control flow graph of some code. */
    public static ControlFlowGraph build(
            CompilationUnitTree root,
            UnderlyingAST underlyingAST,
            BaseTypeChecker checker,
            AnnotatedTypeFactory atypeFactory,
            ProcessingEnvironment env) {
        AssumeAssertions assumeAssertions = checker.getAssumeAssertions();
        boolean assumeAssertionsEnabled = assumeAssertions == AssumeAssertions.ENABLED;
        boolean assumeAssertionsDisabled = assumeAssertions == AssumeAssertions.DISABLED;

        // Subcheckers with dataflow share control-flow graph structure to
        // allow a super-checker to query the stores of a subchecker.
        if (atypeFactory instanceof GenericAnnotatedTypeFactory) {
            GenericAnnotatedTypeFactory<?, ?, ?, ?> asGATF =
                    (GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory;
            if (asGATF.hasOrIsSubchecker) {
                ControlFlowGraph sharedCFG = asGATF.getSharedCFGForTree(underlyingAST.getCode());
                if (sharedCFG != null) {
                    return sharedCFG;
                }
            }
        }

        CFTreeBuilder builder = new CFTreeBuilder(env);
        // Serve the body path from the checker's shared TreePathCacher (populated during visiting)
        // instead of an uncached Trees.getPath full-tree search per body (the old hotspot at
        // CFGTranslationPhaseOne.process / line 527).
        TreePath bodyPath = checker.getTreePathCacher().getPath(root, underlyingAST.getCode());
        assert bodyPath != null;
        PhaseOneResult phase1result =
                new CFCFGTranslationPhaseOne(
                                builder,
                                checker,
                                atypeFactory,
                                assumeAssertionsEnabled,
                                assumeAssertionsDisabled,
                                env)
                        .process(bodyPath, underlyingAST);
        ControlFlowGraph phase2result = CFGTranslationPhaseTwo.process(phase1result);
        ControlFlowGraph phase3result = CFGTranslationPhaseThree.process(phase2result);
        if (atypeFactory instanceof GenericAnnotatedTypeFactory) {
            GenericAnnotatedTypeFactory<?, ?, ?, ?> asGATF =
                    (GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory;
            if (asGATF.hasOrIsSubchecker) {
                asGATF.addSharedCFGForTree(underlyingAST.getCode(), phase3result);
            }
        }
        return phase3result;
    }

    /**
     * Given a SourceChecker and an AssertTree, returns whether the AssertTree uses
     * an @AssumeAssertion string that is relevant to the SourceChecker.
     *
     * @param checker the checker
     * @param tree an assert tree
     * @return true if the assert tree contains an @AssumeAssertion(checker) message string for any
     *     subchecker of the given checker's ultimate parent checker
     */
    public static boolean assumeAssertionsActivatedForAssertTree(
            BaseTypeChecker checker, AssertTree tree) {
        ExpressionTree detail = tree.getDetail();
        if (detail != null) {
            String msg = detail.toString();
            BaseTypeChecker ultimateParent = checker.getUltimateParentChecker();
            Collection<String> prefixes = ultimateParent.getSuppressWarningsPrefixesOfSubcheckers();
            for (String prefix : prefixes) {
                String assumeAssert = "@AssumeAssertion(" + prefix + ")";
                if (msg.contains(assumeAssert)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * A specialized phase-one CFG builder, with a few modifications that make use of the type
     * factory. It is responsible for: 1) translating foreach loops so that the declarations of
     * their iteration variables have the right annotations, 2) registering the containing elements
     * of artificial trees with the relevant type factories, and 3) generating appropriate assertion
     * CFG structure in the presence of @AssumeAssertion assertion strings which mention the checker
     * or its supercheckers.
     */
    protected static class CFCFGTranslationPhaseOne extends CFGTranslationPhaseOne {
        /** The associated checker. */
        protected final BaseTypeChecker checker;

        /** Type factory to provide types used during CFG building. */
        protected final AnnotatedTypeFactory atypeFactory;

        /**
         * The type factories of all checkers that use the control flow graph; null until it is
         * needed.
         */
        private @MonotonicNonNull List<AnnotatedTypeFactory> factoriesOfSharedCFG;

        /**
         * Creates a CFCFGTranslationPhaseOne.
         *
         * @param builder builder for new AST nodes
         * @param checker the checker that builds the control flow graph
         * @param atypeFactory the type factory of {@code checker}
         * @param assumeAssertionsEnabled whether to assume that assertions are enabled
         * @param assumeAssertionsDisabled whether to assume that assertions are disabled
         * @param env the processing environment
         */
        public CFCFGTranslationPhaseOne(
                CFTreeBuilder builder,
                BaseTypeChecker checker,
                AnnotatedTypeFactory atypeFactory,
                boolean assumeAssertionsEnabled,
                boolean assumeAssertionsDisabled,
                ProcessingEnvironment env) {
            super(builder, atypeFactory, assumeAssertionsEnabled, assumeAssertionsDisabled, env);
            this.checker = checker;
            this.atypeFactory = atypeFactory;
        }

        @Override
        protected boolean assumeAssertionsEnabledFor(AssertTree tree) {
            if (assumeAssertionsActivatedForAssertTree(checker, tree)) {
                return true;
            }
            return super.assumeAssertionsEnabledFor(tree);
        }

        /**
         * {@inheritDoc}
         *
         * <p>Assigns a path to the artificial tree.
         *
         * @param tree the newly created Tree
         */
        @Override
        public void handleArtificialTree(Tree tree) {
            // Create a new child of the current path and assign to the artificial tree.
            // Although intuitively, using the sibling of the current path as the artificial tree
            // path makes more sense, it has the risk of improperly changing the defaulting scope
            // of the artificial tree. StringToJavaExpression#atPath resolves names at such a path
            // in the scope of the tree that the artificial tree was created for.
            TreePath artificialPath = new TreePath(getCurrentPath(), tree);
            atypeFactory.setPathForArtificialTree(tree, artificialPath);
            // Give the artificial tree the source position of the construct it was created for.
            // TreeBuilder does not set one, so without this a diagnostic reported on an artificial
            // tree points at position 0 rather than into the source.
            Tree sourceTree = getCurrentPath().getLeaf();
            if (tree instanceof JCTree && sourceTree instanceof JCTree) {
                ((JCTree) tree).pos = ((JCTree) sourceTree).pos;
            }
        }

        /**
         * {@inheritDoc}
         *
         * <p>A checker and its subcheckers share the control flow graph, but they can have
         * different options and stub files. So a method is side-effect-free only if it is for all
         * of them, no matter which of them builds the graph. An unsound assumption that is enabled
         * for only one of several subcheckers does not affect the graph. If there is only one
         * subchecker, it does, because the options of a subchecker also apply to the outermost
         * checker.
         */
        @Override
        protected boolean isSideEffectFree(ExecutableElement method) {
            if (factoriesOfSharedCFG == null) {
                factoriesOfSharedCFG = factoriesOfSharedCFG();
            }
            for (AnnotatedTypeFactory factory : factoriesOfSharedCFG) {
                if (!factory.hasNoVisibleSideEffects(method)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Returns the type factories of all checkers that use the control flow graph: those with
         * the same ultimate parent checker, where the graph is stored. The factories exist already,
         * because they are created before the first compilation unit is checked. But the current
         * compilation unit might not be set for them.
         *
         * @return the type factories of all checkers that use the control flow graph
         */
        private List<AnnotatedTypeFactory> factoriesOfSharedCFG() {
            List<AnnotatedTypeFactory> result = new ArrayList<>();
            BaseTypeChecker ultimateParent = checker.getUltimateParentChecker();
            result.add(ultimateParent.getTypeFactory());
            // Only the outermost checker, which can be an AggregateChecker, has a list of all
            // subcheckers.
            SourceChecker outermost = ultimateParent;
            while (outermost.getParentChecker() != null) {
                outermost = outermost.getParentChecker();
            }
            for (SourceChecker subchecker : outermost.getSubcheckers()) {
                if (!subchecker.equals(ultimateParent)
                        && subchecker instanceof BaseTypeChecker
                        && ((BaseTypeChecker) subchecker)
                                .getUltimateParentChecker()
                                .equals(ultimateParent)) {
                    result.add(((BaseTypeChecker) subchecker).getTypeFactory());
                }
            }
            return result;
        }

        @Override
        protected VariableTree createEnhancedForLoopIteratorVariable(
                MethodInvocationTree iteratorCall, VariableElement variableElement) {
            Tree annotatedIteratorTypeTree =
                    ((CFTreeBuilder) treeBuilder)
                            .buildAnnotatedType(TreeUtils.typeOf(iteratorCall));
            handleArtificialTree(annotatedIteratorTypeTree);

            // Declare and initialize a new, unique iterator variable
            VariableTree iteratorVariable =
                    treeBuilder.buildVariableDecl(
                            annotatedIteratorTypeTree,
                            uniqueName("iter"),
                            variableElement.getEnclosingElement(),
                            iteratorCall);
            return iteratorVariable;
        }

        @Override
        protected VariableTree createEnhancedForLoopArrayVariable(
                ExpressionTree expression, VariableElement variableElement) {

            TypeMirror type = null;
            if (TreeUtils.isLocalVariable(expression)) {
                // It is necessary to get the elt because just getting the type of expression
                // directly (via TreeUtils.typeOf) doesn't include annotations on the declarations
                // of local variables, for some reason.
                Element elt = TreeUtils.elementFromTree(expression);
                if (elt != null) {
                    type = ElementUtils.getType(elt);
                }
            }

            // In all other cases, instead get the type of the expression. This case is
            // also triggered when the type from the element is not an array, which can occur
            // if the declaration of the local is a generic, such as in
            // framework/tests/all-systems/java8inference/Issue1775.java.
            // The type of the expression is an array type or, as for the capture of
            // ? extends int[], a type variable or wildcard whose upper bound is an array type.
            if (type == null || type.getKind() != TypeKind.ARRAY) {
                type = TypesUtils.upperBound(TreeUtils.typeOf(expression));
            }

            assert (type instanceof ArrayType) : "array types must be represented by ArrayType";

            Tree annotatedArrayTypeTree = ((CFTreeBuilder) treeBuilder).buildAnnotatedType(type);
            handleArtificialTree(annotatedArrayTypeTree);

            // Declare and initialize a temporary array variable
            VariableTree arrayVariable =
                    treeBuilder.buildVariableDecl(
                            annotatedArrayTypeTree,
                            uniqueName("array"),
                            variableElement.getEnclosingElement(),
                            expression);
            return arrayVariable;
        }
    }
}
