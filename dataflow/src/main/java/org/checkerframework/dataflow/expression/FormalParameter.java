package org.checkerframework.dataflow.expression;

import com.sun.tools.javac.code.Symbol.VarSymbol;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TypeAnnotationUtils;

import javax.lang.model.element.VariableElement;

/**
 * A formal parameter, represented by its 1-based index.
 *
 * <p>{@link LocalVariable} represents a formal parameter expressed using its name.
 */
public class FormalParameter extends JavaExpression {

    /** The 1-based index. */
    protected final int index;

    /** The element for this formal parameter. */
    protected final VariableElement element;

    /**
     * Creates a FormalParameter.
     *
     * @param index the 1-based index
     * @param element the element for the formal parameter
     */
    public FormalParameter(int index, VariableElement element) {
        super(ElementUtils.getType(element));
        this.index = index;
        this.element = element;
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof FormalParameter)) {
            return false;
        }

        FormalParameter other = (FormalParameter) obj;
        return this.index == other.index && LocalVariable.sameElement(this.element, other.element);
    }

    /**
     * Returns the 1-based index of this formal parameter.
     *
     * @return the 1-based index of this formal parameter
     */
    public int getIndex() {
        return index;
    }

    /**
     * Returns the element for this variable.
     *
     * @return the element for this variable
     */
    public VariableElement getElement() {
        return element;
    }

    /** Cache the hashCode. Recomputed if zero. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            VarSymbol vs = (VarSymbol) element;
            int h = 1;
            h = 31 * h + Integer.hashCode(index);
            h = 31 * h + vs.name.toString().hashCode();
            h = 31 * h + TypeAnnotationUtils.unannotatedType(vs.type).toString().hashCode();
            h = 31 * h + vs.owner.toString().hashCode();
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }

    @Override
    public String toString() {
        return "#" + index;
    }

    @Override
    public String toStringDebug() {
        return super.toStringDebug()
                + " [element="
                + element
                + ", owner="
                + ((VarSymbol) element).owner
                + "]";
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
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof FormalParameter)) {
            return false;
        }
        FormalParameter other = (FormalParameter) je;
        return index == other.index;
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return syntacticEquals(other);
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
    public boolean isPure(AnnotationProvider provider) {
        return true;
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitFormalParameter(this, p);
    }
}
