package org.checkerframework.dataflow.expression;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.plumelib.util.CollectionsPlume;

import java.util.AbstractList;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;

/**
 * The actual receiver and arguments of a method or constructor invocation, to viewpoint-adapt
 * expressions in the declaration of the invoked method to the invocation.
 *
 * <p>An expression such as {@code #1} stands for the value that is passed. The expression of the
 * argument can have another value at another time during the evaluation of the invocation. So
 * {@link #adapt} takes the time at which the adapted expression is used:
 *
 * <ul>
 *   <li>0: right after the receiver has been evaluated,
 *   <li><i>i</i>, for 1 &le; <i>i</i> &le; <i>n</i>, where <i>n</i> is the number of arguments:
 *       right after the <i>i</i>-th argument has been evaluated. The time <i>n</i> is right before
 *       the method is executed.
 *   <li><i>n</i> + 1: after the method has been executed.
 * </ul>
 *
 * If the expression of an actual can have another value at that time than the one that is passed,
 * then no expression denotes the actual, and it is replaced by an {@link Unknown} for which {@link
 * Unknown#isChangedOperand} returns true.
 */
public final class InvocationActuals {

    /** The method or constructor invocation. */
    private final ExpressionTree invocation;

    /** The type of the innermost class that encloses the invocation, or null. */
    private final @Nullable TypeMirror enclosingType;

    /** The arguments, without the enclosing expression of a constructor invocation. */
    private final List<? extends ExpressionTree> argumentTrees;

    /** The number of arguments. (The size of a list of javac takes linear time.) */
    private final int argumentCount;

    /** The changes that evaluating the arguments causes; null to ignore all changes. */
    private final @Nullable OperandChanges argumentChanges;

    /** True if the invoked method can change the value of a method call. */
    private final boolean invokedHasSideEffects;

    /**
     * The expression of the receiver or of the enclosing instance; null if there is none, or if
     * {@link #arguments} is null.
     */
    private @Nullable JavaExpression receiver;

    /** The expressions of the arguments; null if they have not been computed. */
    private @MonotonicNonNull List<JavaExpression> arguments;

    /**
     * Creates an InvocationActuals.
     *
     * @param invocation a {@link MethodInvocationTree} or a {@link NewClassTree}
     * @param enclosingType the type of the innermost class that encloses {@code invocation}, or
     *     null
     * @param isSideEffectFree determines whether a method is side-effect-free; null to ignore that
     *     an expression can have another value at another time
     * @param env the processing environment
     */
    public InvocationActuals(
            ExpressionTree invocation,
            @Nullable TypeMirror enclosingType,
            @Nullable Predicate<ExecutableElement> isSideEffectFree,
            @Nullable ProcessingEnvironment env) {
        this.invocation = invocation;
        this.enclosingType = enclosingType;
        if (invocation instanceof MethodInvocationTree) {
            this.argumentTrees = ((MethodInvocationTree) invocation).getArguments();
            // The side effects of constructors are ignored.
            this.invokedHasSideEffects =
                    isSideEffectFree != null
                            && !isSideEffectFree.test(
                                    TreeUtils.elementFromUse((MethodInvocationTree) invocation));
        } else {
            NewClassTree newClass = (NewClassTree) invocation;
            List<? extends ExpressionTree> all = newClass.getArguments();
            // Before Java 11, the first argument is the enclosing expression.
            this.argumentTrees =
                    TreeUtils.hasSyntheticArgument(newClass) ? all.subList(1, all.size()) : all;
            this.invokedHasSideEffects = false;
        }
        this.argumentCount = argumentTrees.size();
        this.argumentChanges =
                isSideEffectFree == null || env == null
                        ? null
                        : new OperandChanges(argumentTrees, isSideEffectFree, env);
    }

    /**
     * Returns the time right before the method is executed, which is the number of arguments.
     *
     * @return the time right before the method is executed
     */
    public int timeBeforeInvocation() {
        return argumentCount;
    }

    /**
     * Returns the time after the method has been executed.
     *
     * @return the time after the method has been executed
     */
    public int timeAfterInvocation() {
        return argumentCount + 1;
    }

    /**
     * Replaces each actual that contains a call of a method that is not pure by an {@link Unknown}.
     * Such a call can return another value when it is evaluated again, even if there is no side
     * effect in between, so no expression denotes the actual.
     *
     * <p>This is not needed for a contract: a store contains no fact for such an expression.
     *
     * @param provider determines which methods are pure
     */
    public void replaceImpureActuals(AnnotationProvider provider) {
        if (arguments == null) {
            computeActuals();
        }
        JavaExpression actualReceiver = receiver;
        if (actualReceiver != null && containsImpureCall(actualReceiver, provider)) {
            receiver = Unknown.forChangedOperand(actualReceiver.getType());
        }
        arguments =
                CollectionsPlume.mapList(
                        argument ->
                                containsImpureCall(argument, provider)
                                        ? Unknown.forChangedOperand(argument.getType())
                                        : argument,
                        arguments);
    }

