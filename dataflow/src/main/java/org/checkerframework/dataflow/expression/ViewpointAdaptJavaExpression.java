package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.List;

import javax.lang.model.element.TypeElement;

/**
 * This class has methods to viewpoint-adapt {@link JavaExpression} by replacing {@link
 * ThisReference} and {@link FormalParameter} expressions with the given {@link JavaExpression}s.
 *
 * <p>If the expression that replaces {@link ThisReference}s is a {@link SuperReference}, as for a
 * call {@code super.m()}, the receiver of a method call in the adapted expression is instead
 * replaced by the {@code this} of the class in which {@code super} is used: that object is the
 * same, and the call dispatches dynamically. A field access keeps {@code super}, which names the
 * field also where a field of the subclass hides it. For the enclosing instances described next, a
 * {@link SuperReference} is treated as that {@code this}.
 *
 * <p>If the expression that replaces {@link ThisReference}s is itself a {@link ThisReference}, some
 * {@link ThisReference}s denote an enclosing instance, such as {@code Outer.this}: if the class
 * whose declaration the expression belongs to is known, the {@code this} of a class that encloses
 * it; otherwise, the {@code this} of a class that is not a superclass of the class of the
 * replacement. Such a {@link ThisReference} is replaced by the {@code this} of the corresponding
 * class that encloses the class of the replacement, or kept if that is the same class.
 */
public class ViewpointAdaptJavaExpression extends JavaExpressionConverter {

    // Public static methods

    /**
     * Replace {@link FormalParameter}s by {@code args} in {@code javaExpr}. ({@link ThisReference}s
     * are not converted.)
     *
     * @param javaExpr the expression to viewpoint-adapt
     * @param args the expressions that replace {@link FormalParameter}s; if null, {@link
     *     FormalParameter}s are not replaced
     * @return the viewpoint-adapted expression
     */
    public static JavaExpression viewpointAdapt(
            JavaExpression javaExpr, @Nullable List<JavaExpression> args) {
        return viewpointAdapt(javaExpr, null, args);
    }

    /**
     * Replace {@link ThisReference} with {@code thisReference} in {@code javaExpr}, except for the
     * {@code this} of an enclosing class as described in {@link ViewpointAdaptJavaExpression}.
     * ({@link FormalParameter}s are not replaced.)
     *
     * @param javaExpr the expression to viewpoint-adapt
     * @param thisReference the expression that replaces occurrences of {@link ThisReference}; if
     *     null, {@link ThisReference}s are not replaced
     * @return the viewpoint-adapted expression
     */
    public static JavaExpression viewpointAdapt(
            JavaExpression javaExpr, @Nullable JavaExpression thisReference) {
        return viewpointAdapt(javaExpr, thisReference, null);
    }

    /**
     * Replace {@link FormalParameter}s with {@code args} and {@link ThisReference} with {@code
     * thisReference} in {@code javaExpr}, except for the {@code this} of an enclosing class as
     * described in {@link ViewpointAdaptJavaExpression}.
     *
     * @param javaExpr the expression to viewpoint-adapt
     * @param thisReference the expression that replaces occurrences of {@link ThisReference}; if
     *     null, {@link ThisReference}s are not replaced
     * @param args the expressions that replaces {@link FormalParameter}s; if null, {@link
     *     FormalParameter}s are not replaced
     * @return the viewpoint-adapted expression
     */
    public static JavaExpression viewpointAdapt(
            JavaExpression javaExpr,
            @Nullable JavaExpression thisReference,
            @Nullable List<JavaExpression> args) {
        return viewpointAdapt(javaExpr, thisReference, args, null);
    }

    /**
     * Replace {@link FormalParameter}s with {@code args} and {@link ThisReference} with {@code
     * thisReference} in {@code javaExpr}, an expression in the declaration of a member of {@code
     * declaringClass}, except for the {@code this} of a class that encloses {@code declaringClass}
     * as described in {@link ViewpointAdaptJavaExpression}.
     *
     * @param javaExpr the expression to viewpoint-adapt
     * @param thisReference the expression that replaces occurrences of {@link ThisReference}; if
     *     null, {@link ThisReference}s are not replaced
     * @param args the expressions that replaces {@link FormalParameter}s; if null, {@link
     *     FormalParameter}s are not replaced
     * @param declaringClass the class whose member's declaration {@code javaExpr} belongs to, or
     *     null if it is not known
     * @return the viewpoint-adapted expression
     */
    public static JavaExpression viewpointAdapt(
            JavaExpression javaExpr,
            @Nullable JavaExpression thisReference,
            @Nullable List<JavaExpression> args,
            @Nullable TypeElement declaringClass) {
        return new ViewpointAdaptJavaExpression(thisReference, args, declaringClass)
                .convert(javaExpr);
    }

    // Fields

