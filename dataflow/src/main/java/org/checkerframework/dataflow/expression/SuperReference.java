package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Objects;

import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;

/** A use of {@code super}. */
public class SuperReference extends JavaExpression {

    /** The class in which {@code super} is used; {@code super} denotes the {@code this} of it. */
    private final TypeElement thisClass;

    /**
     * Creates a new {@link SuperReference}.
     *
     * @param type the type of the {@code super} reference, the superclass of {@code thisClass}
     * @param thisClass the class in which {@code super} is used
     */
    public SuperReference(TypeMirror type, TypeElement thisClass) {
        super(type);
        this.thisClass = thisClass;
    }

    /**
     * Returns the {@code this} of the class in which {@code super} is used, the object that this
     * denotes.
     *
     * @return the {@code this} of the class in which {@code super} is used
     */
    ThisReference toThisReference() {
        return new ThisReference(thisClass.asType());
    }

    /**
     * Returns true if one of {@code a} and {@code b} is a {@code super} and the other the {@code
     * this} of the class in which that {@code super} is used, so that both denote the same object.
     *
     * @param a an expression
     * @param b an expression
     * @return true if {@code a} and {@code b} are a {@code super} and a {@code this} that denote
     *     the same object
     */
    static boolean isSuperAndThisOfSameClass(JavaExpression a, JavaExpression b) {
        if (a instanceof ThisReference && b instanceof SuperReference) {
            return isSuperOfThis((SuperReference) b, (ThisReference) a);
        }
        return a instanceof SuperReference
                && b instanceof ThisReference
                && isSuperOfThis((SuperReference) a, (ThisReference) b);
    }

    /**
     * Returns true if {@code superRef} is used in the class of {@code thisRef}.
     *
     * @param superRef a {@code super} reference
     * @param thisRef a {@code this} reference
     * @return true if {@code superRef} is used in the class of {@code thisRef}
     */
    private static boolean isSuperOfThis(SuperReference superRef, ThisReference thisRef) {
        return Objects.equals(superRef.thisClass, thisRef.getThisClass());
    }

    /**
     * Returns the class in which {@code super} is used.
     *
     * @return the class in which {@code super} is used
     */
    TypeElement getThisClass() {
        return thisClass;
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
        return getClass() == clazz ? (T) this : null;
    }

    @Override
    public boolean isPure(AnnotationProvider provider) {
        return true;
    }

    @Override
    public boolean isAssignableByOtherCode() {
        return false;
    }

    @Override
    public boolean isModifiableByOtherCode() {
        return !TypesUtils.isImmutableTypeInJdk(type);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return false;
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        return equals(je);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other);
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        return obj instanceof SuperReference && thisClass.equals(((SuperReference) obj).thisClass);
    }

    // The hash code of the `this` of the same class, which FieldAccess and MethodCall treat as
    // equal to this.
    @Override
    public int hashCode() {
        return thisClass.hashCode();
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitSuperReference(this, p);
    }

    @Override
    public String toString() {
        return "super";
    }
}
