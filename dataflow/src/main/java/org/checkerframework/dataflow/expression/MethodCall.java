package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.util.PurityUtils;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;

/** A call to a @Deterministic method. */
public class MethodCall extends JavaExpression {

    /** The method being called. */
    protected final ExecutableElement method;

    /** The receiver argument. */
    protected final JavaExpression receiver;

    /** The arguments. */
    protected final List<JavaExpression> arguments;

    /**
     * Creates a new MethodCall.
     *
     * @param type the type of the method call
     * @param method the method being called
     * @param receiver the receiver argument
     * @param arguments the arguments
     */
    public MethodCall(
            TypeMirror type,
            ExecutableElement method,
            JavaExpression receiver,
            List<JavaExpression> arguments) {
        super(type);
        this.receiver = receiver;
        this.arguments = arguments;
        this.method = method;
    }

    /**
     * Returns the ExecutableElement for the method call.
     *
     * @return the ExecutableElement for the method call
     */
    public ExecutableElement getElement() {
        return method;
    }

    /**
     * Returns the method call receiver (for inspection only - do not modify).
     *
     * @return the method call receiver (for inspection only - do not modify)
     */
    public JavaExpression getReceiver() {
        return receiver;
    }

    /**
     * Returns the method call arguments (for inspection only - do not modify any of the arguments).
     *
     * @return the method call arguments (for inspection only - do not modify any of the arguments)
     */
    public List<JavaExpression> getArguments() {
        return Collections.unmodifiableList(arguments);
    }

