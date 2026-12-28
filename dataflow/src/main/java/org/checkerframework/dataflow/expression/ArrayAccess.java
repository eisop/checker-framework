package org.checkerframework.dataflow.expression;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.javacutil.AnnotationProvider;

import javax.lang.model.type.TypeMirror;

/** An array access. */
public class ArrayAccess extends JavaExpression {

    /** The array being accessed. */
    protected final JavaExpression array;

    /** The index; an expression of type int. */
    protected final JavaExpression index;

    /**
     * Create a new ArrayAccess.
     *
     * @param type the type of the array access
     * @param array the array being accessed
     * @param index the index; an expression of type int
     */
    public ArrayAccess(TypeMirror type, JavaExpression array, JavaExpression index) {
        super(type);
        this.array = array;
        this.index = index;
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
        T result = array.containedOfClass(clazz);
        if (result != null) {
            return result;
        }
        return index.containedOfClass(clazz);
    }

    @Override
    public boolean isPure(AnnotationProvider provider) {
        return array.isPure(provider) && index.isPure(provider);
    }

    /**
     * Returns the array being accessed.
     *
     * @return the array being accessed
     */
    public JavaExpression getArray() {
        return array;
    }

    public JavaExpression getIndex() {
        return index;
    }

    @Override
    public boolean isAssignableByOtherCode() {
        return true;
    }

    @Override
    public boolean isModifiableByOtherCode() {
        return true;
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof ArrayAccess)) {
            return false;
        }
        ArrayAccess other = (ArrayAccess) je;
        return array.syntacticEquals(other.array) && index.syntacticEquals(other.index);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return syntacticEquals(other)
                || array.containsSyntacticEqualJavaExpression(other)
                || index.containsSyntacticEqualJavaExpression(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        if (array.containsModifiableAliasOf(store, other)) {
            return true;
        }
        return index.containsModifiableAliasOf(store, other);
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ArrayAccess)) {
            return false;
        }
        ArrayAccess other = (ArrayAccess) obj;
        return array.equals(other.array) && index.equals(other.index);
    }

    /** Cache the hashCode. Recomputed if zero. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            int h = 1;
            h = 31 * h + (array != null ? array.hashCode() : 0);
            h = 31 * h + (index != null ? index.hashCode() : 0);
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }

    @Override
    public String toString() {
        StringBuilder result = new StringBuilder();
        result.append(array.toString());
        result.append("[");
        result.append(index.toString());
        result.append("]");
        return result.toString();
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitArrayAccess(this, p);
    }
}
