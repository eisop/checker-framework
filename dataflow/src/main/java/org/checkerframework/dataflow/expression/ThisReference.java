package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Objects;

import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;

/** A use of {@code this}. */
public class ThisReference extends JavaExpression {
    /** The class whose {@code this} this is, or null if the type is not a declared type. */
    private final @Nullable TypeElement thisClass;

    /**
     * Create a new ThisReference.
     *
     * @param type the type of the {@code this} reference
     */
    public ThisReference(TypeMirror type) {
        super(type);
        this.thisClass = TypesUtils.getTypeElement(type);
    }

    /**
     * Returns the class whose {@code this} this is.
     *
     * @return the class whose {@code this} this is, or null if the type is not a declared type
     */
    @Nullable TypeElement getThisClass() {
        return thisClass;
    }

    // `this` and `Outer.this` denote different objects, so two ThisReferences are equal only if
    // they are the `this` of the same class.
    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        return obj instanceof ThisReference
                && Objects.equals(thisClass, ((ThisReference) obj).thisClass);
    }

    // The hash code of the class, which is also that of a SuperReference used in it: FieldAccess
    // and MethodCall can treat that `super` as equal to this `this`.
    @Override
    public int hashCode() {
        return Objects.hashCode(thisClass);
    }

    @Override
    public String toString() {
        if (Node.disambiguateOwner) {
            return "this{" + type + "}";
        } else {
            return "this";
        }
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
    public boolean syntacticEquals(JavaExpression je) {
        return equals(je);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return false; // 'this' is not modifiable
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitThisReference(this, p);
    }
}
