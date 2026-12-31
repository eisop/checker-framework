package org.checkerframework.dataflow.expression;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.trees.TreeBuilder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;

/**
 * Determines whether the evaluation of an operand can change the value of an expression that was
 * evaluated before it.
 *
 * <p>Java evaluates the operands of an invocation, an operation, or an assignment from left to
 * right. After {@code map.put(k, k = "b")}, the map contains the first value of {@code k}, but the
 * expression {@code k} has the second one. So a fact about the first argument is not a fact about
 * the expression {@code k}.
 *
 * <p>An operand can change the value of an expression in two ways:
 *
 * <ul>
 *   <li>It assigns a variable, a field, or an array element that the expression depends on.
 *   <li>It calls a method that is not side-effect-free, explicitly or implicitly, and the
 *       expression depends on a field that is not final, an array element, or a method call.
 * </ul>
 *
 * <p>Like the rest of the dataflow analysis, this class ignores the side effects of constructors,
 * of class initialization, and of implicit calls of {@code toString} and of the accessors in a
 * record pattern.
 */
public final class OperandChanges {

    /** The operands, in the order in which they are evaluated. */
    private final List<? extends ExpressionTree> operands;

    /** Determines which methods are side-effect-free. */
    private final AnnotationProvider provider;

    /** The processing environment. */
    private final ProcessingEnvironment env;

    /** The side effects of each operand; an element is null if it has not been computed. */
    private final @Nullable SideEffects[] sideEffects;

    /**
     * Creates an OperandChanges.
     *
     * @param operands operands, in the order in which they are evaluated
     * @param provider determines which methods are side-effect-free
     * @param env the processing environment
     */
    public OperandChanges(
            List<? extends ExpressionTree> operands,
            AnnotationProvider provider,
            ProcessingEnvironment env) {
        this.operands = operands;
        this.provider = provider;
        this.env = env;
        this.sideEffects = new SideEffects[operands.size()];
    }

    /**
     * Returns the number of operands.
     *
     * @return the number of operands
     */
    public int size() {
        return operands.size();
    }

