package org.checkerframework.framework.flow;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;

import org.checkerframework.checker.interning.qual.InternedDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.common.aliasing.AliasingAnnotatedTypeFactory;
import org.checkerframework.common.aliasing.AliasingChecker;
import org.checkerframework.common.aliasing.qual.NonLeaked;
import org.checkerframework.dataflow.analysis.ConditionalTransferResult;
import org.checkerframework.dataflow.analysis.ForwardTransferFunction;
import org.checkerframework.dataflow.analysis.RegularTransferResult;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.UnderlyingAST;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGLambda;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.node.AbstractNodeVisitor;
import org.checkerframework.dataflow.cfg.node.AnyPatternNode;
import org.checkerframework.dataflow.cfg.node.ArrayAccessNode;
import org.checkerframework.dataflow.cfg.node.AssignmentNode;
import org.checkerframework.dataflow.cfg.node.CaseNode;
import org.checkerframework.dataflow.cfg.node.ClassNameNode;
import org.checkerframework.dataflow.cfg.node.ConditionalNotNode;
import org.checkerframework.dataflow.cfg.node.DeconstructorPatternNode;
import org.checkerframework.dataflow.cfg.node.EqualToNode;
import org.checkerframework.dataflow.cfg.node.ExpressionStatementNode;
import org.checkerframework.dataflow.cfg.node.FieldAccessNode;
import org.checkerframework.dataflow.cfg.node.InstanceOfNode;
import org.checkerframework.dataflow.cfg.node.LambdaResultExpressionNode;
import org.checkerframework.dataflow.cfg.node.LocalVariableNode;
import org.checkerframework.dataflow.cfg.node.MarkerNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.NarrowingConversionNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.NotEqualNode;
import org.checkerframework.dataflow.cfg.node.ObjectCreationNode;
import org.checkerframework.dataflow.cfg.node.ReturnNode;
import org.checkerframework.dataflow.cfg.node.StringConversionNode;
import org.checkerframework.dataflow.cfg.node.SwitchExpressionNode;
import org.checkerframework.dataflow.cfg.node.TernaryExpressionNode;
import org.checkerframework.dataflow.cfg.node.ThisNode;
import org.checkerframework.dataflow.cfg.node.VariableDeclarationNode;
import org.checkerframework.dataflow.cfg.node.WideningConversionNode;
import org.checkerframework.dataflow.expression.FormalParameter;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.JavaExpressionScanner;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.expression.MethodCall;
import org.checkerframework.dataflow.expression.SuperReference;
import org.checkerframework.dataflow.expression.ThisReference;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.dataflow.util.NodeUtils;
import org.checkerframework.dataflow.util.PurityChecker;
import org.checkerframework.framework.flow.CFAbstractAnalysis.FieldInitialValue;
import org.checkerframework.framework.source.DiagMessage;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.Contract;
import org.checkerframework.framework.util.Contract.ConditionalPostcondition;
import org.checkerframework.framework.util.Contract.Postcondition;
import org.checkerframework.framework.util.Contract.Precondition;
import org.checkerframework.framework.util.ContractsFromMethod;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * The default analysis transfer function for the Checker Framework. It propagates information
 * through assignments. It uses the {@link AnnotatedTypeFactory} to provide checker-specific logic
 * to combine types (e.g., what is the type of a string concatenation, given the types of the two
 * operands) and acts as an abstraction function (e.g., determine the annotations on literals).
 *
 * <p>Design note: CFAbstractTransfer and its subclasses are supposed to act as transfer functions.
 * But, since the AnnotatedTypeFactory already existed and performed checker-independent type
 * propagation, CFAbstractTransfer delegates work to it instead of duplicating some logic in
 * CFAbstractTransfer. The checker-specific subclasses of CFAbstractTransfer do implement transfer
 * function logic themselves.
 */
