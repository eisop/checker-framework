package org.checkerframework.framework.flow;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.ObjectCreationNode;
import org.checkerframework.dataflow.expression.ArrayAccess;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionScanner;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.expression.MethodCall;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.trees.TreeBuilder;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;

/**
 * Determines the actual receiver and arguments of an invocation whose expressions can have another
 * value after the invocation than the one that was passed. A postcondition is about the passed
 * values, so no postcondition that mentions such an actual holds for its expression.
 *
 * <p>The value of an actual can change in two ways:
 *
 * <ul>
 *   <li>The evaluation of a later argument changes it, as in {@code map.put(i, i++)}.
 *   <li>The invoked method changes it, as in {@code map.put(map.size(), v)}. If the method is not
 *       side-effect-free, this is assumed for every actual that contains a method call.
 * </ul>
 *
 * <p>The call of a record component's accessor is not a method call in this sense if the accessor
 * is known to be compiler-generated, which is the case only if the record is compiled from source.
 *
 * <p>Like the rest of the dataflow analysis, this class ignores the side effects of constructors,
 * of class initialization, and of implicit calls of {@code toString} and of the accessors in a
 * record pattern. It also assumes that the invoked method does not assign a field or an array
 * element that is an actual, as in {@code map.put(this.f, v)}.
 */
final class ChangedActuals {

    /** Do not instantiate. */
    private ChangedActuals() {
        throw new Error("Do not instantiate");
    }

    /**
     * Returns the indices of the actuals whose expressions can have another value after the
     * invocation.
     *
     * @param invocation a method call node or an object creation node
     * @param actuals the expressions of the receiver, or null for an object creation, and of the
     *     arguments
     * @param atypeFactory the type factory
     * @return the indices in {@code actuals} of the expressions whose value can change
     */
    static Set<Integer> find(
            Node invocation,
            List<@Nullable JavaExpression> actuals,
            AnnotatedTypeFactory atypeFactory) {
        List<? extends ExpressionTree> argumentTrees;
        boolean invokedHasSideEffects;
        if (invocation instanceof MethodInvocationNode) {
            MethodInvocationNode call = (MethodInvocationNode) invocation;
            MethodInvocationTree tree = call.getTree();
            argumentTrees = tree == null ? Collections.emptyList() : tree.getArguments();
            invokedHasSideEffects = !atypeFactory.isSideEffectFree(call.getTarget().getMethod());
        } else {
            NewClassTree tree = ((ObjectCreationNode) invocation).getTree();
            argumentTrees = tree.getArguments();
            if (TreeUtils.hasSyntheticArgument(tree)) {
                argumentTrees = argumentTrees.subList(1, argumentTrees.size());
            }
            invokedHasSideEffects = false;
        }

        Set<Integer> result = Collections.emptySet();
        SideEffects laterArguments = new SideEffects(atypeFactory);
        // Go backward, so that each argument tree is scanned once.  The argument with index i is
        // argumentTrees.get(i - 1), and the later ones start at argumentTrees.get(i).  A
        // variable-arity argument has one index, but any number of trees.
        int firstScanned = argumentTrees.size();
        for (int i = actuals.size() - 1; i >= 0; i--) {
            while (firstScanned > i) {
                firstScanned--;
                laterArguments.scan(argumentTrees.get(firstScanned), null);
            }
            JavaExpression actual = actuals.get(i);
            if (actual != null && laterArguments.canChange(actual, invokedHasSideEffects)) {
                if (result.isEmpty()) {
                    result = new HashSet<>();
                }
                result.add(i);
            }
        }
        return result;
    }

    /** Collects the side effects of evaluating the trees that it scans. */
    private static final class SideEffects extends TreeScanner<Void, Void> {

        /** The type factory. */
        private final AnnotatedTypeFactory atypeFactory;

        /** The local variables that are assigned. */
        private final Set<LocalVariable> assignedLocals = new HashSet<>();

        /** The fields that are assigned. */
        private final Set<Element> assignedFields = new HashSet<>();

        /** True if an array element is assigned. */
        private boolean assignsArrayElement = false;

        /** True if a method with side effects is called, explicitly or implicitly. */
        private boolean callsMethodWithSideEffects = false;

        /**
         * Creates a SideEffects.
         *
         * @param atypeFactory the type factory
         */
        SideEffects(AnnotatedTypeFactory atypeFactory) {
            this.atypeFactory = atypeFactory;
        }

        /**
         * Returns true if the scanned trees, or a call after them, can change the value of the
         * given expression.
         *
         * @param expression an expression
         * @param callHasSideEffects true if a method with side effects is called after the scanned
         *     trees; it is assumed to change only the values of method calls
         * @return true if the value of {@code expression} can change
         */
        boolean canChange(JavaExpression expression, boolean callHasSideEffects) {
            boolean changesHeap =
                    !assignedFields.isEmpty() || assignsArrayElement || callsMethodWithSideEffects;
            if (!changesHeap && !callHasSideEffects && assignedLocals.isEmpty()) {
                return false;
            }
            ChangeFinder finder = new ChangeFinder(this, changesHeap || callHasSideEffects);
            finder.scan(expression, null);
            return finder.found;
        }

