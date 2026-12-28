package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.TypesUtils;

import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * A ClassName represents either a class literal or the occurrence of a class as part of a static
 * field access or static method invocation.
 */
public class ClassName extends JavaExpression {
    /** The string representation of the raw type of this. */
    private final String typeString;

    /**
     * Creates a new ClassName object for the given type.
     *
     * @param type the type for the new ClassName. If it will represent a class literal, the type is
     *     declared, primitive, void, or array of one of them. If it represents part of a static
     *     field access or static method invocation, the type is declared, type variable, or array
     *     (including array of primitive).
     */
    public ClassName(TypeMirror type) {
        super(type);
        // The name of the element has no type arguments, not even those of an enclosing class. An
        // anonymous class has an empty name.
        String name =
                type.getKind() == TypeKind.DECLARED
                        ? TypesUtils.getQualifiedName((DeclaredType) type)
                        : "";
        this.typeString = name.isEmpty() ? type.toString() : name;
    }

    /**
     * Returns the string representation of the raw type of this, as it is written before the name
     * of a static member.
     *
     * @return the string representation of the raw type of this
     */
    /*package-private*/ String getTypeString() {
        return typeString;
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ClassName)) {
            return false;
        }
        ClassName other = (ClassName) obj;
        return typeString.equals(other.typeString);
    }

    @Override
    public int hashCode() {
        return typeString.hashCode();
    }

    @Override
    public String toString() {
        return typeString + ".class";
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
        return false;
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof ClassName)) {
            return false;
        }
        ClassName other = (ClassName) je;
        return typeString.equals(other.typeString);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return false; // not modifiable
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitClassName(this, p);
    }
}
