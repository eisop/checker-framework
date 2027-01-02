package org.checkerframework.dataflow.expression;

import com.sun.source.tree.Tree;

import org.checkerframework.checker.interning.qual.UsesObjectEquals;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.TreeUtils;

import javax.lang.model.type.TypeMirror;

/** Stands for any expression that the Dataflow Framework lacks explicit support for. */
@UsesObjectEquals
public class Unknown extends JavaExpression {

    /** String representation of the expression that has no corresponding {@code JavaExpression}. */
    private final String originalExpression;

    /** True if this stands for the value of an operand whose expression can have another value. */
    private final boolean isChangedOperand;

    /**
     * Create a new Unknown JavaExpression.
     *
     * @param type the Java type of this
     */
    public Unknown(TypeMirror type) {
        this(type, "?");
    }

    /**
     * Create a new Unknown JavaExpression.
     *
     * @param type the Java type of this
     * @param originalExpression a String representation of the expression that has no corresponding
     *     {@code JavaExpression}
     */
    public Unknown(TypeMirror type, String originalExpression) {
        this(type, originalExpression, false);
    }

    /**
     * Create a new Unknown JavaExpression.
     *
     * @param type the Java type of this
     * @param originalExpression a String representation of the expression that has no corresponding
     *     {@code JavaExpression}
     * @param isChangedOperand true if this stands for the value of an operand whose expression can
     *     have another value
     */
    private Unknown(TypeMirror type, String originalExpression, boolean isChangedOperand) {
        super(type);
        this.originalExpression = originalExpression;
        this.isChangedOperand = isChangedOperand;
    }

    /**
     * Creates an Unknown for the value of an operand whose expression can have another value when
     * this is used, because evaluating another operand or executing the invoked method can change
     * it. No expression denotes the value.
     *
     * @param type the Java type of the operand
     * @return an Unknown for the value of an operand
     */
    public static Unknown forChangedOperand(TypeMirror type) {
        // There is no original expression.
        return new Unknown(type, "?", true);
    }

    /**
     * Returns true if this was created by {@link #forChangedOperand}. Then, {@link
     * #hasOriginalExpression} returns false.
     *
     * @return true if this stands for the value of an operand whose expression can have another
     *     value
     */
    public boolean isChangedOperand() {
        return isChangedOperand;
    }

    /**
     * Create a new Unknown JavaExpression.
     *
     * @param tree a tree that does not have a corresponding {@code JavaExpression}
     */
    public Unknown(Tree tree) {
        this(TreeUtils.typeOf(tree), TreeUtils.toStringTruncated(tree, 40));
    }

    /**
     * Create a new Unknown JavaExpression.
     *
     * @param node a node that does not have a corresponding {@code JavaExpression}
     */
    public Unknown(Node node) {
        this(node.getType(), node.toString());
    }

    /**
     * Returns true if this was created from an expression, such as a tree or a node, whose string
     * representation {@link #toString} returns. Otherwise, this was created by {@link
     * #Unknown(TypeMirror)} and stands for an expression that cannot be written; its {@link
     * #toString} returns "?" unless a subclass overrides it.
     *
     * @return true if this was created from an expression
     */
    public boolean hasOriginalExpression() {
        return !originalExpression.equals("?");
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj == this;
    }

    // Overridden to avoid an error "overrides equals, but does not override hashCode"
    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }

    @Override
    public String toString() {
        return originalExpression;
    }

    @SuppressWarnings({
        "unchecked", // generic cast
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    @Override
    public <T extends JavaExpression> @Nullable T containedOfClass(Class<T> clazz) {
        return getClass() == clazz ? (T) this : null;
    }

    @Override
    public boolean isPure(AnnotationProvider provider) {
        return false;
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
        return this == je;
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return true;
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitUnknown(this, p);
    }
}