    /** List of arguments used to replace occurrences {@link FormalParameter}s. */
    private final @Nullable List<JavaExpression> args;

    /** The expression to replace occurrences of {@link ThisReference}. */
    private final @Nullable JavaExpression thisReference;

    /**
     * The {@code this} that {@link #thisReference} denotes: itself if it is a {@link
     * ThisReference}, the {@code this} of the class in which it is used if it is a {@link
     * SuperReference}, and null otherwise.
     */
    private final @Nullable ThisReference thisOfReceiver;

    /**
     * The class whose member's declaration the adapted expression belongs to, or null if it is not
     * known.
     */
    private final @Nullable TypeElement declaringClass;

    // Instance methods

    /**
     * Creates a {@link JavaExpressionConverter} that viewpoint-adapts using the given {@code
     * thisReference} and {@code args}.
     *
     * @param thisReference the expression that replaces occurrences of {@link ThisReference};
     *     {@code null} means don't replace
     * @param args list of arguments that replaces occurrences {@link FormalParameter}s; {@code
     *     null} means don't replace
     * @param declaringClass the class whose member's declaration the adapted expression belongs to,
     *     or null if it is not known
     */
    private ViewpointAdaptJavaExpression(
            @Nullable JavaExpression thisReference,
            @Nullable List<JavaExpression> args,
            @Nullable TypeElement declaringClass) {
        this.args = args;
        this.thisReference = thisReference;
        if (thisReference instanceof ThisReference) {
            this.thisOfReceiver = (ThisReference) thisReference;
        } else if (thisReference instanceof SuperReference) {
            this.thisOfReceiver = ((SuperReference) thisReference).toThisReference();
        } else {
            this.thisOfReceiver = null;
        }
        this.declaringClass = declaringClass;
    }

    @Override
    protected JavaExpression visitThisReference(ThisReference thisExpr, Void unused) {
        if (thisReference == null) {
            return super.visitThisReference(thisExpr, unused);
        }
        if (thisOfReceiver != null) {
            TypeElement exprClass = TypesUtils.getTypeElement(thisExpr.getType());
            TypeElement receiverClass = thisOfReceiver.getThisClass();
            if (exprClass != null
                    && receiverClass != null
                    && isOfEnclosingInstance(exprClass, receiverClass)) {
                // thisExpr is not the `this` of the class of the receiver, so it is the `this` of
                // a class that encloses the declaration, as `Outer.this`.  For a receiver that is a
                // `this` reference itself, that is the `this` of a class that encloses the class
                // of the receiver: the same class, or a subclass of it if the class of the
                // receiver is a subclass of the class of the declaration.  This assumes the
                // lexically enclosing instance, not one passed explicitly as in `o.super()`.
                TypeElement enclosingClass =
                        JavaExpression.innermostEnclosingSubclass(
                                ElementUtils.strictEnclosingTypeElement(receiverClass), exprClass);
                if (enclosingClass == null || enclosingClass.equals(exprClass)) {
                    return thisExpr;
                }
                return new ThisReference(enclosingClass.asType());
            }
        }
        return thisReference;
    }

    @Override
    protected JavaExpression visitMethodCall(MethodCall methodCallExpr, Void unused) {
        JavaExpression receiver = convert(methodCallExpr.getReceiver());
        if (methodCallExpr.getReceiver() instanceof ThisReference
                && receiver instanceof SuperReference) {
            // The receiver of the call is the replacement `super`, so the call dispatches on the
            // object that `super` denotes.
            receiver = ((SuperReference) receiver).toThisReference();
        }
        return new MethodCall(
                methodCallExpr.getType(),
                methodCallExpr.getElement(),
                receiver,
                convert(methodCallExpr.getArguments()));
    }

    /**
     * Returns true if the {@code this} of {@code exprClass} in the adapted expression denotes an
     * enclosing instance, not the receiver.
     *
     * @param exprClass the class of a {@link ThisReference} in the adapted expression
     * @param receiverClass the class of {@link #thisReference}
     * @return true if the {@code this} of {@code exprClass} denotes an enclosing instance
     */
    private boolean isOfEnclosingInstance(TypeElement exprClass, TypeElement receiverClass) {
        if (declaringClass != null) {
            for (TypeElement enclosing = ElementUtils.strictEnclosingTypeElement(declaringClass);
                    enclosing != null;
                    enclosing = ElementUtils.strictEnclosingTypeElement(enclosing)) {
                if (enclosing.equals(exprClass)) {
                    return true;
                }
            }
        }
        return !JavaExpression.isSubclassOrSame(receiverClass, exprClass);
    }

    @Override
    protected JavaExpression visitFormalParameter(FormalParameter parameterExpr, Void unused) {
        if (args != null) {
            int index = parameterExpr.getIndex() - 1;
            if (index < args.size()) {
                return args.get(index);
            }
        }
        return super.visitFormalParameter(parameterExpr, unused);
    }
}