    @SuppressWarnings({
        "unchecked", // generic cast
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible",
        "keyfor:cast.unsafe" // the class of the operand is clazz, so the operand is a T
    })
    @Override
    public <T extends JavaExpression> @Nullable T containedOfClass(Class<T> clazz) {

        if (getClass() == clazz) {
            return (T) this;
        }

        T result = receiver.containedOfClass(clazz);
        if (result != null) {
            return result;
        }
        for (JavaExpression p : arguments) {
            result = p.containedOfClass(clazz);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A deterministic method that modifies the heap may return a different value when it is
     * called again, so a call is pure only if the method is also side-effect-free.
     */
    @Override
    public boolean isPure(AnnotationProvider provider) {
        return (PurityUtils.isDeterministic(provider, method) || provider.isDeterministic(method))
                && (PurityUtils.isSideEffectFree(provider, method)
                        || provider.isSideEffectFree(method))
                && receiver.isPure(provider)
                && listIsPure(arguments, provider);
    }

    @Override
    public boolean isAssignableByOtherCode() {
        if (receiver.isModifiableByOtherCode()) {
            return true;
        }
        for (int i = 0, n = arguments.size(); i < n; ++i) {
            if (arguments.get(i).isModifiableByOtherCode()) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns true for every method call. The value of a call depends on the heap, not only on
     * its receiver and its arguments: a call that reads a static field, such as {@code Foo.get()},
     * has a class name as its receiver and no arguments, but its value changes when another method
     * assigns the field. No annotation expresses that a method does not read the heap, so no call
     * is exempt. (A call is still {@link #isAssignableByOtherCode} only if its receiver or an
     * argument is, which decides whether the callee can change what the call denotes, as for {@code
     * a.get().f}.)
     */
    @Override
    public boolean isModifiableByOtherCode() {
        return true;
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof MethodCall)) {
            return false;
        }
        MethodCall other = (MethodCall) je;
        return method.equals(other.method)
                && (this.receiver.syntacticEquals(other.receiver)
                        || isSuperAndThisWithSameImplementation(other))
                && JavaExpression.syntacticEqualsList(this.arguments, other.arguments);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return syntacticEquals(other)
                || receiver.containsSyntacticEqualJavaExpression(other)
                || JavaExpression.listContainsSyntacticEqualJavaExpression(arguments, other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        if (receiver.containsModifiableAliasOf(store, other)) {
            return true;
        }
        for (JavaExpression p : arguments) {
            if (p.containsModifiableAliasOf(store, other)) {
                return true;
            }
        }
        return false; // the method call itself is not modifiable
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof MethodCall)) {
            return false;
        }
        if (method.getKind() == ElementKind.CONSTRUCTOR) {
            // No two constructor instances are equal.
            return false;
        }
        MethodCall other = (MethodCall) obj;
        return method.equals(other.method)
                && (receiver.equals(other.receiver) || isSuperAndThisWithSameImplementation(other))
                && arguments.equals(other.arguments);
    }

    /**
     * Returns true if the receivers of this and {@code other} are a {@code super} and the {@code
     * this} of the class in which it is used, and both calls invoke the same implementation of
     * {@link #method}. {@code super.m()} invokes the implementation of the superclass without
     * dynamic dispatch, and {@code this.m()} dispatches dynamically. They invoke the same
     * implementation if {@code m} cannot be overridden, or if the class is final and neither it nor
     * its interfaces declare a method named {@code m}: then no override of the implementation of
     * the superclass exists for {@code this.m()} to dispatch to. The method of a viewpoint-adapted
     * {@code this.m()} is that of the declaration of the contract, even if the class overrides it,
     * so the method being equal is not enough.
     *
     * @param other a call of the same method
     * @return true if the receivers are {@code super} and {@code this} of the same class and both
     *     calls invoke the same implementation
     */
    private boolean isSuperAndThisWithSameImplementation(MethodCall other) {
        if (!SuperReference.isSuperAndThisOfSameClass(receiver, other.receiver)) {
            return false;
        }
        if (cannotBeOverridden(method)) {
            return true;
        }
        TypeElement thisClass =
                ((SuperReference) (receiver instanceof SuperReference ? receiver : other.receiver))
                        .getThisClass();
        return ElementUtils.isFinal(thisClass) && !declaresMethodNamedLike(thisClass, method);
    }

    /**
     * Returns true if no subclass can override {@code method}, because it is final or private.
     *
     * @param method a method
     * @return true if {@code method} is final or private
     */
    static boolean cannotBeOverridden(ExecutableElement method) {
        return ElementUtils.isFinal(method) || method.getModifiers().contains(Modifier.PRIVATE);
    }

    /**
     * Returns true if {@code clazz} or an interface that it implements declares a method, other
     * than {@code method}, with the name of {@code method}: possibly an override or an overload of
     * it.
     *
     * @param clazz a class
     * @param method a method
     * @return true if {@code clazz} or one of its interfaces declares another method named like
     *     {@code method}
     */
    static boolean declaresMethodNamedLike(TypeElement clazz, ExecutableElement method) {
        for (ExecutableElement m : ElementFilter.methodsIn(clazz.getEnclosedElements())) {
            if (!m.equals(method) && m.getSimpleName() == method.getSimpleName()) {
                return true;
            }
        }
        for (TypeMirror iface : clazz.getInterfaces()) {
            TypeElement ifaceElement = TypesUtils.getTypeElement(iface);
            if (ifaceElement != null && declaresMethodNamedLike(ifaceElement, method)) {
                return true;
            }
        }
        return false;
    }

    /** Cache the hashCode. Recomputed if zero. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            int h;
            if (method.getKind() == ElementKind.CONSTRUCTOR) {
                // No two constructor instances have the same hashcode.
                h = System.identityHashCode(this);
            } else {
                h = 1;
                h = 31 * h + (method != null ? method.hashCode() : 0);
                h = 31 * h + (receiver != null ? receiver.hashCode() : 0);
                h = 31 * h + (arguments != null ? arguments.hashCode() : 0);
            }
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }

    @Override
    public String toString() {
        StringBuilder preParen = new StringBuilder();
        if (receiver instanceof ClassName) {
            preParen.append(((ClassName) receiver).getTypeString());
        } else if (receiver instanceof BinaryOperation) {
            // A string concatenation.
            preParen.append("(").append(receiver).append(")");
        } else {
            preParen.append(receiver);
        }
        preParen.append(".");
        String methodName = method.getSimpleName().toString();
        preParen.append(methodName);
        preParen.append("(");
        StringJoiner result = new StringJoiner(", ", preParen, ")");
        for (JavaExpression argument : arguments) {
            result.add(argument.toString());
        }
        return result.toString();
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitMethodCall(this, p);
    }
}
