package org.checkerframework.dataflow.expression;

import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TypeKindUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * This class has methods to viewpoint-adapt {@link JavaExpression} by replacing {@link
 * ThisReference} and {@link FormalParameter} expressions with the given {@link JavaExpression}s.
 *
 * <p>A {@link ThisReference} in an expression denotes either the receiver or an enclosing instance
 * of it, such as {@code Outer.this}. If the class whose declaration the expression belongs to is
 * known, the {@code this} of a class that encloses it is an enclosing instance. So is the {@code
 * this} of a class that is not a superclass of the class of the receiver.
 *
 * <p>A {@link ThisReference} that denotes the receiver is replaced by the expression for the
 * receiver. The replacement of an enclosing instance depends on that expression:
 *
 * <ul>
 *   <li>{@link ThisReference}: the {@code this} of the corresponding class that encloses the class
 *       of the receiver. For a declaration in a local class, that is the same class; for one in a
 *       member class, it can be a subclass. This assumes the lexically enclosing instance.
 *   <li>{@link SuperReference}: the same, for the {@code this} of the class in which {@code super}
 *       is used.
 *   <li>Any other expression, such as a local variable {@code i}: an {@link Unknown}, because the
 *       enclosing instance of {@code i} cannot be named.
 * </ul>
 *
 * <p>An {@link Unknown} equals no other expression. In a dependent type annotation, an expression
 * that contains it is an error.
 *
 * <p>In a constructor invocation, such as {@code o.new Inner()} or {@code new Inner()}, the given
 * expression is not the new object, but its enclosing instance. The {@code this} of the constructed
 * class denotes the new object, which cannot be named at the invocation, so it is replaced by an
 * {@link Unknown}. Any other {@link ThisReference} is adapted as in the declaration of a member of
 * the class that encloses the constructed class.
 *
 * <p>If the receiver is a {@link SuperReference}, as for a call {@code super.m()}, a field access
 * and a call of a final or private method keep {@code super}: {@code super} names a field also
 * where a field of the subclass hides it, and selects methods as in the declaration. A call of
 * another method dispatches dynamically, so its receiver is the {@code this} of the class in which
 * {@code super} is used. If that class or one of its interfaces declares a method of the same name,
 * which {@code this} could select instead, the call is replaced by an {@link Unknown}.
 *
 * <p>A {@link SuperReference} in the adapted expression denotes the same object as the {@code this}
 * of the class in which {@code super} is used, so it is replaced in the same way, or kept if the
 * replacement is that {@code this}. A field access then still accesses the field of the superclass.
 * A call through {@code super} of a method that can be overridden selects the method of the
 * superclass, which a call on another expression does not, so it is replaced by an {@link Unknown}
 * unless {@code super} is kept.
 *
 * <p>The replacement of a {@link FormalParameter} is the argument before its conversion to the type
 * of the parameter. If the enclosing expression can have another value for the unconverted
 * argument, it is replaced by an {@link Unknown}. For example, for a parameter of type {@code long}
 * and an argument of type {@code int}, {@code #1 + 1} can overflow, and {@code m(#1)} passes an
 * {@code Integer} instead of a {@code Long} to a parameter of type {@code Object}. For an argument
 * of type {@code Long}, {@code m(#1)} passes the argument itself instead of a newly boxed value.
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
        return new ViewpointAdaptJavaExpression(thisReference, args, declaringClass, null)
                .convert(javaExpr);
    }

    /**
     * Viewpoint-adapts {@code javaExpr}, an expression in the declaration of a constructor, to an
     * invocation of or a reference to that constructor, as described in {@link
     * ViewpointAdaptJavaExpression}.
     *
     * @param javaExpr the expression to viewpoint-adapt
     * @param enclosingInstance the enclosing instance of the new object, or null if it has none
     * @param args the expressions that replace {@link FormalParameter}s; if null, {@link
     *     FormalParameter}s are not replaced
     * @param constructedClass the class that declares the constructor, or null if it is not known
     * @return the viewpoint-adapted expression
     */
    /*package-private*/ static JavaExpression viewpointAdaptAtConstructorInvocation(
            JavaExpression javaExpr,
            @Nullable JavaExpression enclosingInstance,
            @Nullable List<JavaExpression> args,
            @Nullable TypeElement constructedClass) {
        TypeElement declaringClass =
                constructedClass == null
                        ? null
                        : ElementUtils.strictEnclosingTypeElement(constructedClass);
        return new ViewpointAdaptJavaExpression(
                        enclosingInstance, args, declaringClass, constructedClass)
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

    /**
     * For a constructor invocation, the class that is constructed, whose {@code this} is the new
     * object; otherwise null.
     */
    private final @Nullable TypeElement constructedClass;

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
     * @param constructedClass for a constructor invocation, the class that is constructed;
     *     otherwise null
     */
    private ViewpointAdaptJavaExpression(
            @Nullable JavaExpression thisReference,
            @Nullable List<JavaExpression> args,
            @Nullable TypeElement declaringClass,
            @Nullable TypeElement constructedClass) {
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
        this.constructedClass = constructedClass;
    }

    @Override
    protected JavaExpression visitThisReference(ThisReference thisExpr, Void unused) {
        TypeElement exprClass = thisExpr.getThisClass();
        if (exprClass != null && constructedClass != null && exprClass.equals(constructedClass)) {
            // The new object cannot be named.  Compare for equality: the enclosing instance can
            // also be an instance of the constructed class.
            return new Unknown(thisExpr.getType());
        }
        if (thisReference == null) {
            return super.visitThisReference(thisExpr, unused);
        }
        TypeElement receiverClass =
                thisOfReceiver != null
                        ? thisOfReceiver.getThisClass()
                        : TypesUtils.getTypeElement(TypesUtils.upperBound(thisReference.getType()));
        if (exprClass != null
                && receiverClass != null
                && isOfEnclosingInstance(exprClass, receiverClass)) {
            if (thisOfReceiver == null) {
                // The enclosing instance of a receiver that is not a `this` or `super` reference,
                // such as a local variable, cannot be named.
                return new Unknown(thisExpr.getType());
            }
            // thisExpr is not the `this` of the class of the receiver, so it is the `this` of a
            // class that encloses the declaration, such as `Outer.this`.  For a receiver that is a
            // `this` reference itself, that is the `this` of a class that encloses the class of the
            // receiver.  This assumes the lexically enclosing instance, not one passed explicitly
            // as in `o.super()`.
            TypeElement enclosingClass =
                    JavaExpression.classOfEnclosingInstance(
                            declaringClass,
                            exprClass,
                            ElementUtils.strictEnclosingTypeElement(receiverClass));
            return enclosingClass.equals(exprClass)
                    ? thisExpr
                    : new ThisReference(enclosingClass.asType());
        }
        return thisReference;
    }

    @Override
    protected JavaExpression visitSuperReference(SuperReference superExpr, Void unused) {
        JavaExpression replacement = visitThisReference(superExpr.toThisReference(), unused);
        return SuperReference.isSuperAndThisOfSameClass(superExpr, replacement)
                ? superExpr
                : replacement;
    }

    @Override
    protected JavaExpression visitMethodCall(MethodCall methodCallExpr, Void unused) {
        JavaExpression receiver = convert(methodCallExpr.getReceiver());
        ExecutableElement method = methodCallExpr.getElement();
        if (methodCallExpr.getReceiver() instanceof SuperReference
                && !receiver.equals(methodCallExpr.getReceiver())
                && !MethodCall.cannotBeOverridden(method)) {
            // `super.m()` calls the method of the superclass, which a call on the replacement does
            // not express.
            return new Unknown(methodCallExpr.getType());
        }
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
        List<? extends VariableElement> parameters = method.getParameters();
        List<JavaExpression> arguments = methodCallExpr.getArguments();
        for (int i = 0; i < arguments.size(); i++) {
            if (isConvertedBeforeBoxing(arguments.get(i), parameters.get(i).asType())) {
                return new Unknown(methodCallExpr.getType());
            }
        }
        return new MethodCall(methodCallExpr.getType(), method, receiver, convert(arguments));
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
                JavaExpression arg = args.get(index);
                return losesPrecision(arg.getType(), parameterExpr.getType())
                        ? new Unknown(parameterExpr.getType())
                        : arg;
            }
        }
        return super.visitFormalParameter(parameterExpr, unused);
    }

    @Override
    protected JavaExpression visitArrayCreation(ArrayCreation arrayCreationExpr, Void unused) {
        // The dimensions are always converted to int.
        TypeMirror type = arrayCreationExpr.getType();
        for (JavaExpression initializer : arrayCreationExpr.getInitializers()) {
            if (isConvertedBeforeBoxing(initializer, ((ArrayType) type).getComponentType())) {
                return new Unknown(type);
            }
        }
        return super.visitArrayCreation(arrayCreationExpr, unused);
    }

    @Override
    protected JavaExpression visitBinaryOperation(BinaryOperation binaryOpExpr, Void unused) {
        return isOperandOfOtherType(binaryOpExpr.getLeft(), binaryOpExpr)
                        || isOperandOfOtherType(binaryOpExpr.getRight(), binaryOpExpr)
                ? new Unknown(binaryOpExpr.getType())
                : super.visitBinaryOperation(binaryOpExpr, unused);
    }

    @Override
    protected JavaExpression visitUnaryOperation(UnaryOperation unaryOpExpr, Void unused) {
        return isOperandOfOtherType(unaryOpExpr.getOperand(), unaryOpExpr)
                ? new Unknown(unaryOpExpr.getType())
                : super.visitUnaryOperation(unaryOpExpr, unused);
    }

    /**
     * Returns the type of the argument that replaces {@code expr}.
     *
     * @param expr an expression in the declaration
     * @return the type of the argument that replaces {@code expr}, or null if {@code expr} is not a
     *     {@link FormalParameter} that is replaced
     */
    private @Nullable TypeMirror typeOfReplacingArgument(JavaExpression expr) {
        if (args == null || !(expr instanceof FormalParameter)) {
            return null;
        }
        int index = ((FormalParameter) expr).getIndex() - 1;
        return index < args.size() ? args.get(index).getType() : null;
    }

    /**
     * Returns true if the conversion of an argument to the type of a formal parameter can lose
     * precision (JLS 5.1.2).
     *
     * @param argumentType the type of an argument
     * @param parameterType the type of the formal parameter
     * @return true if the conversion can lose precision
     */
    private static boolean losesPrecision(TypeMirror argumentType, TypeMirror parameterType) {
        TypeKind parameterKind = parameterType.getKind();
        if (!TypeKindUtils.isFloatingPoint(parameterKind)) {
            return false;
        }
        TypeKind argumentKind = TypeKindUtils.primitiveOrBoxedToTypeKind(argumentType);
        return argumentKind == TypeKind.LONG
                || (argumentKind == TypeKind.INT && parameterKind == TypeKind.FLOAT);
    }

    /**
     * Returns true if {@code expr} is a {@link FormalParameter} of a primitive type that is boxed,
     * and the argument that replaces it has another type. Then the argument is converted before the
     * boxing: widening leads to an instance of another class, and unboxing to another reference
     * than the argument, which a method can distinguish with {@code ==}.
     *
     * @param expr an expression in the declaration
     * @param targetType the type to which {@code expr} is converted
     * @return true if the argument that replaces {@code expr} is converted before it is boxed
     */
    private boolean isConvertedBeforeBoxing(JavaExpression expr, TypeMirror targetType) {
        TypeMirror argumentType = typeOfReplacingArgument(expr);
        TypeKind parameterKind = expr.getType().getKind();
        return argumentType != null
                && parameterKind.isPrimitive()
                && !targetType.getKind().isPrimitive()
                && argumentType.getKind() != parameterKind;
    }

    /**
     * Returns true if {@code operand} is a {@link FormalParameter} that is replaced by an argument
     * whose type can change the value of {@code operation}, because the operation is evaluated in
     * another type.
     *
     * @param operand an operand of {@code operation}
     * @param operation a unary or binary operation in the declaration
     * @return true if the argument that replaces {@code operand} can change the value
     */
    private boolean isOperandOfOtherType(JavaExpression operand, JavaExpression operation) {
        TypeMirror argumentType = typeOfReplacingArgument(operand);
        if (argumentType == null) {
            return false;
        }
        TypeKind parameterKind = operand.getType().getKind();
        if (operation instanceof BinaryOperation) {
            Tree.Kind operator = ((BinaryOperation) operation).getOperationKind();
            if ((operator == Tree.Kind.EQUAL_TO || operator == Tree.Kind.NOT_EQUAL_TO)
                    && argumentType.getKind().isPrimitive() != parameterKind.isPrimitive()) {
                // One compares values, the other one can compare references.
                return true;
            }
        }
        if (!parameterKind.isPrimitive()) {
            return false;
        }
        TypeKind argumentKind = TypeKindUtils.primitiveOrBoxedToTypeKind(argumentType);
        if (argumentKind == parameterKind) {
            return false;
        }
        // In a string concatenation, the operand is not promoted, and a char is not a number.
        return argumentKind == null
                || TypesUtils.isString(operation.getType())
                || TypeKindUtils.widenedNumericType(argumentKind, argumentKind)
                        != TypeKindUtils.widenedNumericType(parameterKind, parameterKind);
    }
}
