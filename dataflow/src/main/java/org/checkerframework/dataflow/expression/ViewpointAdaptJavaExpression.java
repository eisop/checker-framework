package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.ElementUtils;

import java.util.List;
import java.util.Objects;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;

/**
 * This class has methods to viewpoint-adapt {@link JavaExpression} by replacing {@link
 * ThisReference} and {@link FormalParameter} expressions with the given {@link JavaExpression}s.
 *
 * <p>If the expression that replaces {@link ThisReference}s is a {@link SuperReference}, as for a
 * call {@code super.m()}, a field access and a call of a final or private method keep {@code
 * super}: {@code super} names a field also where a field of the subclass hides it, and selects
 * methods as in the declaration. A call of another method dispatches dynamically, so its receiver
 * is the {@code this} of the class in which {@code super} is used; if that class or one of its
 * interfaces declares a method of the same name, which {@code this} could select instead, the call
 * is replaced by an {@link Unknown}, which equals no other expression; in a dependent type
 * annotation, an expression that contains it is an error. For the enclosing instances described
 * next, a {@link SuperReference} is treated as that {@code this}.
 *
 * <p>A {@link SuperReference} in the adapted expression, the {@code super} of the class whose
 * member's declaration the expression belongs to, is replaced as the {@code this} of that class is.
 * A call through it of a method that can be overridden calls the method of the superclass, so it is
 * kept if the replacement is the {@code this} or {@code super} of that class, and replaced by an
 * {@link Unknown} otherwise.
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
            TypeElement exprClass = thisExpr.getThisClass();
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
    protected JavaExpression visitSuperReference(SuperReference superExpr, Void unused) {
        if (thisReference == null) {
            return super.visitSuperReference(superExpr, unused);
        }
        // In the declaration, `super` denotes the same object as `this`.  A field access through
        // it keeps the field of the superclass, which the field element of the access determines.
        return visitThisReference(superExpr.toThisReference(), unused);
    }

    @Override
    protected JavaExpression visitMethodCall(MethodCall methodCallExpr, Void unused) {
        ExecutableElement method = methodCallExpr.getElement();
        if (thisReference != null
                && methodCallExpr.getReceiver() instanceof SuperReference
                && !MethodCall.cannotBeOverridden(method)) {
            // `super.m()` calls the method of the superclass, which a call on the replacement
            // does not express unless the replacement is the `this` or `super` of the same class.
            SuperReference superExpr = (SuperReference) methodCallExpr.getReceiver();
            if (thisOfReceiver == null
                    || !Objects.equals(superExpr.getThisClass(), thisOfReceiver.getThisClass())) {
                return new Unknown(methodCallExpr.getType());
            }
            return new MethodCall(
                    methodCallExpr.getType(),
                    method,
                    superExpr,
                    convert(methodCallExpr.getArguments()));
        }
        JavaExpression receiver = convert(methodCallExpr.getReceiver());
        if (methodCallExpr.getReceiver() instanceof ThisReference
                && receiver instanceof SuperReference
                && !MethodCall.cannotBeOverridden(method)) {
            // The call dispatches dynamically on the object that the replacement `super` denotes,
            // which `super.m()` does not express.  `this.m()` does, unless the class or a
            // superclass below the declaring class of `m` declares a method of the same name:
            // then `this.m()`, as a string in a dependent type annotation, could select that
            // method instead.
            SuperReference superReceiver = (SuperReference) receiver;
            if (inheritsMethodNamedLike(superReceiver.getThisClass(), method)) {
                return new Unknown(methodCallExpr.getType());
            }
            receiver = superReceiver.toThisReference();
        }
        return new MethodCall(
                methodCallExpr.getType(), method, receiver, convert(methodCallExpr.getArguments()));
    }

    /**
     * Returns true if {@code clazz}, a superclass of it below the class that declares {@code
     * method}, or an interface of one of them declares a method, other than {@code method}, with
     * the name of {@code method}. A call {@code this.m(...)}, as a string in {@code clazz}, could
     * select such a method instead of {@code method}.
     *
     * @param clazz a class
     * @param method a method that {@code clazz} inherits
     * @return true if {@code clazz} or a class between it and the declaring class of {@code method}
     *     declares another method named like {@code method}
     */
    private static boolean inheritsMethodNamedLike(TypeElement clazz, ExecutableElement method) {
        Element declaringClass = method.getEnclosingElement();
        for (TypeElement c = clazz;
                c != null && !c.equals(declaringClass);
                c = ElementUtils.getSuperClass(c)) {
            if (MethodCall.declaresMethodNamedLike(c, method)) {
                return true;
            }
        }
        return false;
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
