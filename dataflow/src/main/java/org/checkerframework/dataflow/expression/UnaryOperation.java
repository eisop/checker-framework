package org.checkerframework.dataflow.expression;

import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.cfg.node.UnaryOperationNode;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.BugInCF;

import javax.lang.model.type.TypeMirror;

/** JavaExpression for unary operations. */
public class UnaryOperation extends JavaExpression {

    /** The unary operation kind. */
    protected final Tree.Kind operationKind;

    /** The operand. */
    protected final JavaExpression operand;

    /**
     * Create a unary operation.
     *
     * @param type the type of the result
     * @param operationKind the operator
     * @param operand the operand
     */
    public UnaryOperation(TypeMirror type, Tree.Kind operationKind, JavaExpression operand) {
        super(operand.type);
        this.operationKind = operationKind;
        this.operand = operand;
    }

    /**
     * Create a unary operation.
     *
     * @param node the unary operation node
     * @param operand the operand
     */
    public UnaryOperation(UnaryOperationNode node, JavaExpression operand) {
        this(node.getType(), node.getTree().getKind(), operand);
    }

    /**
     * Returns the operator of this unary operation.
     *
     * @return the unary operation kind
     */
    public Tree.Kind getOperationKind() {
        return operationKind;
    }

    /**
     * Returns the operand of this unary operation.
     *
     * @return the operand
     */
    public JavaExpression getOperand() {
        return operand;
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
        return operand.containedOfClass(clazz);
    }

    @Override
    public boolean isPure(AnnotationProvider provider) {
        return operand.isPure(provider);
    }

    @Override
    public boolean isAssignableByOtherCode() {
        return operand.isAssignableByOtherCode();
    }

    @Override
    public boolean isModifiableByOtherCode() {
        return operand.isModifiableByOtherCode();
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof UnaryOperation)) {
            return false;
        }
        UnaryOperation other = (UnaryOperation) je;
        return operationKind == other.getOperationKind() && operand.syntacticEquals(other.operand);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other) || operand.containsSyntacticEqualJavaExpression(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return operand.containsModifiableAliasOf(store, other);
    }

    /** Cache the hashCode. Recomputed if zero. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            int h = 1;
            h = 31 * h + (operationKind != null ? operationKind.hashCode() : 0);
            h = 31 * h + (operand != null ? operand.hashCode() : 0);
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UnaryOperation)) {
            return false;
        }
        UnaryOperation unOp = (UnaryOperation) other;
        return operationKind == unOp.getOperationKind() && operand.equals(unOp.operand);
    }

    @Override
    public String toString() {
        String operandString = operand.toString();
        if (operand instanceof BinaryOperation
                // `--x` would be a decrement.
                || (operationKind == Tree.Kind.UNARY_MINUS && operandString.startsWith("-"))
                || (operationKind == Tree.Kind.UNARY_PLUS && operandString.startsWith("+"))) {
            operandString = "(" + operandString + ")";
        }
        switch (operationKind) {
            case BITWISE_COMPLEMENT:
                return "~" + operandString;
            case LOGICAL_COMPLEMENT:
                return "!" + operandString;
            case POSTFIX_DECREMENT:
                return operandString + "--";
            case POSTFIX_INCREMENT:
                return operandString + "++";
            case PREFIX_DECREMENT:
                return "--" + operandString;
            case PREFIX_INCREMENT:
                return "++" + operandString;
            case UNARY_MINUS:
                return "-" + operandString;
            case UNARY_PLUS:
                return "+" + operandString;
            default:
                throw new BugInCF("Unrecognized unary operation kind " + operationKind);
        }
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitUnaryOperation(this, p);
    }
}
