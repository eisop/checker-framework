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
 * <p>If the expression that replaces {@link ThisReference}s is itself a {@link ThisReference}, a
 * {@link ThisReference} of a class that is not a superclass of its class, such as {@code
 * Outer.this}, denotes an enclosing instance. It is replaced by the {@code this} of the
 * corresponding class that encloses the class of the replacement, or kept if that is the same
 * class.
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
        return new ViewpointAdaptJavaExpression(thisReference, args).convert(javaExpr);
    }

    // Fields

    /** List of arguments used to replace occurrences {@link FormalParameter}s. */
    private final @Nullable List<JavaExpression> args;

    /** The expression to replace occurrences of {@link ThisReference}. */
    private final @Nullable JavaExpression thisReference;

    // Instance methods

    /**
     * Creates a {@link JavaExpressionConverter} that viewpoint-adapts using the given {@code
     * thisReference} and {@code args}.
     *
     * @param thisReference the expression that replaces occurrences of {@link ThisReference};
     *     {@code null} means don't replace
     * @param args list of arguments that replaces occurrences {@link FormalParameter}s; {@code
     *     null} means don't replace
     */
    private ViewpointAdaptJavaExpression(
            @Nullable JavaExpression thisReference, @Nullable List<JavaExpression> args) {
        this.args = args;
        this.thisReference = thisReference;
    }

    @Override
    protected JavaExpression visitThisReference(ThisReference thisExpr, Void unused) {
        if (thisReference == null) {
            return super.visitThisReference(thisExpr, unused);
        }
        if (thisReference instanceof ThisReference) {
            TypeElement exprClass = TypesUtils.getTypeElement(thisExpr.getType());
            TypeElement receiverClass = TypesUtils.getTypeElement(thisReference.getType());
            if (exprClass != null
                    && receiverClass != null
                    && !JavaExpression.isSubclassOrSame(receiverClass, exprClass)) {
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