    /**
     * Returns true if the evaluation of the operands with the indices from {@code start} to {@code
     * end} has a side effect.
     *
     * @param start the index of the first operand
     * @param end the index after that of the last operand
     * @return true if the evaluation of these operands has a side effect
     */
    public boolean haveSideEffects(int start, int end) {
        for (int i = start; i < end; i++) {
            if (!getSideEffects(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the evaluation of the operands with the indices from {@code start} to {@code
     * end} can change the value of the given expression.
     *
     * @param expression an expression that is evaluated before these operands
     * @param start the index of the first operand
     * @param end the index after that of the last operand
     * @return true if the evaluation of these operands can change the value of {@code expression}
     */
    public boolean canChange(JavaExpression expression, int start, int end) {
        for (int i = start; i < end; i++) {
            SideEffects effects = getSideEffects(i);
            if (!effects.isEmpty()) {
                ChangeFinder finder = new ChangeFinder(effects);
                finder.scan(expression, null);
                if (finder.found) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns true if a method that is not side-effect-free can change the value of a method call
     * in the given expression.
     *
     * @param expression an expression
     * @return true if {@code expression} contains a method call whose value can change
     */
    public static boolean containsChangeableCall(JavaExpression expression) {
        ChangeFinder finder = new ChangeFinder(null);
        finder.scan(expression, null);
        return finder.found;
    }

    /**
     * Returns the side effects of an operand.
     *
     * @param index the index of the operand
     * @return the side effects of the operand
     */
    private SideEffects getSideEffects(int index) {
        SideEffects result = sideEffects[index];
        if (result == null) {
            result = new SideEffects();
            result.scan(operands.get(index), null);
            sideEffects[index] = result;
        }
        return result;
    }

    /**
     * Returns true if no side effect can change the result of the given method for the same
     * receiver.
     *
     * @param method a method
     * @return true if no side effect can change the result of {@code method}
     */
    private static boolean hasConstantResult(ExecutableElement method) {
        if (ElementUtils.isRecordAccessor(method)) {
            // A compiler-generated accessor returns the value of a final field.
            return ElementUtils.isAutoGeneratedRecordMember(method);
        }
        if (!method.getParameters().isEmpty()) {
            return false;
        }
        // These methods are final.
        String name = method.getSimpleName().toString();
        switch (name) {
            case "getClass":
                return true;
            case "name":
            case "ordinal":
            case "getDeclaringClass":
                return ((TypeElement) method.getEnclosingElement())
                        .getQualifiedName()
                        .contentEquals("java.lang.Enum");
            default:
                return false;
        }
    }

    /** Collects the side effects of evaluating a tree. */
    private final class SideEffects extends TreeScanner<Void, Void> {

        /** The local variables that are assigned. */
        private final Set<LocalVariable> assignedLocals = new HashSet<>();

        /** The fields that are assigned. */
        private final Set<Element> assignedFields = new HashSet<>();

        /** True if an array element is assigned. */
        private boolean assignsArrayElement = false;

        /** True if a method with side effects is called, explicitly or implicitly. */
        private boolean callsMethodWithSideEffects = false;

        /**
         * Returns true if there is no side effect.
         *
         * @return true if there is no side effect
         */
        boolean isEmpty() {
            return assignedLocals.isEmpty()
                    && assignedFields.isEmpty()
                    && !assignsArrayElement
                    && !callsMethodWithSideEffects;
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
            callsMethodWithSideEffects |= !provider.isSideEffectFree(method);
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
                addCall(TreeUtils.getMethod("java.util.Iterator", "next", 0, env));
            }
            return super.visitEnhancedForLoop(tree, p);
        }

        /** A try-with-resources statement calls {@code close} for each resource. */
        @Override
        public Void visitTry(TryTree tree, Void p) {
            if (!tree.getResources().isEmpty()) {
                TreeBuilder treeBuilder = new TreeBuilder(env);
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
            // The body is not evaluated as part of the operand.
            return null;
        }

        @Override
        public Void visitClass(ClassTree tree, Void p) {
            // The bodies of methods are not evaluated as part of the operand.  The initializers
            // of an anonymous class are, but the side effects of constructors are ignored.
            return null;
        }
    }

    /** Determines whether an expression depends on something that side effects change. */
    private static final class ChangeFinder extends JavaExpressionScanner<Void> {

        /** The side effects, or null to consider only the values of method calls. */
        private final @Nullable SideEffects effects;

        /** True if a scanned expression depends on something that can change. */
        boolean found = false;

        /**
         * Creates a ChangeFinder.
         *
         * @param effects the side effects, or null to consider only the values of method calls
         */
        ChangeFinder(@Nullable SideEffects effects) {
            this.effects = effects;
        }

        @Override
        protected Void visitLocalVariable(LocalVariable local, Void p) {
            found |= effects != null && effects.assignedLocals.contains(local);
            return super.visitLocalVariable(local, p);
        }

        @Override
        protected Void visitFieldAccess(FieldAccess fieldAccess, Void p) {
            found |=
                    effects != null
                            && (effects.assignedFields.contains(fieldAccess.getField())
                                    || (effects.callsMethodWithSideEffects
                                            && !fieldAccess.isFinal()));
            return super.visitFieldAccess(fieldAccess, p);
        }

        @Override
        protected Void visitArrayAccess(ArrayAccess arrayAccess, Void p) {
            found |=
                    effects != null
                            && (effects.assignsArrayElement || effects.callsMethodWithSideEffects);
            return super.visitArrayAccess(arrayAccess, p);
        }

        @Override
        protected Void visitUnknown(Unknown unknown, Void p) {
            // No fact is stored for an expression that contains this, but see
            // OperandValueNode#ofPart: the values of its parts can change, too.
            found |= effects != null && !unknown.hasOriginalExpression();
            return super.visitUnknown(unknown, p);
        }

        @Override
        protected Void visitMethodCall(MethodCall call, Void p) {
            boolean changesHeap =
                    effects == null
                            || !effects.assignedFields.isEmpty()
                            || effects.assignsArrayElement
                            || effects.callsMethodWithSideEffects;
            found |= changesHeap && !hasConstantResult(call.getElement());
            return super.visitMethodCall(call, p);
        }
    }
}