public abstract class CFAbstractTransfer<
                V extends CFAbstractValue<V>,
                S extends CFAbstractStore<V, S>,
                T extends CFAbstractTransfer<V, S, T>>
        extends AbstractNodeVisitor<TransferResult<V, S>, TransferInput<V, S>>
        implements ForwardTransferFunction<V, S> {

    /** The analysis used by this transfer function. */
    protected final CFAbstractAnalysis<V, S, T> analysis;

    /**
     * Should the analysis use sequential Java semantics (i.e., assume that only one thread is
     * running at all times)?
     */
    protected final boolean sequentialSemantics;

    /** True if {@code -AassumeSideEffectFree} or {@code -AassumePure} was passed. */
    protected final boolean assumeSideEffectFree;

    /** True if {@code -AassumeDeterministic} or {@code -AassumePure} was passed. */
    protected final boolean assumeDeterministic;

    /** True if {@code -AassumePureGetters} was passed. */
    protected final boolean assumePureGetters;

    /**
     * Cached lookup of the AliasingChecker subchecker's type factory; valid only when {@link
     * #aliasingAtfInitialized} is true. Caching is safe because the subchecker set is fixed once
     * the checker initializes.
     */
    protected @Nullable AliasingAnnotatedTypeFactory aliasingAtfCache;

    /** Whether {@link #aliasingAtfCache} has been initialized. */
    protected boolean aliasingAtfInitialized = false;

    /* NO-AFU Indicates that the whole-program inference is on. */
    /* NO-AFU
    private final boolean infer;
    */

    /**
     * Create a CFAbstractTransfer.
     *
     * @param analysis the analysis used by this transfer function
     */
    protected CFAbstractTransfer(CFAbstractAnalysis<V, S, T> analysis) {
        this(analysis, false);
    }

    /**
     * Constructor that allows forcing concurrent semantics to be on for this instance of
     * CFAbstractTransfer.
     *
     * @param analysis the analysis used by this transfer function
     * @param forceConcurrentSemantics true if concurrent semantics should be forced to be on. If
     *     false, concurrent semantics are turned off by default, but the user can still turn them
     *     on via {@code -AconcurrentSemantics}. If true, the user cannot turn off concurrent
     *     semantics.
     */
    protected CFAbstractTransfer(
            CFAbstractAnalysis<V, S, T> analysis, boolean forceConcurrentSemantics) {
        this.analysis = analysis;
        this.sequentialSemantics =
                !(forceConcurrentSemantics || analysis.checker.hasOption("concurrentSemantics"));
        boolean assumePure = analysis.checker.hasOption("assumePure");
        this.assumeSideEffectFree =
                assumePure || analysis.checker.hasOption("assumeSideEffectFree");
        this.assumeDeterministic = assumePure || analysis.checker.hasOption("assumeDeterministic");
        this.assumePureGetters = analysis.checker.hasOption("assumePureGetters");
        /* NO-AFU
               this.infer = analysis.checker.hasOption("infer");
        */
    }

    /**
     * Returns true if the transfer function uses sequential semantics, false if it uses concurrent
     * semantics. Useful when creating an empty store, since a store makes different decisions
     * depending on whether sequential or concurrent semantics are used.
     *
     * @return true if the transfer function uses sequential semantics, false if it uses concurrent
     *     semantics
     */
    @Pure
    public boolean usesSequentialSemantics() {
        return sequentialSemantics;
    }

    /**
     * A hook for subclasses to modify the result of the transfer function. This method is called
     * before returning the abstract value {@code value} as the result of the transfer function.
     *
     * <p>If a subclass overrides this method, the subclass should also override {@link
     * #finishValue(CFAbstractValue,CFAbstractStore,CFAbstractStore)}.
     *
     * @param value a value to possibly modify
     * @param store the store
     * @return the possibly-modified value
     */
    @SideEffectFree
    protected @Nullable V finishValue(@Nullable V value, S store) {
        return value;
    }

    /**
     * A hook for subclasses to modify the result of the transfer function. This method is called
     * before returning the abstract value {@code value} as the result of the transfer function.
     *
     * <p>If a subclass overrides this method, the subclass should also override {@link
     * #finishValue(CFAbstractValue,CFAbstractStore)}.
     *
     * @param value the value to finish
     * @param thenStore the "then" store
     * @param elseStore the "else" store
     * @return the possibly-modified value
     */
    @SideEffectFree
    protected @Nullable V finishValue(@Nullable V value, S thenStore, S elseStore) {
        return value;
    }

    /**
     * Returns the abstract value of a non-leaf tree {@code tree}, as computed by the {@link
     * AnnotatedTypeFactory}.
     *
     * @param tree a non-leaf tree
     * @param node the node for {@code tree}
     * @return the abstract value of a non-leaf tree {@code tree}, as computed by the {@link
     *     AnnotatedTypeFactory}
     */
    protected V getValueFromFactory(Tree tree, Node node) {
        GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>> factory =
                analysis.atypeFactory;
        Tree preTree = analysis.getCurrentTree();
        analysis.setCurrentTree(tree);
        // The results of type argument inference are reused only within this computation.
        factory.clearNodeValueInferenceResults();
        AnnotatedTypeMirror at;
        AnnotatedTypeMirror standalone = null;
        try {
            if (node instanceof MethodInvocationNode
                    && ((MethodInvocationNode) node).getIterableExpression() != null) {
                ExpressionTree iter = ((MethodInvocationNode) node).getIterableExpression();
                at = factory.getIterableElementType(iter);
            } else if (node instanceof ArrayAccessNode
                    && ((ArrayAccessNode) node).getArrayExpression() != null) {
                ExpressionTree array = ((ArrayAccessNode) node).getArrayExpression();
                at = factory.getIterableElementType(array);
            } else {
                standalone = factory.getStandaloneTypeForNodeValue(tree);
                at = standalone != null ? standalone : factory.getAnnotatedType(tree);
            }
        } catch (Exception e) {
            throw BugInCF.addLocation(tree, e);
        } finally {
            analysis.setCurrentTree(preTree);
            factory.clearNodeValueInferenceResults();
        }
        if (standalone != null) {
            // The primary annotations are those of the standalone type, the underlying type is
            // the one javac inferred with the enclosing invocation.
            return analysis.createAbstractValue(
                    standalone.getAnnotations(), TreeUtils.typeOf((ExpressionTree) tree));
        }
        if ((at.getKind() == TypeKind.TYPEVAR || at.getKind() == TypeKind.WILDCARD)
                && TypesUtils.isPrimitive(node.getType())) {
            // In `for (int i : es)`, where the elements of `es` have type `E extends Integer`,
            // `node` unboxes an element, but `at` is the type `E` of the element. A primitive value
            // must have annotations, but `E` may have none, so use those of its upper bound.
            return analysis.createAbstractValue(at.getEffectiveAnnotations(), node.getType());
        }
        return analysis.createAbstractValue(at);
    }

    /**
     * The fixed initial store which includes values from field initialization and, if analyzing a
     * lambda, final local variables.
     */
    private @Nullable S fixedInitialStore = null;

    /**
     * Set a fixed initial Store.
     *
     * @param s initial store; possible null
     */
    public void setFixedInitialStore(@Nullable S s) {
        fixedInitialStore = s;
    }

    /** The initial store maps method formal parameters to their currently most refined type. */
    @Override
    public S initialStore(UnderlyingAST underlyingAST, List<LocalVariableNode> parameters) {
        if (underlyingAST.getKind() != UnderlyingAST.Kind.LAMBDA
                && underlyingAST.getKind() != UnderlyingAST.Kind.METHOD) {
            if (fixedInitialStore != null) {
                return fixedInitialStore;
            } else {
                return analysis.createEmptyStore(sequentialSemantics);
            }
        }

        S store;
        AnnotatedTypeFactory atypeFactory = analysis.getTypeFactory();

        if (underlyingAST.getKind() == UnderlyingAST.Kind.METHOD) {
            if (fixedInitialStore != null) {
                // copy knowledge
                store = analysis.createCopiedStore(fixedInitialStore);
            } else {
                store = analysis.createEmptyStore(sequentialSemantics);
            }

            for (LocalVariableNode p : parameters) {
                AnnotatedTypeMirror anno = atypeFactory.getAnnotatedType(p.getElement());
                store.initializeMethodParameter(p, analysis.createAbstractValue(anno));
            }

            AnnotatedTypeMirror implicitThis = atypeFactory.getSelfType(underlyingAST.getCode());
            if (implicitThis != null) {
                V thisSelf = analysis.createAbstractValue(implicitThis);
                store.thisValue = thisSelf.mostSpecific(store.thisValue, null);
            }

            // add properties known through precondition
            CFGMethod method = (CFGMethod) underlyingAST;
            MethodTree methodDeclTree = method.getMethod();
            ExecutableElement methodElem = TreeUtils.elementFromDeclaration(methodDeclTree);
            addInformationFromPreconditions(
                    store, atypeFactory, method, methodDeclTree, methodElem);

            addInitialFieldValues(store, method.getClassTree(), methodDeclTree);

            addFinalLocalValues(store, methodElem);

            /* NO-AFU
            if (shouldPerformWholeProgramInference(methodDeclTree, methodElem)) {
              Map<AnnotatedDeclaredType, ExecutableElement> overriddenMethods =
                  AnnotatedTypes.overriddenMethods(
                      atypeFactory.getElementUtils(), atypeFactory, methodElem);
              for (Map.Entry<AnnotatedDeclaredType, ExecutableElement> pair :
                  overriddenMethods.entrySet()) {
                AnnotatedExecutableType overriddenMethod =
                    AnnotatedTypes.asMemberOf(
                        atypeFactory.getProcessingEnv().getTypeUtils(),
                        atypeFactory,
                        pair.getKey(),
                        pair.getValue());

                // Infers parameter and receiver types of the method based
                // on the overridden method.
                atypeFactory
                    .getWholeProgramInference()
                    .updateFromOverride(methodDeclTree, methodElem, overriddenMethod);
              }
            }
            */

        } else if (underlyingAST.getKind() == UnderlyingAST.Kind.LAMBDA) {
            CFGLambda lambda = (CFGLambda) underlyingAST;
            if (fixedInitialStore != null) {
                // Create a copy and keep only the field values (nothing else applies).
                store = analysis.createCopiedStore(fixedInitialStore);
                // Allow that local variables are retained; they are effectively final,
                // otherwise Java wouldn't allow access from within the lambda.
                // TODO: what about the other information? Can code further down be simplified?
                // store.localVariableValues.clear();
                store.classValues.clear();
                store.arrayValues.clear();
                // If the lambda is leaked or the lambda is impure, remove any information about
                // modifiable method values from the initial store.
                TreePath lambdaBody = atypeFactory.getPath(lambda.getLambdaTree().getBody());
                if (doesLambdaLeak(lambda, atypeFactory)
                        || !isExpressionOrStatementPure(lambdaBody, atypeFactory)) {
                    List<MethodCall> toRemove = new ArrayList<>();
                    for (MethodCall key : store.methodCallExpressions.keySet()) {
                        if (key.isModifiableByOtherCode()) {
                            toRemove.add(key);
                        }
                    }
                    toRemove.forEach(store.methodCallExpressions::remove);
                }
            } else {
                store = analysis.createEmptyStore(sequentialSemantics);
            }

            for (LocalVariableNode p : parameters) {
                try {
                    AnnotatedTypeMirror anno = atypeFactory.getAnnotatedType(p.getElement());
                    store.initializeMethodParameter(p, analysis.createAbstractValue(anno));
                } catch (Exception e) {
                    throw new BugInCF("Problem in parameter " + p + " of lambda " + lambda, e);
                }
            }

            @SuppressWarnings("interning:assignment.type.incompatible") // used in == tests
            @InternedDistinct Tree enclosingTree =
                    TreePathUtil.enclosingOfKind(
                            atypeFactory.getPath(lambda.getLambdaTree()),
                            TreeUtils.classAndMethodTreeKinds());

            Element enclosingElement = null;
            if (enclosingTree instanceof MethodTree) {
                // If it is in an initializer, we need to use locals from the initializer.
                enclosingElement = TreeUtils.elementFromDeclaration((MethodTree) enclosingTree);

            } else if (TreeUtils.isClassTree(enclosingTree)) {

                // Try to find an enclosing initializer block.
                // Would love to know if there was a better way.
                // Find any enclosing element of the lambda (using trees).
                // Then go up the elements to find an initializer element (which can't be found with
                // the tree).
                TreePath loopTree = atypeFactory.getPath(lambda.getLambdaTree()).getParentPath();
                Element anEnclosingElement = null;
                while (loopTree.getLeaf() != enclosingTree) {
                    Element sym = TreeUtils.elementFromTree(loopTree.getLeaf());
                    if (sym != null) {
                        anEnclosingElement = sym;
                        break;
                    }
                    loopTree = loopTree.getParentPath();
                }
                while (anEnclosingElement != null
                        && !anEnclosingElement.equals(TreeUtils.elementFromTree(enclosingTree))) {
                    if (anEnclosingElement.getKind() == ElementKind.INSTANCE_INIT
                            || anEnclosingElement.getKind() == ElementKind.STATIC_INIT) {
                        enclosingElement = anEnclosingElement;
                        break;
                    }
                    anEnclosingElement = anEnclosingElement.getEnclosingElement();
                }
            }
            if (enclosingElement != null) {
                addFinalLocalValues(store, enclosingElement);
            }

            // We want the initialization stuff, but need to throw out any refinements, except to
            // the target of a monotonic qualifier: the lambda body runs later, when such a
            // refinement still holds. Update values in place; keys are unchanged.
            // `store` is reassigned in this method, so the lambda below captures a copy.
            S lambdaStore = store;
            store.fieldValues.replaceAll((fieldAccess, currentValue) -> {
                AnnotatedTypeMirror declaredType =
                        atypeFactory.getAnnotatedType(fieldAccess.getField());
                V newValue =
                        analysis.createAbstractValue(declaredType).leastUpperBound(currentValue);
                if (!fieldAccess.getReceiver().isAssignableByOtherCode()) {
                    V monotonicValue =
                            lambdaStore.newMonotonicFieldValueAfterMethodCall(
                                    fieldAccess, analysis.getTypeFactory(), currentValue);
                    if (monotonicValue != null) {
                        // The monotonic target, where comparable, else the declared type.
                        newValue = monotonicValue.mostSpecific(newValue, newValue);
                    }
                }
                return newValue;
            });
        } else {
            assert false : "Unexpected tree: " + underlyingAST;
            store = null;
        }

        return store;
    }

    /**
     * Returns true if a given lambda expression may be leaked outside the method in which it
     * appears.
     *
     * <p>Currently, a lambda is considered leaked unless it is an argument to a method whose
     * corresponding formal parameter is annotated as @{@link NonLeaked}. The @{@link NonLeaked}
     * annotation is trusted, not checked.
     *
     * <p>For example, given the following code:
     *
     * <pre>{@code
     * void operateOver(Container container) {
     *  container.forEach(item -> {...});
     * }
     *
     * class Container {
     * void forEach(@NonLeaked Consumer<T>)
     * }
     * }</pre>
     *
     * The lambda passed to {@code Container.forEach} is not leaked, as the parameter is annotated
     * with @{@link NonLeaked}.
     *
     * @param lambda the lambda
     * @param aTypeFactory an annotated type factory
     * @return true if the lambda may be leaked
     */
    private boolean doesLambdaLeak(CFGLambda lambda, AnnotatedTypeFactory aTypeFactory) {
        LambdaExpressionTree lambdaTree = lambda.getLambdaTree();
        Tree lambdaParent = aTypeFactory.getPath(lambdaTree).getParentPath().getLeaf();
        if (lambdaParent instanceof MethodInvocationTree) {
            MethodInvocationTree invok = (MethodInvocationTree) lambdaParent;
            ExecutableElement methodElt = TreeUtils.elementFromUse(invok);
            AliasingAnnotatedTypeFactory aliasingAtf = getAliasingAtf();
            if (aliasingAtf != null) {
                int indexOfLambdaActual = invok.getArguments().indexOf(lambdaTree);
                List<? extends VariableElement> formals = methodElt.getParameters();
                // Adapt formal index for varargs methods.
                int formalIndex =
                        (methodElt.isVarArgs() && indexOfLambdaActual >= formals.size() - 1)
                                ? formals.size() - 1
                                : indexOfLambdaActual;
                if (formalIndex < 0 || formalIndex >= formals.size()) {
                    // Defensive: shouldn't happen for well-formed code.  initialStore can be
                    // invoked on recovered/error trees, so handle gracefully by treating the
                    // lambda as leaked.
                    return true;
                }
                VariableElement lambdaFormal = formals.get(formalIndex);
                return !aliasingAtf
                        .getAnnotatedType(lambdaFormal)
                        .hasEffectiveAnnotation(NonLeaked.class);
            }
        }
        return true;
    }

    /**
     * Returns the {@link AliasingAnnotatedTypeFactory}, or null if the Aliasing Checker is not a
     * subchecker. The result is cached after the first call to avoid repeated subchecker-registry
     * walks for every lambda's initial store.
     *
     * @return the AliasingChecker's type factory, or null
     */
    private @Nullable AliasingAnnotatedTypeFactory getAliasingAtf() {
        if (!aliasingAtfInitialized) {
            aliasingAtfCache =
                    analysis.atypeFactory
                            .getChecker()
                            .getTypeFactoryOfSubcheckerOrNull(AliasingChecker.class);
            aliasingAtfInitialized = true;
        }
        return aliasingAtfCache;
    }

    /**
     * Returns true if the given expression or statement is pure.
     *
     * @param expressionOrStatement an expression or statement
     * @param aTypeFactory an annotated type factory
     * @return true if the given expression or statement is pure
     */
    private boolean isExpressionOrStatementPure(
            TreePath expressionOrStatement, AnnotatedTypeFactory aTypeFactory) {
        if (assumeSideEffectFree && assumeDeterministic) {
            // Under the side effect free and deterministic assumptions, we can conclude
            // that the expression or statement is pure.
            return true;
        }
        PurityChecker.PurityResult result =
                PurityChecker.checkPurity(
                        expressionOrStatement,
                        aTypeFactory,
                        assumeSideEffectFree,
                        assumeDeterministic,
                        assumePureGetters);
        return result.isPure(EnumSet.allOf(Pure.Kind.class));
    }

    /**
     * Add field values to the initial store before {@code methodTree}.
     *
     * <p>The initializer value is inserted into {@code store} if the field is final and the field
     * type is immutable, as defined by {@link AnnotatedTypeFactory#isImmutable(TypeMirror)}.
     *
     * <p>The declared value is inserted into {@code store} if:
     *
     * <ul>
     *   <li>{@code methodTree} is a constructor and the field has an initializer. (Use the
     *       declaration type rather than the initializer because an initialization block might have
     *       re-set it.)
     *   <li>{@code methodTree} is not a constructor and the receiver is fully initialized as
     *       determined by {@link #isNotFullyInitializedReceiver(MethodTree)}.
     * </ul>
     *
     * @param store initial store into which field values are inserted; it may not be empty
     * @param classTree the class that contains {@code methodTree}
     * @param methodTree the method or constructor tree
     */
    // TODO: should field visibility matter? An access from outside the class might observe
    // the declared type instead of a refined type. Issue a warning to alert users?
    private void addInitialFieldValues(S store, ClassTree classTree, MethodTree methodTree) {
        boolean isConstructor = TreeUtils.isConstructor(methodTree);
        boolean isStaticMethod =
                ElementUtils.isStatic(TreeUtils.elementFromDeclaration(methodTree));
        TypeElement classEle = TreeUtils.elementFromDeclaration(classTree);
        boolean isInitializedReceiver =
                !isConstructor && !isNotFullyInitializedReceiver(methodTree);
        for (FieldInitialValue<V> fieldInitialValue : analysis.getFieldInitialValues()) {
            VariableElement varEle = fieldInitialValue.fieldDecl.getField();
            boolean isStaticField = ElementUtils.isStatic(varEle);
            if (isStaticMethod && !isStaticField) {
                continue;
            }
            // TODO: should field visibility matter? An access from outside the class might observe
            // the declared type instead of a refined type. Issue a warning to alert users?
            if (fieldInitialValue.initializer != null
                    && ElementUtils.isFinal(varEle)
                    && analysis.atypeFactory.isImmutable(ElementUtils.getType(varEle))) {
                store.insertValue(fieldInitialValue.fieldDecl, fieldInitialValue.initializer);
                // The type from the initializer is always more specific than (or equal to) the
                // declared type of the field.
                // So, if there is an initializer, there is no point in inserting the declared type
                // below.
                continue;
            }

            // Maybe insert the declared type.
            // varEle.getEnclosingElement().equals(classEle) ensures the field belongs to the
            // current class.
            if (isConstructor) {
                if (fieldInitialValue.initializer != null
                        && varEle.getEnclosingElement().equals(classEle)) {
                    store.insertValue(fieldInitialValue.fieldDecl, fieldInitialValue.declared);
                }
            } else if (isInitializedReceiver) {
                if (varEle.getEnclosingElement().equals(classEle)) {
                    store.insertValue(fieldInitialValue.fieldDecl, fieldInitialValue.declared);
                }
            }
        }
    }

    /**
     * Add information about effectively-final variables (from outer scopes).
     *
     * @param store the store to add to
     * @param enclosingElement the enclosing element of the code we are analyzing
     */
    private void addFinalLocalValues(S store, Element enclosingElement) {
        // TODO: There is a design flaw where the values of final local values leaks into other
        // methods of the same class. For example, in
        //   class a { void b() {...} void c() {...} }
        // final local values from b() would be visible in the store for c(), even though they
        // should only be visible in b() and in classes defined inside the method body of b().
        // This is partly because GenericAnnotatedTypeFactory.performFlowAnalysisForClass does not
        // call itself recursively to analyze inner classes, but instead pops classes off of a
        // queue, and the information about known final local values is stored by
        // GenericAnnotatedTypeFactory.analyze in GenericAnnotatedTypeFactory.flowResult, which is
        // visible to all classes in the queue regardless of their level of recursion.
        //
        // We work around this here by ensuring that we only add a final local value to a method's
        // store if that method is enclosed by the method where the local variables were declared.
        //
        // Implementation note: previously this scanned every final local value accumulated for
        // the whole compilation unit on each call (once per analyzed method/lambda/initializer),
        // which is quadratic in the number of methods.  The factory maintains the same values
        // indexed by declaring element, so we only walk the enclosing chain (short) and touch the
        // final locals actually declared there.
        if (analysis.atypeFactory.getFinalLocalValues().isEmpty()) {
            return;
        }
        for (Element e = enclosingElement; e != null; e = e.getEnclosingElement()) {
            Map<VariableElement, V> declared = analysis.atypeFactory.getFinalLocalValues(e);
            if (!declared.isEmpty()) {
                for (Map.Entry<VariableElement, V> entry : declared.entrySet()) {
                    store.insertValue(new LocalVariable(entry.getKey()), entry.getValue());
                }
            }
        }
    }

    /**
     * Returns true if the receiver of a method or constructor might not be fully initialized
     * according to {@code analysis.atypeFactory.isNotFullyInitializedReceiver(methodDeclTree)}.
     *
     * @param methodDeclTree the declaration of the method or constructor
     * @return true if the receiver of a method or constructor might not be fully initialized
     * @see GenericAnnotatedTypeFactory#isNotFullyInitializedReceiver(MethodTree)
     */
    @Pure
    protected final boolean isNotFullyInitializedReceiver(MethodTree methodDeclTree) {
        return analysis.atypeFactory.isNotFullyInitializedReceiver(methodDeclTree);
    }

    /**
     * Add the information from all the preconditions of a method to the initial store in the method
     * body.
     *
     * @param initialStore the initial store for the method body
     * @param factory the type factory
     * @param methodAst the AST for a method declaration
     * @param methodDeclTree the declaration of the method; is a field of {@code methodAst}
     * @param methodElement the element for the method
     */
    protected void addInformationFromPreconditions(
            S initialStore,
            AnnotatedTypeFactory factory,
            CFGMethod methodAst,
            MethodTree methodDeclTree,
            ExecutableElement methodElement) {
        ContractsFromMethod contractsUtils = analysis.atypeFactory.getContractsFromMethod();
        Set<Precondition> preconditions = contractsUtils.getPreconditions(methodElement);
        StringToJavaExpression stringToJavaExpr =
                stringExpr ->
                        StringToJavaExpression.atMethodBody(
                                stringExpr, methodDeclTree, analysis.checker);
        for (Precondition p : preconditions) {
            String stringExpr = p.expressionString;
            AnnotationMirror annotation =
                    p.viewpointAdaptDependentTypeAnnotation(
                            analysis.atypeFactory, stringToJavaExpr, /* errorTree= */ null);
            JavaExpression exprJe;
            try {
                // TODO: currently, these expressions are parsed at the declaration (i.e. here) and
                // for every use. this could be optimized to store the result the first time.
                // (same for other annotations)
                exprJe =
                        StringToJavaExpression.atMethodBody(
                                stringExpr, methodDeclTree, analysis.checker);
            } catch (JavaExpressionParseException e) {
                // Errors are reported by BaseTypeVisitor.checkContractsAtMethodDeclaration().
                continue;
            }
            // The expression is parsed at the declaration, without substitution, so it can be
            // impure only if it contains a call.
            initialStore.insertValuePermitImpure(exprJe, annotation);
        }
    }

    /**
     * The default visitor returns the input information unchanged, or in the case of conditional
     * input information, merged.
     */
    @Override
    public TransferResult<V, S> visitNode(Node n, TransferInput<V, S> in) {
        V value = null;

        // TODO: handle implicit/explicit this and go to correct factory method
        Tree tree = n.getTree();
        if (tree != null) {
            if (TreeUtils.canHaveTypeAnnotation(tree)) {
                value = getValueFromFactory(tree, n);
            }
        }

        return createTransferResult(value, in);
    }

    /**
     * A marker node has no value: its tree, such as a resource declaration, is evaluated by other
     * nodes, and computing the type of the tree here would use the subexpressions before they are
     * analyzed. This returns the input information unchanged, or in the case of conditional input
     * information, merged.
     */
    @Override
    public TransferResult<V, S> visitMarker(MarkerNode n, TransferInput<V, S> in) {
        return createTransferResult(null, in);
    }

    /**
     * Creates a TransferResult.
     *
     * <p>This default implementation returns the input information unchanged, or in the case of
     * conditional input information, merged.
     *
     * @param value the value; possibly null
     * @param in the transfer input
     * @return the input information, as a TransferResult
     */
    @SideEffectFree
    protected TransferResult<V, S> createTransferResult(@Nullable V value, TransferInput<V, S> in) {
        if (in.containsTwoStores()) {
            S thenStore = in.getThenStore();
            S elseStore = in.getElseStore();
            return new ConditionalTransferResult<>(
                    finishValue(value, thenStore, elseStore), thenStore, elseStore);
        } else {
            S store = in.getRegularStore();
            return new RegularTransferResult<>(finishValue(value, store), store);
        }
    }

    /**
     * Creates a TransferResult just like the given one, but with the given annotation as its value.
     *
     * <p>This default implementation returns the input information unchanged, or in the case of
     * conditional input information, merged.
     *
     * @param anno the annotation for the result value
     * @param tm the type for the result value
     * @param in the transfer input
     * @return the input information, as a TransferResult
     * @see #createTransferResult(CFAbstractValue value, TransferInput in) {
     */
    @SideEffectFree
    protected TransferResult<V, S> createTransferResult(
            AnnotationMirror anno, TypeMirror tm, TransferInput<V, S> in) {
        return createTransferResult(analysis.createSingleAnnotationValue(anno, tm), in);
    }

    /**
     * Creates a TransferResult just like the given one, but with the given value.
     *
     * <p>This default implementation returns the input information unchanged.
     *
     * @param value the value; possibly null
     * @param in the TransferResult to copy
     * @return the copied and modified TransferResult
     */
    @SideEffectFree
    protected TransferResult<V, S> recreateTransferResult(
            @Nullable V value, TransferResult<V, S> in) {
        if (in.containsTwoStores()) {
            S thenStore = in.getThenStore();
            S elseStore = in.getElseStore();
            return new ConditionalTransferResult<>(
                    finishValue(value, thenStore, elseStore), thenStore, elseStore);
        } else {
            S store = in.getRegularStore();
            return new RegularTransferResult<>(finishValue(value, store), store);
        }
    }

    /**
     * Creates a TransferResult just like the given one, but with the given annotation as its value.
     *
     * <p>This default implementation returns the input information unchanged.
     *
     * @param anno the annotation
     * @param in the TransferResult to copy
     * @return the copied and modified TransferResult
     */
    @SideEffectFree
    protected TransferResult<V, S> recreateTransferResult(
            AnnotationMirror anno, TransferResult<V, S> in) {
        return recreateTransferResult(
                analysis.createSingleAnnotationValue(anno, in.getResultValue().getUnderlyingType()),
                in);
    }

    @Override
    public TransferResult<V, S> visitClassName(ClassNameNode n, TransferInput<V, S> in) {
        // The tree underlying a class name is a type tree.
        V value = null;

        Tree tree = n.getTree();
        if (tree != null) {
            if (TreeUtils.canHaveTypeAnnotation(tree)) {
                GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>>
                        factory = analysis.atypeFactory;
                analysis.setCurrentTree(tree);
                AnnotatedTypeMirror at = factory.getAnnotatedTypeFromTypeTree(tree);
                analysis.setCurrentTree(null);
                value = analysis.createAbstractValue(at);
            }
        }

        return createTransferResult(value, in);
    }

    @Override
    public TransferResult<V, S> visitFieldAccess(FieldAccessNode n, TransferInput<V, S> p) {
        S store = p.getRegularStore();
        V storeValue = store.getValue(n);
        // look up value in factory, and take the more specific one
        // TODO: handle cases, where this is not allowed (e.g. constructors in non-null type
        // systems)
        V factoryValue = getValueFromFactory(n.getTree(), n);
        V value = moreSpecificValue(factoryValue, storeValue);
        return new RegularTransferResult<>(finishValue(value, store), store);
    }

    @Override
    public TransferResult<V, S> visitArrayAccess(ArrayAccessNode n, TransferInput<V, S> p) {
        S store = p.getRegularStore();
        V storeValue = store.getValue(n);
        // look up value in factory, and take the more specific one
        V factoryValue = getValueFromFactory(n.getTree(), n);
        V value = moreSpecificValue(factoryValue, storeValue);
        return new RegularTransferResult<>(finishValue(value, store), store);
    }

    /** Use the most specific type information available according to the store. */
    @Override
    public TransferResult<V, S> visitLocalVariable(LocalVariableNode n, TransferInput<V, S> in) {
        S store = in.getRegularStore();
        V valueFromStore = store.getValue(n);
        V valueFromFactory = getValueFromFactory(n.getTree(), n);
        V value = moreSpecificValue(valueFromFactory, valueFromStore);
        return new RegularTransferResult<>(finishValue(value, store), store);
    }

    @Override
    public TransferResult<V, S> visitThis(ThisNode n, TransferInput<V, S> in) {
        S store = in.getRegularStore();
        V valueFromStore = store.getValue(n);

        V valueFromFactory = null;
        V value = null;
        Tree tree = n.getTree();
        if (tree != null && TreeUtils.canHaveTypeAnnotation(tree)) {
            valueFromFactory = getValueFromFactory(tree, n);
        }

        if (valueFromFactory == null) {
            value = valueFromStore;
        } else {
            value = moreSpecificValue(valueFromFactory, valueFromStore);
        }

        return new RegularTransferResult<>(finishValue(value, store), store);
    }

    @Override
    public TransferResult<V, S> visitTernaryExpression(
            TernaryExpressionNode n, TransferInput<V, S> p) {
        // TODO: See the comment on visitWideningConversion for why super is not called.
        TransferResult<V, S> result = super.visitTernaryExpression(n, p);
        S thenStore = result.getThenStore();
        S elseStore = result.getElseStore();

        V thenValue = p.getValueOfSubNode(n.getThenOperand());
        V elseValue = p.getValueOfSubNode(n.getElseOperand());
        V resultValue = null;
        if (thenValue != null && elseValue != null) {
            // If a conditional expression is a poly expression, then its Java type is the type of
            // its context. (For example, the type of the conditional expression in `Object o = b
            // ? "" :  "";` is `Object`, not `String`.)  So, use the Java type of the conditional
            // expression and the annotations for each branch.
            TypeMirror conditionalType = TreeUtils.typeOf(n.getTree());
            // The resulting abstract value is the merge of the 'then' and 'else' branch.
            resultValue = thenValue.leastUpperBound(elseValue, conditionalType);
        }
        V finishedValue = finishValue(resultValue, thenStore, elseStore);
        return new ConditionalTransferResult<>(finishedValue, thenStore, elseStore);
    }

    /**
     * The value of a switch expression is the more specific of the value of the variable to which
     * each result expression is assigned and the type of the switch expression, which is computed
     * with the values of the result expressions, its operands.
     */
    @Override
    public TransferResult<V, S> visitSwitchExpressionNode(
            SwitchExpressionNode n, TransferInput<V, S> in) {
        S store = in.getRegularStore();
        V valueFromVar = store.getValue(n.getSwitchExpressionVar());
        V valueFromFactory = getValueFromFactory(n.getTree(), n);
        V value = moreSpecificValue(valueFromFactory, valueFromVar);
        return new RegularTransferResult<>(finishValue(value, store), store);
    }

    /** Reverse the role of the 'thenStore' and 'elseStore'. */
    @Override
    public TransferResult<V, S> visitConditionalNot(ConditionalNotNode n, TransferInput<V, S> p) {
        TransferResult<V, S> result = super.visitConditionalNot(n, p);
        S thenStore = result.getThenStore();
        S elseStore = result.getElseStore();
        return new ConditionalTransferResult<>(result.getResultValue(), elseStore, thenStore);
    }

    @Override
    public TransferResult<V, S> visitEqualTo(EqualToNode n, TransferInput<V, S> p) {
        TransferResult<V, S> res = super.visitEqualTo(n, p);

        Node leftN = n.getLeftOperand();
        Node rightN = n.getRightOperand();
        V leftV = p.getValueOfSubNode(leftN);
        V rightV = p.getValueOfSubNode(rightN);

        // If one side of equality is false and the result is already forked by the other side,
        // then them being equal means the result passed in should be flipped.
        // e.g. P(a,b) == false <==> !P(a,b)
        // TODO: Consider about a smarter way to handel this optimization, such as including boolean
        // axioms like absorption rule?
        if (res.containsTwoStores()
                && (NodeUtils.isConstantBoolean(leftN, false)
                        || NodeUtils.isConstantBoolean(rightN, false))) {
            S thenStore = res.getElseStore();
            S elseStore = res.getThenStore();
            res = new ConditionalTransferResult<>(res.getResultValue(), thenStore, elseStore);
        }

        // If annotations differ, use the one that is more precise for both
        // sides (and add it to the store if possible).
        res = strengthenAnnotationOfEqualTo(res, leftN, rightN, leftV, rightV, false);
        res = strengthenAnnotationOfEqualTo(res, rightN, leftN, rightV, leftV, false);
        return res;
    }

    @Override
    public TransferResult<V, S> visitNotEqual(NotEqualNode n, TransferInput<V, S> p) {
        TransferResult<V, S> res = super.visitNotEqual(n, p);

        Node leftN = n.getLeftOperand();
        Node rightN = n.getRightOperand();
        V leftV = p.getValueOfSubNode(leftN);
        V rightV = p.getValueOfSubNode(rightN);

        // If one side of inequality is true and the result is already forked by the other side,
        // then them being not equal means the result passed in should be flipped.
        // e.g. P(a,b) != true <==> !P(a,b)
        // TODO: Consider about a smarter way to handel this optimization, such as including boolean
        // axioms like absorption rule?
        if (res.containsTwoStores()
                && (NodeUtils.isConstantBoolean(leftN, true)
                        || NodeUtils.isConstantBoolean(rightN, true))) {
            S thenStore = res.getElseStore();
            S elseStore = res.getThenStore();
            res = new ConditionalTransferResult<>(res.getResultValue(), thenStore, elseStore);
        }

        // If annotations differ, use the one that is more precise for both
        // sides (and add it to the store if possible).
        res = strengthenAnnotationOfEqualTo(res, leftN, rightN, leftV, rightV, true);
        res = strengthenAnnotationOfEqualTo(res, rightN, leftN, rightV, leftV, true);

        return res;
    }

    /**
     * Refine the annotation of {@code secondNode} to the greatest lower bound of {@code firstValue}
     * and {@code secondValue}, if that is more precise than {@code secondValue}. Its underlying
     * type stays that of {@code secondValue}. This is possible, if {@code secondNode} is an
     * expression that is tracked by the store (e.g., a local variable or a field). Clients usually
     * call this twice with {@code firstNode} and {@code secondNode} reversed, to refine each of
     * them.
     *
     * <p>Note that when overriding this method, when a new type is inserted into the store, {@link
     * #splitAssignments} should be called, and the new type should be inserted into the store for
     * each of the resulting nodes.
     *
     * @param firstNode the node that {@code secondNode} is compared with
     * @param secondNode the node whose type to possibly refine
     * @param firstValue the abstract value of {@code firstNode}
     * @param secondValue the abstract value of {@code secondNode}
     * @param res the previous result
     * @param notEqualTo if true, indicates that the logic is flipped (i.e., the information is
     *     added to the {@code elseStore} instead of the {@code thenStore}) for a not-equal
     *     comparison
     * @return the conditional transfer result (if information has been added), or {@code res}
     */
    protected TransferResult<V, S> strengthenAnnotationOfEqualTo(
            TransferResult<V, S> res,
            Node firstNode,
            Node secondNode,
            V firstValue,
            V secondValue,
            boolean notEqualTo) {
        // Only need to insert if the second value is actually different.
        if (firstValue != null && !firstValue.equals(secondValue)) {
            // The second node has both values, so it gets their greatest lower bound.
            V refinedValue =
                    secondValue == null ? firstValue : secondValue.refineToEqualValue(firstValue);
            if (refinedValue != null && !refinedValue.equals(secondValue)) {
                List<Node> secondParts = splitAssignments(secondNode);
                for (Node secondPart : secondParts) {
                    JavaExpression secondInternal = JavaExpression.fromNode(secondPart);
                    if (!secondInternal.isPure(analysis.atypeFactory)) {
                        continue;
                    }
                    if (CFAbstractStore.canInsertJavaExpression(secondInternal)) {
                        S thenStore = res.getThenStore();
                        S elseStore = res.getElseStore();
                        if (notEqualTo) {
                            elseStore.insertValue(secondInternal, refinedValue);
                        } else {
                            thenStore.insertValue(secondInternal, refinedValue);
                        }
                        // To handle `(a = b = c) == x`, repeat for all insertable receivers of
                        // splitted assignments instead of returning.
                        res =
                                new ConditionalTransferResult<>(
                                        res.getResultValue(), thenStore, elseStore);
                    }
                }
            }
        }
        return res;
    }

    /**
     * Takes a node, and either returns the node itself again (as a singleton list), or if the node
     * is an assignment node, returns the lhs and rhs (where splitAssignments is applied recursively
     * to the rhs -- that is, it is possible that the rhs does not appear in the result, but rather
     * its lhs and rhs do).
     *
     * @param node possibly an assignment node
     * @return a list containing all the right- and left-hand sides in the given assignment node; it
     *     contains just the node itself if it is not an assignment)
     */
    @SideEffectFree
    protected List<Node> splitAssignments(Node node) {
        if (!(node instanceof AssignmentNode)) {
            return Collections.singletonList(node);
        }
        List<Node> result = new ArrayList<>(2);
        while (node instanceof AssignmentNode) {
            AssignmentNode a = (AssignmentNode) node;
            result.add(a.getTarget());
            node = a.getExpression();
        }
        result.add(node);
        return result;
    }

    @Override
    public TransferResult<V, S> visitAssignment(AssignmentNode n, TransferInput<V, S> in) {
        Node lhs = n.getTarget();
        Node rhs = n.getExpression();

        V rhsValue = in.getValueOfSubNode(rhs);

        /* NO-AFU
        if (shouldPerformWholeProgramInference(n.getTree(), lhs.getTree())) {
          // Fields defined in interfaces are LocalVariableNodes with ElementKind of FIELD.
          if (lhs instanceof FieldAccessNode
              || (lhs instanceof LocalVariableNode
                  && ((LocalVariableNode) lhs).getElement().getKind() == ElementKind.FIELD)) {
            // Updates inferred field type
            analysis.atypeFactory.getWholeProgramInference().updateFromFieldAssignment(lhs, rhs);
          } else if (lhs instanceof LocalVariableNode
              && ((LocalVariableNode) lhs).getElement().getKind() == ElementKind.PARAMETER) {
            // lhs is a formal parameter of some method
            VariableElement param = ((LocalVariableNode) lhs).getElement();
            analysis
                .atypeFactory
                .getWholeProgramInference()
                .updateFromFormalParameterAssignment((LocalVariableNode) lhs, rhs, param);
          }
        */

        if (n.isSynthetic() && in.containsTwoStores()) {
            // This is a synthetic assignment node created for a ternary expression. In this case
            // the `then` and `else` store are not merged.
            S thenStore = in.getThenStore();
            S elseStore = in.getElseStore();
            processCommonAssignment(in, lhs, rhs, thenStore, rhsValue);
            processCommonAssignment(in, lhs, rhs, elseStore, rhsValue);
            return new ConditionalTransferResult<>(
                    finishValue(rhsValue, thenStore, elseStore), thenStore, elseStore);
        } else {
            S store = in.getRegularStore();
            processCommonAssignment(in, lhs, rhs, store, rhsValue);
            return new RegularTransferResult<>(finishValue(rhsValue, store), store);
        }
    }

    @Override
    public TransferResult<V, S> visitReturn(ReturnNode n, TransferInput<V, S> p) {
        TransferResult<V, S> result = super.visitReturn(n, p);

        /* NO-AFU
        if (shouldPerformWholeProgramInference(n.getTree())) {
          // Retrieves class containing the method
          ClassTree classTree = analysis.getEnclosingClass(n.getTree());
          // classTree is null e.g. if this is a return statement in a lambda.
          if (classTree == null) {
            return result;
          }
          ClassSymbol classSymbol = (ClassSymbol) TreeUtils.elementFromDeclaration(classTree);

          ExecutableElement methodElem =
              TreeUtils.elementFromDeclaration(analysis.getEnclosingMethod(n.getTree()));

          Map<AnnotatedDeclaredType, ExecutableElement> overriddenMethods =
              AnnotatedTypes.overriddenMethods(
                  analysis.atypeFactory.getElementUtils(), analysis.atypeFactory, methodElem);

          // Updates the inferred return type of the method
          analysis
              .atypeFactory
              .getWholeProgramInference()
              .updateFromReturn(
                  n, classSymbol, analysis.getEnclosingMethod(n.getTree()), overriddenMethods);
        }
        */

        return result;
    }

    @Override
    public TransferResult<V, S> visitLambdaResultExpression(
            LambdaResultExpressionNode n, TransferInput<V, S> in) {
        return n.getResult().accept(this, in);
    }

    /**
     * Determine abstract value of right-hand side and update the store accordingly.
     *
     * @param in the store(s) before the assignment
     * @param lhs the left-hand side of the assignment
     * @param rhs the right-hand side of the assignment
     * @param store the regular input store (from {@code in})
     * @param rhsValue the value of the right-hand side of the assignment
     */
    protected void processCommonAssignment(
            TransferInput<V, S> in, Node lhs, Node rhs, S store, V rhsValue) {

        // update information in the store
        store.updateForAssignment(lhs, rhsValue);
    }

    @Override
    public TransferResult<V, S> visitObjectCreation(ObjectCreationNode n, TransferInput<V, S> p) {
        /* NO-AFU
        if (shouldPerformWholeProgramInference(n.getTree())) {
          NewClassTree newClassTree = n.getTree();
          // Can't infer annotations on an anonymous constructor, so use the super constructor.
          ExecutableElement constructorElt = TreeUtils.getSuperConstructor(newClassTree);
          if (newClassTree.getClassBody() == null || !TreeUtils.hasSyntheticArgument(newClassTree)) {
            // TODO: WPI could be changed to handle the synthetic argument, but for now just
            // don't infer annotations for those new class trees.
            analysis
                .atypeFactory
                .getWholeProgramInference()
                .updateFromObjectCreation(
                    "<unknown from visitObjectCreation>", n, constructorElt, p.getRegularStore());
          }
        }
        */
        NewClassTree newClassTree = n.getTree();
        ExecutableElement constructorElt = TreeUtils.getSuperConstructor(newClassTree);
        S store = p.getRegularStore();
        // add new information based on postcondition
        processPostconditions(n, store, constructorElt, newClassTree);
        return super.visitObjectCreation(n, p);
    }

    @Override
    public TransferResult<V, S> visitMethodInvocation(
            MethodInvocationNode n, TransferInput<V, S> in) {

        if (in.containsTwoStores() && isSyntheticBooleanConversion(n)) {
            // The CFG boxes a boolean with Boolean.valueOf and unboxes a Boolean with booleanValue
            // (see CFGTranslationPhaseOne.box and unbox). The conversion keeps the truth of the
            // value, so the stores for the operand being true and false are the stores for the
            // result being true and false. Keeping them makes a conditional postcondition on a
            // method that returns Boolean work: at its `return cond;`, which boxes cond, and at a
            // call `if (m())`, which unboxes the result. Both methods are side-effect-free, so the
            // stores need no update.
            ExpressionTree invocationTree = n.getTree();
            V resValue = invocationTree == null ? null : getValueFromFactory(invocationTree, n);
            S thenStore = in.getThenStore();
            S elseStore = in.getElseStore();
            return new ConditionalTransferResult<>(
                    finishValue(resValue, thenStore, elseStore), thenStore, elseStore);
        }

        S store = in.getRegularStore();
        ExecutableElement method = n.getTarget().getMethod();

        /* NO-AFU
               // Perform WPI before the store has been side-effected.
               if (shouldPerformWholeProgramInference(n.getTree(), method)) {
                   // Updates the inferred parameter types of the invoked method.
                   analysis.atypeFactory
                           .getWholeProgramInference()
                           .updateFromMethodInvocation(n, method, store);
               }
        */

        ExpressionTree invocationTree = n.getTree();

        // Determine the abstract value for the method call.
        // look up the call's value from factory
        V factoryValue = (invocationTree == null) ? null : getValueFromFactory(invocationTree, n);
        // look up the call's value in the store (if possible)
        V storeValue = store.getValue(n);
        V resValue = moreSpecificValue(factoryValue, storeValue);

        store.updateForMethodCall(n, analysis.atypeFactory, resValue);

        // add new information based on postcondition
        processPostconditions(n, store, method, invocationTree);

        if (TypesUtils.isBooleanType(method.getReturnType())) {
            S thenStore = store;
            S elseStore = thenStore.copy();

            // add new information based on conditional postcondition
            processConditionalPostconditions(n, method, invocationTree, thenStore, elseStore);

            return new ConditionalTransferResult<>(
                    finishValue(resValue, thenStore, elseStore), thenStore, elseStore);
        } else {
            return new RegularTransferResult<>(finishValue(resValue, store), store);
        }
    }

    /**
     * Returns true if {@code n} is a call that the CFG synthesized to box a {@code boolean} or to
     * unbox a {@code Boolean}: {@code Boolean.valueOf(boolean)} or {@code Boolean.booleanValue()}.
     *
     * @param n a method invocation node
     * @return true if {@code n} boxes a {@code boolean} or unboxes a {@code Boolean}
     */
    private boolean isSyntheticBooleanConversion(MethodInvocationNode n) {
        if (n.getInSource()) {
            return false;
        }
        ExecutableElement method = n.getTarget().getMethod();
        TypeElement owner = ElementUtils.enclosingTypeElement(method);
        return owner != null
                && owner.getQualifiedName().contentEquals("java.lang.Boolean")
                && TypesUtils.isBooleanType(method.getReturnType());
    }

    @Override
    public TransferResult<V, S> visitDeconstructorPattern(
            DeconstructorPatternNode n, TransferInput<V, S> in) {
        // TODO: Implement getting the type of a DeconstructorPatternTree.
        V value = null;
        return createTransferResult(value, in);
    }

    @Override
    public TransferResult<V, S> visitAnyPattern(AnyPatternNode n, TransferInput<V, S> in) {
        // This is an unnamed variable, so ignored it.
        V value = null;
        return createTransferResult(value, in);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Refines each binding variable of the pattern, if any, with the qualifiers of the value
     * that its type pattern is matched against: the operand of the {@code instanceof} for a
     * top-level type pattern, and the record component for a type pattern that is nested in a
     * record pattern.
     */
    @Override
    public TransferResult<V, S> visitInstanceOf(InstanceOfNode node, TransferInput<V, S> in) {
        TransferResult<V, S> result = super.visitInstanceOf(node, in);
        ExpressionTree exprTree = node.getTree().getExpression();
        AnnotatedTypeMirror exprType = analysis.atypeFactory.getAnnotatedType(exprTree);
        Node patternNode = node.getPatternNode();
        if (patternNode instanceof LocalVariableNode) {
            refineBindingVariable((LocalVariableNode) patternNode, exprType, in.getRegularStore());
        } else if (patternNode instanceof DeconstructorPatternNode) {
            for (LocalVariableNode bindingVar :
                    ((DeconstructorPatternNode) patternNode).getBindingVariables()) {
                if (bindingVar.getTree() instanceof VariableTree) {
                    AnnotatedTypeMirror componentType =
                            AnnotatedTypes.getRecordComponentType(
                                    analysis.atypeFactory, (VariableTree) bindingVar.getTree());
                    if (componentType != null) {
                        refineBindingVariable(bindingVar, componentType, in.getRegularStore());
                    }
                }
            }
        }

        // The "reference type" is the type after "instanceof".
        Tree refTypeTree = node.getTree().getType();
        if (TreeUtils.getOutermostAnnotatedTypeTree(refTypeTree) != null) {
            AnnotatedTypeMirror refType = analysis.atypeFactory.getAnnotatedType(refTypeTree);
            if (analysis.atypeFactory.getTypeHierarchy().isSubtype(refType, exprType)
                    && !refType.getAnnotations().equals(exprType.getAnnotations())
                    && !exprType.getAnnotations().isEmpty()) {
                JavaExpression expr = JavaExpression.fromNode(node.getOperand());
                for (AnnotationMirror anno : refType.getAnnotations()) {
                    in.getRegularStore().insertOrRefine(expr, anno);
                }
                return new RegularTransferResult<>(result.getResultValue(), in.getRegularStore());
            }
        }
        return result;
    }

    /**
     * Refines {@code bindingVar} in {@code store} with the primary qualifiers of {@code
     * matchedType}, the type of the value that the variable's type pattern is matched against.
     *
     * @param bindingVar a binding variable
     * @param matchedType the type of the value that the variable's type pattern is matched against
     * @param store the store to refine
     */
    private void refineBindingVariable(
            LocalVariableNode bindingVar, AnnotatedTypeMirror matchedType, S store) {
        JavaExpression expr = JavaExpression.fromNode(bindingVar);
        for (AnnotationMirror anno : matchedType.getAnnotations()) {
            store.insertOrRefine(expr, anno);
        }
    }

    /* NO-AFU
     * Returns true if whole-program inference should be performed. If the tree is in the scope of
     * a @SuppressWarnings, then this method returns false.
     *
     * @param tree a tree
     * @return true if to perform whole-program inference on the tree
     */
    /* NO-AFU
    protected boolean shouldPerformWholeProgramInference(Tree tree) {
      TreePath path = this.analysis.atypeFactory.getPath(tree);
      return infer && (tree == null || !analysis.checker.shouldSuppressWarnings(path, ""));
    }
    */

    /* NO-AFU
     * Returns true if whole-program inference should be performed. If the expressionTree or lhsTree
     * is in the scope of a @SuppressWarnings, then this method returns false.
     *
     * @param expressionTree the right-hand side of an assignment
     * @param lhsTree the left-hand side of an assignment
     * @return true if to perform whole-program inference
     */
    /* NO-AFU
    protected boolean shouldPerformWholeProgramInference(Tree expressionTree, Tree lhsTree) {
      // Check that infer is true and the tree isn't in scope of a @SuppressWarnings
      // before calling InternalUtils.symbol(lhs).
      if (!shouldPerformWholeProgramInference(expressionTree)) {
        return false;
      }
      Element elt = TreeUtils.elementFromTree(lhsTree);
      return !analysis.checker.shouldSuppressWarnings(elt, "");
    }
    */

    /* NO-AFU
     * Returns true if whole-program inference should be performed. If the tree or element is in the
     * scope of a @SuppressWarnings, then this method returns false.
     *
     * @param tree a tree
     * @param elt its element
     * @return true if to perform whole-program inference
     */
    /* NO-AFU
    private boolean shouldPerformWholeProgramInference(Tree tree, Element elt) {
        return shouldPerformWholeProgramInference(tree)
                && !analysis.checker.shouldSuppressWarnings(elt, "");
    }
    */

    /**
     * Add information from the postconditions of a method to the store after an invocation.
     *
     * @param invocationNode a method call or an object creation
     * @param store a store; is side-effected by this method
     * @param executableElement the method or constructor being called
     * @param invocationTree the tree for the method call or for the object creation
     */
    protected void processPostconditions(
            Node invocationNode,
            S store,
            ExecutableElement executableElement,
            ExpressionTree invocationTree) {
        ContractsFromMethod contractsUtils = analysis.atypeFactory.getContractsFromMethod();
        Set<Postcondition> postconditions = contractsUtils.getPostconditions(executableElement);
        processPostconditionsAndConditionalPostconditions(
                invocationNode, invocationTree, store, null, postconditions);
    }

    /**
     * Add information from the conditional postconditions of a method to the stores after an
     * invocation.
     *
     * @param invocationNode a method call
     * @param methodElement the method being called
     * @param invocationTree the tree for the method call
     * @param thenStore the "then" store; is side-effected by this method
     * @param elseStore the "else" store; is side-effected by this method
     */
    protected void processConditionalPostconditions(
            MethodInvocationNode invocationNode,
            ExecutableElement methodElement,
            ExpressionTree invocationTree,
            S thenStore,
            S elseStore) {
        ContractsFromMethod contractsUtils = analysis.atypeFactory.getContractsFromMethod();
        Set<ConditionalPostcondition> conditionalPostconditions =
                contractsUtils.getConditionalPostconditions(methodElement);
        processPostconditionsAndConditionalPostconditions(
                invocationNode, invocationTree, thenStore, elseStore, conditionalPostconditions);
    }

    /**
     * Add information from the postconditions and conditional postconditions of a method to the
     * stores after an invocation.
     *
     * @param invocationNode a method call node or an object creation node
     * @param invocationTree the tree for the method call or for the object creation
     * @param thenStore the "then" store; is side-effected by this method
     * @param elseStore the "else" store; is side-effected by this method
     * @param postconditions the postconditions
     */
    private void processPostconditionsAndConditionalPostconditions(
            Node invocationNode,
            ExpressionTree invocationTree,
            S thenStore,
            S elseStore,
            Set<? extends Contract> postconditions) {

        if (postconditions.isEmpty()) {
            return;
        }

        StringToJavaExpression stringToJavaExpr = null;
        if (invocationNode instanceof MethodInvocationNode) {
            stringToJavaExpr =
                    stringExpr ->
                            StringToJavaExpression.atMethodInvocation(
                                    stringExpr,
                                    (MethodInvocationNode) invocationNode,
                                    analysis.checker);
        } else if (invocationNode instanceof ObjectCreationNode) {
            stringToJavaExpr =
                    stringExpr ->
                            StringToJavaExpression.atConstructorInvocation(
                                    stringExpr, (NewClassTree) invocationTree, analysis.checker);
        } else {
            throw new BugInCF(
                    "CFAbstractTransfer.processPostconditionsAndConditionalPostconditions"
                            + " expects a MethodInvocationNode or ObjectCreationNode argument;"
                            + " received a "
                            + invocationNode.getClass().getSimpleName());
        }

        List<JavaExpression> impureActuals = impureActuals(invocationNode);
        Map<Integer, Set<Integer>> changedActuals = changedActuals(invocationNode, thenStore);

        for (Contract p : postconditions) {
            if (!changedActuals.isEmpty()
                    && mentionsChangedActual(
                            formalsInContract(
                                    p,
                                    (ExecutableElement) TreeUtils.elementFromUse(invocationTree)),
                            changedActuals)) {
                continue;
            }

            // Viewpoint-adapt to the method use (the call site).
            AnnotationMirror anno =
                    p.viewpointAdaptDependentTypeAnnotation(
                            analysis.atypeFactory, stringToJavaExpr, /* errorTree= */ null);

            String expressionString = p.expressionString;
            try {
                JavaExpression je = stringToJavaExpr.toJavaExpression(expressionString);

                // "insertOrRefine" is called so that the postcondition information is added to any
                // existing information rather than replacing it.  If the called method is not
                // side-effect-free, then the values that might have been changed by the method call
                // are removed from the store before this method is called.
                // A contract that mentions a call is a fact about the next evaluation of that
                // call, so an impure call is permitted. But if the contract expression contains an
                // actual receiver or argument that is an impure call, the fact is about a value
                // that has already been computed, which a later evaluation can change.
                boolean permitImpure = true;
                for (JavaExpression impureActual : impureActuals) {
                    if (je.containsSyntacticEqualJavaExpression(impureActual)) {
                        permitImpure = false;
                        break;
                    }
                }
                if (p.kind == Contract.Kind.CONDITIONALPOSTCONDITION) {
                    S store = ((ConditionalPostcondition) p).resultValue ? thenStore : elseStore;
                    store.insertOrRefine(je, anno, permitImpure);
                } else {
                    thenStore.insertOrRefine(je, anno, permitImpure);
                }
            } catch (JavaExpressionParseException e) {
                // report errors here
                if (e.isFlowParseError()) {
                    Object[] args = new Object[e.args.length + 1];
                    args[0] =
                            ElementUtils.getSimpleSignature(
                                    (ExecutableElement) TreeUtils.elementFromUse(invocationTree));
                    System.arraycopy(e.args, 0, args, 1, e.args.length);
                    analysis.checker.reportError(
                            invocationTree, "flowexpr.parse.error.postcondition", args);
                } else {
                    analysis.checker.report(invocationTree, new DiagMessage(e));
                }
            }
        }
    }

    /** A case produces no value, but it may imply some facts about switch selector expression. */
    @Override
    public TransferResult<V, S> visitCase(CaseNode n, TransferInput<V, S> in) {
        S store = in.getRegularStore();
        TransferResult<V, S> lubResult = null;
        // Case operands are the case constants. For example, A, B and C in case A, B, C:.
        // This method refines the type of the selector expression and the synthetic variable that
        // represents the selector expression to the type of the case constant if it is more
        // precise.
        // If there are multiple case constants then a new store is created for each case constant
        // and then they are lubbed. This method returns the lubbed result.
        AssignmentNode assign = n.getSwitchOperand();
        V switchValue = store.getValue(JavaExpression.fromNode(assign.getTarget()));
        for (Node caseOperand : n.getCaseOperands()) {
            TransferResult<V, S> result =
                    new ConditionalTransferResult<>(
                            finishValue(null, store),
                            in.getThenStore().copy(),
                            in.getElseStore().copy(),
                            false);
            V caseValue = in.getValueOfSubNode(caseOperand);
            result =
                    strengthenAnnotationOfEqualTo(
                            result,
                            caseOperand,
                            assign.getExpression(),
                            caseValue,
                            switchValue,
                            false);
            // Update value of switch temporary variable
            result =
                    strengthenAnnotationOfEqualTo(
                            result, caseOperand, assign.getTarget(), caseValue, switchValue, false);

            // Lub the result of one case label constant with the result of the others.
            if (lubResult == null) {
                lubResult = result;
            } else {
                S thenStore = lubResult.getThenStore().leastUpperBound(result.getThenStore());
                S elseStore = lubResult.getElseStore().leastUpperBound(result.getElseStore());
                lubResult =
                        new ConditionalTransferResult<>(
                                null,
                                thenStore,
                                elseStore,
                                lubResult.storeChanged() || result.storeChanged());
            }
        }
        return lubResult;
    }

    // /**
    //  * In a cast {@code (@A C) e} of some expression {@code e} to a new type {@code @A C}, we
    // usually
    //  * take the annotation of the type {@code C} (here {@code @A}). However, if the inferred
    //  * annotation of {@code e} is more precise, we keep that one.
    //  */
    // @Override
    // public TransferResult<V, S> visitTypeCast(TypeCastNode n,
    // TransferInput<V, S> p) {
    // TransferResult<V, S> result = super.visitTypeCast(n, p);
    // V value = result.getResultValue();
    // V operandValue = p.getValueOfSubNode(n.getOperand());
    // // Normally we take the value of the type cast node. However, if the old
    // // flow-refined value was more precise, we keep that value.
    // V resultValue = moreSpecificValue(value, operandValue);
    // result.setResultValue(resultValue);
    // return result;
    // }

    /**
     * Returns the abstract value of {@code (value1, value2)} that is more specific. If the two are
     * incomparable, then {@code value1} is returned.
     *
     * @param value1 an abstract value
     * @param value2 another abstract value
     * @return the more specific value of the two parameters, or, if they are incomparable, {@code
     *     value1}
     */
    @Pure
    public V moreSpecificValue(V value1, V value2) {
        if (value1 == null) {
            return value2;
        }
        if (value2 == null) {
            return value1;
        }
        return value1.mostSpecific(value2, value1);
    }

    @Override
    public TransferResult<V, S> visitVariableDeclaration(
            VariableDeclarationNode n, TransferInput<V, S> p) {
        S store = p.getRegularStore();
        return new RegularTransferResult<>(finishValue(null, store), store);
    }

    @Override
    public TransferResult<V, S> visitWideningConversion(
            WideningConversionNode n, TransferInput<V, S> p) {
        // Combine annotations from the operand with the wide type.
        // We don't call super.visitWideningConversion here because its only effect is to compute
        // a value via getValueFromFactory that we would immediately discard via setResultValue.
        // Building the result directly also means finishValue is called once with the actual
        // returned value, instead of once with a discarded value plus once via setResultValue.
        V operandValue = p.getValueOfSubNode(n.getOperand());
        V widenedValue = getWidenedValue(n.getType(), operandValue);
        return createTransferResult(widenedValue, p);
    }

    /**
     * Returns an abstract value with the given {@code type} and the annotations from {@code
     * annotatedValue}, adapted for narrowing. This is only called at a narrowing conversion.
     *
     * @param type the type to narrow to
     * @param annotatedValue the type to narrow from
     * @return an abstract value with the given {@code type} and the annotations from {@code
     *     annotatedValue}; returns null if {@code annotatedValue} is null
     */
    @SideEffectFree
    protected @PolyNull V getNarrowedValue(TypeMirror type, @PolyNull V annotatedValue) {
        if (annotatedValue == null) {
            return null;
        }
        AnnotationMirrorSet narrowedAnnos =
                analysis.atypeFactory.getNarrowedAnnotations(
                        annotatedValue.getAnnotations(),
                        annotatedValue.getUnderlyingType().getKind(),
                        type.getKind());

        return analysis.createAbstractValue(narrowedAnnos, type);
    }

    /**
     * Returns an abstract value with the given {@code type} and the annotations from {@code
     * annotatedValue}, adapted for widening. This is only called at a widening conversion.
     *
     * @param type the type to widen to
     * @param annotatedValue the type to widen from
     * @return an abstract value with the given {@code type} and the annotations from {@code
     *     annotatedValue}; returns null if {@code annotatedValue} is null
     */
    @SideEffectFree
    protected @PolyNull V getWidenedValue(TypeMirror type, @PolyNull V annotatedValue) {
        if (annotatedValue == null) {
            return null;
        }
        AnnotationMirrorSet widenedAnnos =
                analysis.atypeFactory.getWidenedAnnotations(
                        annotatedValue.getAnnotations(),
                        annotatedValue.getUnderlyingType().getKind(),
                        type.getKind());

        return analysis.createAbstractValue(widenedAnnos, type);
    }

    @Override
    public TransferResult<V, S> visitNarrowingConversion(
            NarrowingConversionNode n, TransferInput<V, S> p) {
        // Combine annotations from the operand with the narrow type.  See the comment on
        // visitWideningConversion for why super is not called.
        V operandValue = p.getValueOfSubNode(n.getOperand());
        V narrowedValue = getNarrowedValue(n.getType(), operandValue);
        return createTransferResult(narrowedValue, p);
    }

    @Override
    public TransferResult<V, S> visitStringConversion(
            StringConversionNode n, TransferInput<V, S> p) {
        // See the comment on visitWideningConversion for why super is not called.
        return createTransferResult(p.getValueOfSubNode(n.getOperand()), p);
    }

    @Override
    public TransferResult<V, S> visitExpressionStatement(
            ExpressionStatementNode n, TransferInput<V, S> vsTransferInput) {
        // Merge the input
        S info = vsTransferInput.getRegularStore();
        return new RegularTransferResult<>(finishValue(null, info), info);
    }

    /**
     * Inserts newAnno as the value into all stores (conditional or not) in the result for node.
     * This is a utility method for subclasses.
     *
     * @param result the TransferResult holding the stores to modify
     * @param target the receiver whose value should be modified
     * @param newAnno the new value
     */
    protected static void insertIntoStores(
            TransferResult<CFValue, CFStore> result,
            JavaExpression target,
            AnnotationMirror newAnno) {
        if (result.containsTwoStores()) {
            result.getThenStore().insertValue(target, newAnno);
            result.getElseStore().insertValue(target, newAnno);
        } else {
            result.getRegularStore().insertValue(target, newAnno);
        }
    }

    /**
     * Returns the expressions of the actual receiver, if any, and the arguments of the given
     * invocation, as they occur in a viewpoint-adapted contract.
     *
     * @param invocationNode a method call node or an object creation node
     * @return the expressions of the actual receiver, if any, and the arguments of the invocation
     */
    private static List<JavaExpression> actuals(Node invocationNode) {
        List<JavaExpression> actuals = new ArrayList<>();
        List<Node> arguments;
        if (invocationNode instanceof MethodInvocationNode) {
            MethodInvocationNode call = (MethodInvocationNode) invocationNode;
            actuals.add(JavaExpression.fromNode(call.getTarget().getReceiver()));
            arguments = call.getArguments();
        } else {
            arguments = ((ObjectCreationNode) invocationNode).getArguments();
        }
        for (Node argument : arguments) {
            actuals.add(JavaExpression.fromNodeWithoutUnboxing(argument));
        }
        return actuals;
    }

    /**
     * Returns the actual receiver and arguments of the given invocation that are not pure.
     *
     * @param invocationNode a method call node or an object creation node
     * @return the actual receiver and arguments of the invocation that are not pure
     */
    private List<JavaExpression> impureActuals(Node invocationNode) {
        List<JavaExpression> result = new ArrayList<>();
        for (JavaExpression je : actuals(invocationNode)) {
            if (!je.isPure(analysis.atypeFactory)) {
                result.add(je);
            }
        }
        return result;
    }

    /**
     * Returns the actual receiver and arguments of the given invocation whose expressions can have
     * another value after the invocation than the one that was passed. A postcondition is about the
     * passed values, so it might not hold for such an expression. The value of an actual can change
     * in two ways:
     *
     * <ul>
     *   <li>The evaluation of a later argument changes it, as in {@code map.put(i, i++)}. No
     *       postcondition that mentions the actual holds.
     *   <li>The invoked method changes it, as in {@code map.put(map.size(), v)}. This is only
     *       considered for an actual that contains a method call and depends on the receiver of the
     *       invocation, or on an argument of a static method. A postcondition does not hold if it
     *       mentions both, as {@code @EnsuresKeyFor(value = "#1", map = "this")} does. Otherwise,
     *       as for {@code @EnsuresNonNull("#1")} and {@code map.check(map.get(k))}, the method is
     *       assumed not to change the value. It is also assumed not to assign a field or an array
     *       element that is an actual, as in {@code map.put(this.f, v)}.
     * </ul>
     *
     * <p>An actual is represented by its index: 0 is the receiver and 1 is the first argument.
     *
     * @param invocationNode a method call node or an object creation node
     * @param store the store after the invocation
     * @return a map from each actual that can change to the actuals because of which it can change,
     *     which contain the actual itself if a later argument changes it
     * @see #mentionsChangedActual
     */
    protected final Map<Integer, Set<Integer>> changedActuals(Node invocationNode, S store) {
        List<JavaExpression> actuals = actuals(invocationNode);
        // The index of the first expression in `actuals`.
        int firstIndex;
        List<? extends ExpressionTree> argumentTrees;
        // The method, if it is a method with side effects.
        ExecutableElement method = null;
        if (invocationNode instanceof MethodInvocationNode) {
            MethodInvocationNode call = (MethodInvocationNode) invocationNode;
            MethodInvocationTree tree = call.getTree();
            firstIndex = 0;
            argumentTrees = tree == null ? Collections.emptyList() : tree.getArguments();
            ExecutableElement invoked = call.getTarget().getMethod();
            if (!analysis.atypeFactory.isSideEffectFree(invoked)) {
                method = invoked;
            }
        } else {
            firstIndex = 1;
            argumentTrees = ((ObjectCreationNode) invocationNode).getTree().getArguments();
        }

        Map<Integer, Set<Integer>> result = new HashMap<>();
        for (int i = 0; i < actuals.size(); i++) {
            JavaExpression actual = actuals.get(i);
            int index = firstIndex + i;
            int numEvaluated = Math.min(index, argumentTrees.size());
            List<? extends ExpressionTree> laterArguments =
                    argumentTrees.subList(numEvaluated, argumentTrees.size());
            if (new ChangeScanner(actual).scan(laterArguments, null) != null) {
                result.computeIfAbsent(index, k -> new HashSet<>()).add(index);
            }
            if (method != null && actual.containsOfClass(MethodCall.class)) {
                int numCauses = ElementUtils.isStatic(method) ? actuals.size() : 1;
                for (int j = 0; j < numCauses; j++) {
                    JavaExpression cause = actuals.get(j);
                    if (j != i
                            && cause.isModifiableByOtherCode()
                            && dependsOn(actual, cause, store)) {
                        result.computeIfAbsent(index, k -> new HashSet<>()).add(j);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns true if {@code expression} contains {@code other} or an expression that might be an
     * alias of it.
     *
     * @param expression an expression
     * @param other an expression whose value is modifiable
     * @param store the store in which to look for aliases
     * @return true if {@code expression} contains {@code other} or a possible alias of it
     */
    private boolean dependsOn(JavaExpression expression, JavaExpression other, S store) {
        if (expression.containsSyntacticEqualJavaExpression(other)
                || expression.containsModifiableAliasOf(store, other)) {
            return true;
        }
        if (!(other instanceof ThisReference || other instanceof SuperReference)) {
            return false;
        }
        // The `this` and the `super` of a class are the same object.
        boolean[] result = new boolean[] {false};
        new JavaExpressionScanner<Void>() {
            @Override
            protected Void visitThisReference(ThisReference thisExpr, Void p) {
                result[0] |= SuperReference.isSuperAndThisOfSameClass(thisExpr, other);
                return null;
            }

            @Override
            protected Void visitSuperReference(SuperReference superExpr, Void p) {
                result[0] |= SuperReference.isSuperAndThisOfSameClass(superExpr, other);
                return null;
            }
        }.scan(expression, null);
        return result[0];
    }

    /**
     * Returns true if a fact that holds after an invocation mentions an actual that has changed,
     * and the actual because of which it has changed.
     *
     * @param mentioned the indices of the actuals that the fact mentions
     * @param changedActuals the result of {@link #changedActuals}
     * @return true if the fact might not hold for the expressions of the actuals
     */
    protected final boolean mentionsChangedActual(
            Set<Integer> mentioned, Map<Integer, Set<Integer>> changedActuals) {
        for (Map.Entry<Integer, Set<Integer>> entry : changedActuals.entrySet()) {
            if (mentioned.contains(entry.getKey())
                    && !Collections.disjoint(mentioned, entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the indices of the formal parameters that a contract mentions, in its expression or
     * in its annotation. The receiver has index 0 and the first parameter has index 1.
     *
     * @param contract a contract
     * @param method the method or constructor that has the contract
     * @return the indices of the formal parameters that the contract mentions
     */
    private Set<Integer> formalsInContract(Contract contract, ExecutableElement method) {
        Set<Integer> result = new HashSet<>();
        List<FormalParameter> parameters = JavaExpression.getFormalParameters(method);
        StringToJavaExpression addFormals =
                expression -> {
                    JavaExpression je =
                            StringToJavaExpression.atMethodDecl(
                                    expression, method, analysis.checker);
                    if (je.containsOfClass(ThisReference.class)
                            || je.containsOfClass(SuperReference.class)) {
                        result.add(0);
                    }
                    for (FormalParameter parameter : parameters) {
                        if (je.containsSyntacticEqualJavaExpression(parameter)) {
                            result.add(parameter.getIndex());
                        }
                    }
                    return je;
                };
        contract.viewpointAdaptDependentTypeAnnotation(
                analysis.atypeFactory, addFormals, /* errorTree= */ null);
        try {
            addFormals.toJavaExpression(contract.expressionString);
        } catch (JavaExpressionParseException e) {
            // The caller parses the expression again and reports the error.
        }
        return result;
    }

    /**
     * Determines whether the evaluation of a tree can change the value of a Java expression:
     * whether the tree assigns a local variable of the expression, or the expression depends on a
     * field, an array element, or a method call and the tree assigns a field or an array element or
     * calls a method with side effects. The result of a scan is true or null.
     */
    private final class ChangeScanner extends TreeScanner<@Nullable Boolean, Void> {

        /** The expression whose value the scanned tree can change. */
        private final JavaExpression expression;

        /** True if the expression depends on a field, an array element, or a method call. */
        private final boolean dependsOnHeap;

        /**
         * Creates a ChangeScanner.
         *
         * @param expression the expression whose value the scanned tree can change
         */
        ChangeScanner(JavaExpression expression) {
            this.expression = expression;
            this.dependsOnHeap =
                    expression.isAssignableByOtherCode()
                            || expression.containsOfClass(MethodCall.class);
        }

        /**
         * Returns true if the assignment of {@code variable} can change the value of the
         * expression.
         *
         * @param variable the left-hand side of an assignment
         * @return true if the assignment of {@code variable} can change the value, or null
         */
        private @Nullable Boolean isChangedByAssignment(ExpressionTree variable) {
            Element element = TreeUtils.elementFromTree(TreeUtils.withoutParens(variable));
            // The element of an array access is null.
            boolean isLocalVariable = element != null && !element.getKind().isField();
            boolean changed =
                    isLocalVariable
                            ? expression.containsSyntacticEqualJavaExpression(
                                    new LocalVariable((VariableElement) element))
                            : dependsOnHeap;
            return changed ? true : null;
        }

        @Override
        public @Nullable Boolean reduce(@Nullable Boolean r1, @Nullable Boolean r2) {
            return r1 != null ? r1 : r2;
        }

        @Override
        public @Nullable Boolean visitAssignment(AssignmentTree tree, Void p) {
            return reduce(
                    isChangedByAssignment(tree.getVariable()), super.visitAssignment(tree, p));
        }

        @Override
        public @Nullable Boolean visitCompoundAssignment(CompoundAssignmentTree tree, Void p) {
            return reduce(
                    isChangedByAssignment(tree.getVariable()),
                    super.visitCompoundAssignment(tree, p));
        }

        @Override
        public @Nullable Boolean visitUnary(UnaryTree tree, Void p) {
            Boolean result = super.visitUnary(tree, p);
            switch (tree.getKind()) {
                case PREFIX_INCREMENT:
                case PREFIX_DECREMENT:
                case POSTFIX_INCREMENT:
                case POSTFIX_DECREMENT:
                    return reduce(isChangedByAssignment(tree.getExpression()), result);
                default:
                    return result;
            }
        }

        @Override
        public @Nullable Boolean visitMethodInvocation(MethodInvocationTree tree, Void p) {
            if (dependsOnHeap
                    && !analysis.atypeFactory.isSideEffectFree(TreeUtils.elementFromUse(tree))) {
                return true;
            }
            return super.visitMethodInvocation(tree, p);
        }

        @Override
        public @Nullable Boolean visitAnnotation(AnnotationTree tree, Void p) {
            // The arguments of an annotation are assignment trees, but nothing is evaluated.
            return null;
        }

        @Override
        public @Nullable Boolean visitLambdaExpression(LambdaExpressionTree tree, Void p) {
            // The body is not evaluated.
            return null;
        }

        @Override
        public @Nullable Boolean visitClass(ClassTree tree, Void p) {
            // The bodies of the members are not evaluated.
            return null;
        }
    }
}
