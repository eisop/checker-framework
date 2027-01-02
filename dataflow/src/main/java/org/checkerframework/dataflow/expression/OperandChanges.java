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
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.trees.TreeBuilder;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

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
 *
 * <p>An operand is identified by its 0-based index in the list that is passed to the constructor. A
 * range of operands is given by its first index and the index after its last one.
 */
public final class OperandChanges {

    /** The number of operands. */
    private final int size;

    /** The operands, in the order in which they are evaluated; null after they were scanned. */
    private @Nullable List<? extends ExpressionTree> operands;

    /** Determines which methods are side-effect-free; null after the operands were scanned. */
    private @Nullable Predicate<ExecutableElement> isSideEffectFree;

    /** The processing environment. */
    private final ProcessingEnvironment env;

    /**
     * The side effects of the operands; null if there are none, or if they were not scanned yet.
     */
    private @Nullable SideEffects sideEffects;

    /**
     * Creates an OperandChanges.
     *
     * @param operands operands, in the order in which they are evaluated
     * @param isSideEffectFree determines whether a method is side-effect-free, that is, whether it
     *     has no visible side effects
     * @param env the processing environment
     */
    public OperandChanges(
            List<? extends ExpressionTree> operands,
            Predicate<ExecutableElement> isSideEffectFree,
            ProcessingEnvironment env) {
        this.size = operands.size();
        this.operands = operands;
        this.isSideEffectFree = isSideEffectFree;
        this.env = env;
    }

    /**
     * Returns the number of operands.
     *
     * @return the number of operands
     */
    public int size() {
        return size;
    }

    /**
     * Returns true if the evaluation of some operands has a side effect.
     *
     * @param start the 0-based index of the first operand to consider
     * @param end the 0-based index after the last operand to consider
     * @return true if the evaluation of these operands has a side effect
     */
    public boolean haveSideEffects(int start, int end) {
        if (start >= end) {
            return false;
        }
        SideEffects effects = getSideEffects();
        return effects != null && containsIndex(effects.all, start, end);
    }

    /**
     * Returns true if the evaluation of some operands can change the value of the given expression.
     *
     * @param expression an expression that is evaluated before these operands
     * @param start the 0-based index of the first operand to consider
     * @param end the 0-based index after the last operand to consider
     * @return true if the evaluation of these operands can change the value of {@code expression}
     */
    public boolean canChange(JavaExpression expression, int start, int end) {
        if (!haveSideEffects(start, end)) {
            return false;
        }
        ChangeFinder finder = new ChangeFinder(getSideEffects(), start, end);
        finder.scan(expression, null);
        return finder.found;
    }

    /**
     * Returns true if the given expression contains a method call whose value can change when a
     * method that is not side-effect-free is executed. That is every method call, except for a few
     * methods such as {@code getClass()}, whose result never changes for the same receiver.
     *
     * @param expression an expression
     * @return true if {@code expression} contains a method call whose value can change
     */
    public static boolean containsChangeableCall(JavaExpression expression) {
        ChangeFinder finder = new ChangeFinder(null, 0, 0);
        finder.scan(expression, null);
        return finder.found;
    }

    /**
     * Returns true if the given expression contains the value of an operand that another operand or
     * the invoked method can change.
     *
     * @param expression an expression
     * @return true if {@code expression} contains an {@link Unknown} for a changed operand
     */
    public static boolean containsChangedOperand(JavaExpression expression) {
        if (!expression.containsUnknown()) {
            return false;
        }
        boolean[] found = {false};
        new JavaExpressionScanner<Void>() {
            @Override
            protected Void visitUnknown(Unknown unknown, Void p) {
                found[0] |= unknown.isChangedOperand();
                return null;
            }
        }.scan(expression, null);
        return found[0];
    }

    /**
     * Returns the side effects of the operands.
     *
     * @return the side effects of the operands, or null if there are none
     */
    private @Nullable SideEffects getSideEffects() {
        if (operands != null && isSideEffectFree != null) {
            SideEffectScanner scanner = new SideEffectScanner(isSideEffectFree, env);
            // javac's lists are linked lists, so do not access the operands by index.
            for (ExpressionTree operand : operands) {
                scanner.scan(operand, null);
                scanner.index++;
            }
            sideEffects = scanner.effects;
            // Do not keep the trees and the type factory in memory.
            operands = null;
            isSideEffectFree = null;
        }
        return sideEffects;
    }

    /**
     * Returns true if a set of indices contains one in an interval.
     *
     * @param indices a set of indices, or null for the empty set
     * @param start the start of the interval, inclusive
     * @param end the end of the interval, exclusive
     * @return true if {@code indices} contains an index in the interval
     */
    private static boolean containsIndex(@Nullable BitSet indices, int start, int end) {
        if (indices == null) {
            return false;
        }
        int index = indices.nextSetBit(start);
        return index != -1 && index < end;
    }