        /**
         * Records that a variable is assigned.
         *
         * @param variable the left-hand side of an assignment
         */
        private void addAssignment(ExpressionTree variable) {
            ExpressionTree tree = TreeUtils.withoutParens(variable);
            if (tree instanceof ArrayAccessTree) {
                assignsArrayElement = true;
                return;
            }
            Element element = TreeUtils.elementFromTree(tree);
            if (element == null) {
                return;
            }
            if (element.getKind().isField()) {
                assignedFields.add(element);
            } else {
                assignedLocals.add(new LocalVariable((VariableElement) element));
            }
        }

        /**
         * Records that a method is called.
         *
         * @param method the method
         */
        private void addCall(ExecutableElement method) {
            callsMethodWithSideEffects |= !atypeFactory.isSideEffectFree(method);
        }

        @Override
        public Void visitAssignment(AssignmentTree tree, Void p) {
            addAssignment(tree.getVariable());
            return super.visitAssignment(tree, p);
        }

        @Override
        public Void visitCompoundAssignment(CompoundAssignmentTree tree, Void p) {
            addAssignment(tree.getVariable());
            return super.visitCompoundAssignment(tree, p);
        }

        @Override
        public Void visitUnary(UnaryTree tree, Void p) {
            switch (tree.getKind()) {
                case PREFIX_INCREMENT:
                case PREFIX_DECREMENT:
                case POSTFIX_INCREMENT:
                case POSTFIX_DECREMENT:
                    addAssignment(tree.getExpression());
                    break;
                default:
                    break;
            }
            return super.visitUnary(tree, p);
        }

        @Override
        public Void visitMethodInvocation(MethodInvocationTree tree, Void p) {
            addCall(TreeUtils.elementFromUse(tree));
            return super.visitMethodInvocation(tree, p);
        }

        /** A loop over an Iterable calls {@code iterator}, {@code hasNext}, and {@code next}. */
        @Override
        public Void visitEnhancedForLoop(EnhancedForLoopTree tree, Void p) {
            if (TreeUtils.typeOf(tree.getExpression()).getKind() != TypeKind.ARRAY) {
                // `next` changes the iterator, so it has side effects unless an option such as
                // -AassumeSideEffectFree says otherwise, which then holds for all three methods.
                addCall(
                        TreeUtils.getMethod(
                                "java.util.Iterator", "next", 0, atypeFactory.getProcessingEnv()));
            }
            return super.visitEnhancedForLoop(tree, p);
        }

        /** A try-with-resources statement calls {@code close} for each resource. */
        @Override
        public Void visitTry(TryTree tree, Void p) {
            if (!tree.getResources().isEmpty()) {
                TreeBuilder treeBuilder = new TreeBuilder(atypeFactory.getProcessingEnv());
                for (Tree resource : tree.getResources()) {
                    ExpressionTree resourceUse =
                            resource instanceof VariableTree
                                    ? treeBuilder.buildVariableUse((VariableTree) resource)
                                    : (ExpressionTree) resource;
                    addCall(
                            (ExecutableElement)
                                    TreeUtils.elementFromUse(
                                            treeBuilder.buildCloseMethodAccess(resourceUse)));
                }
            }
            return super.visitTry(tree, p);
        }

        @Override
        public Void visitAnnotation(AnnotationTree tree, Void p) {
            // The arguments of an annotation are assignment trees, but nothing is evaluated.
            return null;
        }

        @Override
        public Void visitLambdaExpression(LambdaExpressionTree tree, Void p) {
            // The body is not evaluated before the call.  The invoked method can evaluate it, but
            // that method is assumed not to change a field.
            return null;
        }

        @Override
        public Void visitClass(ClassTree tree, Void p) {
            // The bodies of methods are not evaluated before the call.  The initializers of an
            // anonymous class are, but the side effects of constructors are ignored.
            return null;
        }
    }

    /** Determines whether an expression depends on something that side effects change. */
    private static final class ChangeFinder extends JavaExpressionScanner<Void> {

        /** The side effects. */
        private final SideEffects effects;

        /** True if the value of a method call can change. */
        private final boolean changesMethodCalls;

        /** True if a scanned expression depends on something that can change. */
        boolean found = false;

        /**
         * Creates a ChangeFinder.
         *
         * @param effects the side effects
         * @param changesMethodCalls true if the value of a method call can change
         */
        ChangeFinder(SideEffects effects, boolean changesMethodCalls) {
            this.effects = effects;
            this.changesMethodCalls = changesMethodCalls;
        }

        @Override
        protected Void visitLocalVariable(LocalVariable local, Void p) {
            found |= effects.assignedLocals.contains(local);
            return super.visitLocalVariable(local, p);
        }

        @Override
        protected Void visitFieldAccess(FieldAccess fieldAccess, Void p) {
            found |=
                    effects.assignedFields.contains(fieldAccess.getField())
                            || (effects.callsMethodWithSideEffects && !fieldAccess.isFinal());
            return super.visitFieldAccess(fieldAccess, p);
        }

        @Override
        protected Void visitArrayAccess(ArrayAccess arrayAccess, Void p) {
            found |= effects.assignsArrayElement || effects.callsMethodWithSideEffects;
            return super.visitArrayAccess(arrayAccess, p);
        }

        @Override
        protected Void visitMethodCall(MethodCall call, Void p) {
            ExecutableElement method = call.getElement();
            // A compiler-generated accessor returns the value of a final field.
            boolean isGeneratedAccessor =
                    ElementUtils.isRecordAccessor(method)
                            && ElementUtils.isAutoGeneratedRecordMember(method);
            found |= changesMethodCalls && !isGeneratedAccessor;
            return super.visitMethodCall(call, p);
        }
    }
}