    /**
     * Returns true if an expression contains a call of a method that is not pure.
     *
     * @param expression an expression
     * @param provider determines which methods are pure
     * @return true if {@code expression} contains a call of a method that is not pure; false if it
     *     contains an {@link Unknown}, because then nothing else denotes its value either
     */
    private static boolean containsImpureCall(
            JavaExpression expression, AnnotationProvider provider) {
        if (expression.containsUnknown()) {
            return false;
        }
        boolean[] found = {false};
        new JavaExpressionScanner<Void>() {
            @Override
            protected Void visitMethodCall(MethodCall call, Void p) {
                found[0] |= !call.isPure(provider);
                return super.visitMethodCall(call, p);
            }
        }.scan(expression, null);
        return found[0];
    }

    /**
     * Returns true if the result of {@link #adapt} can depend on the time.
     *
     * @return true if the result of {@link #adapt} can depend on the time
     */
    public boolean dependsOnTime() {
        if (argumentChanges == null) {
            return false;
        }
        if (argumentChanges.haveSideEffects(0, argumentChanges.size())) {
            return true;
        }
        if (!invokedHasSideEffects) {
            return false;
        }
        if (arguments == null) {
            computeActuals();
        }
        if (receiver != null && OperandChanges.containsChangeableCall(receiver)) {
            return true;
        }
        for (JavaExpression argument : arguments) {
            if (OperandChanges.containsChangeableCall(argument)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Viewpoint-adapts an expression in the declaration of the invoked method to the invocation.
     *
     * @param expression an expression in the declaration of the invoked method
     * @param time the time at which the result is used; see the class documentation
     * @return the viewpoint-adapted expression
     */
    public JavaExpression adapt(JavaExpression expression, int time) {
        if (arguments == null) {
            computeActuals();
        }
        JavaExpression receiverAtTime = receiver == null ? null : valueAt(receiver, 0, time);
        List<JavaExpression> actualArguments = arguments;
        // Compute only the values of the arguments that `expression` mentions.
        List<JavaExpression> argumentsAtTime =
                new AbstractList<JavaExpression>() {
                    @Override
                    public JavaExpression get(int index) {
                        return valueAt(actualArguments.get(index), index + 1, time);
                    }

                    @Override
                    public int size() {
                        return actualArguments.size();
                    }
                };
        if (invocation instanceof MethodInvocationTree) {
            TypeElement declaringClass =
                    ElementUtils.enclosingTypeElement(
                            TreeUtils.elementFromUse((MethodInvocationTree) invocation));
            return ViewpointAdaptJavaExpression.viewpointAdapt(
                    expression, receiverAtTime, argumentsAtTime, declaringClass);
        }
        return ViewpointAdaptJavaExpression.viewpointAdaptAtConstructorInvocation(
                expression,
                receiverAtTime,
                argumentsAtTime,
                constructedClass((NewClassTree) invocation));
    }

    /**
     * Returns the class whose constructor is invoked. For an anonymous class, that is the class of
     * the superclass constructor, whose declaration is adapted.
     *
     * @param newClass a constructor invocation
     * @return the class whose constructor is invoked
     */
    private static @Nullable TypeElement constructedClass(NewClassTree newClass) {
        return ElementUtils.enclosingTypeElement(TreeUtils.getSuperConstructor(newClass));
    }

    /** Computes {@link #receiver} and {@link #arguments}. */
    @EnsuresNonNull("arguments")
    private void computeActuals() {
        if (invocation instanceof MethodInvocationTree) {
            receiver = JavaExpression.getReceiver(invocation, enclosingType);
            arguments =
                    JavaExpression.argumentTreesToJavaExpressions(
                            invocation,
                            TreeUtils.elementFromUse((MethodInvocationTree) invocation),
                            argumentTrees,
                            enclosingType);
        } else {
            NewClassTree newClass = (NewClassTree) invocation;
            receiver =
                    JavaExpression.enclosingInstance(
                            newClass, constructedClass(newClass), enclosingType);
            arguments =
                    JavaExpression.argumentTreesToJavaExpressions(
                            newClass,
                            TreeUtils.elementFromUse(newClass),
                            newClass.getArguments(),
                            enclosingType);
            if (TreeUtils.hasSyntheticArgument(newClass)) {
                arguments = arguments.subList(1, arguments.size());
            }
        }
    }

    /**
     * Returns an expression for the value of an actual.
     *
     * @param actual the expression of the actual
     * @param position 0 for the receiver, and otherwise the 1-based index of the argument
     * @param time the time at which the result is used; see the class documentation
     * @return {@code actual}, or an {@link Unknown} if {@code actual} can have another value at
     *     {@code time} than the one that is passed
     */
    private JavaExpression valueAt(JavaExpression actual, int position, int time) {
        if (argumentChanges == null) {
            return actual;
        }
        // The arguments that are evaluated between the actual and the use, in either order.
        int start = Math.min(position, time);
        int end = position <= time ? Math.min(time, timeBeforeInvocation()) : position - 1;
        boolean isChanged =
                argumentChanges.canChange(actual, start, end)
                        || (time > timeBeforeInvocation()
                                && invokedHasSideEffects
                                && OperandChanges.containsChangeableCall(actual));
        return isChanged ? Unknown.forChangedOperand(actual.getType()) : actual;
    }
}