    /**
     * Returns true if no side effect can change the result of the given method for the same
     * receiver. Being {@code @Pure} is not enough: a getter of a field that is not final can return
     * another value after a side effect.
     *
     * @param method a method
     * @return true if no side effect can change the result of {@code method}
     */
    private static boolean hasStableResultForReceiver(ExecutableElement method) {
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

    /** The side effects of operands: for each kind, the indices of the operands that have it. */
    private static final class SideEffects {

        /** The indices of the operands that have any side effect. */
        final BitSet all = new BitSet();

        /** The indices of the operands that assign a local variable, for each variable. */
        @Nullable Map<LocalVariable, BitSet> assignedLocals;

        /** The indices of the operands that assign a field, for each field. */
        @Nullable Map<Element, BitSet> assignedFields;

        /**
         * The indices of the operands that assign a field or an array element, or that call a
         * method with side effects, and thus can change the result of a method call.
         */
        final BitSet heapChanges = new BitSet();

        /** The indices of the operands that assign an array element. */
        final BitSet arrayAssignments = new BitSet();

        /** The indices of the operands that call a method with side effects. */
        final BitSet calls = new BitSet();
    }

    /** Collects the side effects of evaluating trees. */
    private static final class SideEffectScanner extends TreeScanner<Void, Void> {

        /** Determines which methods are side-effect-free. */
        private final Predicate<ExecutableElement> isSideEffectFree;

        /** The processing environment. */
        private final ProcessingEnvironment env;

        /** The index of the operand that is scanned. */
        int index = 0;

        /** The side effects, or null if there are none. */
        @Nullable SideEffects effects;

        /**
         * Creates a SideEffectScanner.
         *
         * @param isSideEffectFree determines which methods are side-effect-free
         * @param env the processing environment
         */
        SideEffectScanner(
                Predicate<ExecutableElement> isSideEffectFree, ProcessingEnvironment env) {
            this.isSideEffectFree = isSideEffectFree;
            this.env = env;
        }

        /**
         * Records that the current operand has a side effect.
         *
         * @return the side effects, to add the details
         */
        private SideEffects addSideEffect() {
            SideEffects result = effects;
            if (result == null) {
                result = new SideEffects();
                effects = result;
            }
            result.all.set(index);
            return result;
        }

        /**
         * Records that a variable is assigned.
         *
         * @param variable the left-hand side of an assignment
         */
        private void addAssignment(ExpressionTree variable) {
            ExpressionTree tree = TreeUtils.withoutParens(variable);
            if (tree instanceof ArrayAccessTree) {
                SideEffects effects = addSideEffect();
                effects.arrayAssignments.set(index);
                effects.heapChanges.set(index);
                return;
            }
            Element element = TreeUtils.elementFromTree(tree);
            if (element == null) {
                return;
            }
            SideEffects effects = addSideEffect();
            if (element.getKind().isField()) {
                effects.heapChanges.set(index);
                if (effects.assignedFields == null) {
                    effects.assignedFields = new HashMap<>();
                }
                effects.assignedFields.computeIfAbsent(element, e -> new BitSet()).set(index);
            } else {
                if (effects.assignedLocals == null) {
                    effects.assignedLocals = new HashMap<>();
                }
                effects.assignedLocals
                        .computeIfAbsent(
                                new LocalVariable((VariableElement) element), e -> new BitSet())
                        .set(index);
            }
        }

        /**
         * Records that a method is called.
         *
         * @param method the method
         */
        private void addCall(ExecutableElement method) {
            if (!isSideEffectFree.test(method)) {
                SideEffects effects = addSideEffect();
                effects.calls.set(index);
                effects.heapChanges.set(index);
            }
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

        /** The index of the first operand to consider. */
        private final int start;

        /** The index after the last operand to consider. */
        private final int end;

        /** True if a scanned expression depends on something that can change. */
        boolean found = false;

        /**
         * Creates a ChangeFinder.
         *
         * @param effects the side effects, or null to consider only the values of method calls
         * @param start the index of the first operand to consider
         * @param end the index after the last operand to consider
         */
        ChangeFinder(@Nullable SideEffects effects, int start, int end) {
            this.effects = effects;
            this.start = start;
            this.end = end;
        }

        @Override
        protected Void visitLocalVariable(LocalVariable local, Void p) {
            found |=
                    effects != null
                            && effects.assignedLocals != null
                            && containsIndex(effects.assignedLocals.get(local), start, end);
            return super.visitLocalVariable(local, p);
        }

        @Override
        protected Void visitFieldAccess(FieldAccess fieldAccess, Void p) {
            found |=
                    effects != null
                            && ((effects.assignedFields != null
                                            && containsIndex(
                                                    effects.assignedFields.get(
                                                            fieldAccess.getField()),
                                                    start,
                                                    end))
                                    || (!fieldAccess.isFinal()
                                            && containsIndex(effects.calls, start, end)));
            return super.visitFieldAccess(fieldAccess, p);
        }

        @Override
        protected Void visitArrayAccess(ArrayAccess arrayAccess, Void p) {
            found |=
                    effects != null
                            && (containsIndex(effects.arrayAssignments, start, end)
                                    || containsIndex(effects.calls, start, end));
            return super.visitArrayAccess(arrayAccess, p);
        }

        @Override
        protected Void visitUnknown(Unknown unknown, Void p) {
            // No fact is stored for an expression that contains the value of a changed operand, but
            // see OperandValueNode#ofPart: the values of its parts can change, too.
            found |= effects != null && unknown.isChangedOperand();
            return super.visitUnknown(unknown, p);
        }

        @Override
        protected Void visitMethodCall(MethodCall call, Void p) {
            found |=
                    (effects == null || containsIndex(effects.heapChanges, start, end))
                            && !hasStableResultForReceiver(call.getElement());
            return super.visitMethodCall(call, p);
        }
    }
}
