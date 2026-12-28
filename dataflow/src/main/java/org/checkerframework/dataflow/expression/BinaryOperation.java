package org.checkerframework.dataflow.expression;

import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.cfg.node.BinaryOperationNode;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TypesUtils;

import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/** JavaExpression for binary operations. */
public class BinaryOperation extends JavaExpression {

    /** The binary operation kind. */
    protected final Tree.Kind operationKind;

    /** The left operand. */
    protected final JavaExpression left;

    /** The right operand. */
    protected final JavaExpression right;

    /**
     * Create a binary operation.
     *
     * @param type the result type
     * @param operationKind the operator
     * @param left the left operand
     * @param right the right operand
     */
    public BinaryOperation(
            TypeMirror type, Tree.Kind operationKind, JavaExpression left, JavaExpression right) {
        super(type);
        this.operationKind = operationKind;
        this.left = left;
        this.right = right;
    }

    /**
     * Create a binary operation.
     *
     * @param node the binary operation node
     * @param left the left operand
     * @param right the right operand
     */
    public BinaryOperation(BinaryOperationNode node, JavaExpression left, JavaExpression right) {
        this(node.getType(), node.getTree().getKind(), left, right);
    }

    /**
     * Returns the operator of this binary operation.
     *
     * @return the binary operation kind
     */
    public Tree.Kind getOperationKind() {
        return operationKind;
    }

    /**
     * Returns the left operand of this binary operation.
     *
     * @return the left operand
     */
    public JavaExpression getLeft() {
        return left;
    }

    /**
     * Returns the right operand of this binary operation.
     *
     * @return the right operand
     */
    public JavaExpression getRight() {
        return right;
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
        T result = left.containedOfClass(clazz);
        if (result != null) {
            return result;
        }
        return right.containedOfClass(clazz);
    }

    @Override
    public boolean isPure(AnnotationProvider provider) {
        return left.isPure(provider) && right.isPure(provider);
    }

    @Override
    public boolean isAssignableByOtherCode() {
        return left.isAssignableByOtherCode() || right.isAssignableByOtherCode();
    }

    @Override
    public boolean isModifiableByOtherCode() {
        return left.isModifiableByOtherCode() || right.isModifiableByOtherCode();
    }

    @Override
    public boolean syntacticEquals(JavaExpression je) {
        if (!(je instanceof BinaryOperation)) {
            return false;
        }
        BinaryOperation other = (BinaryOperation) je;
        return operationKind == other.getOperationKind()
                && left.syntacticEquals(other.left)
                && right.syntacticEquals(other.right);
    }

    @Override
    public boolean containsSyntacticEqualJavaExpression(JavaExpression other) {
        return this.syntacticEquals(other)
                || left.containsSyntacticEqualJavaExpression(other)
                || right.containsSyntacticEqualJavaExpression(other);
    }

    @Override
    public boolean containsModifiableAliasOf(Store<?> store, JavaExpression other) {
        return left.containsModifiableAliasOf(store, other)
                || right.containsModifiableAliasOf(store, other);
    }

    /** Cache the hashCode. Recomputed if zero. */
    private int hashCodeCache = 0;

    @Override
    public int hashCode() {
        if (hashCodeCache == 0) {
            int h = 1;
            h = 31 * h + (operationKind != null ? operationKind.hashCode() : 0);
            if (isCommutative()) {
                // equals() ignores operand order for commutative operations, so the hash code
                // must not depend on operand order either.  Use a symmetric combination of the
                // operand hash codes (addition) so that "a OP b" and "b OP a" hash identically.
                h = 31 * h + (left.hashCode() + right.hashCode());
            } else {
                h = 31 * h + (left != null ? left.hashCode() : 0);
                h = 31 * h + (right != null ? right.hashCode() : 0);
            }
            hashCodeCache = h == 0 ? 1 : h;
        }
        return hashCodeCache;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BinaryOperation)) {
            return false;
        }
        BinaryOperation biOp = (BinaryOperation) other;
        if (!(operationKind == biOp.getOperationKind())) {
            return false;
        }
        if (isCommutative()) {
            return (left.equals(biOp.left) && right.equals(biOp.right))
                    || (left.equals(biOp.right) && right.equals(biOp.left));
        }
        return left.equals(biOp.left) && right.equals(biOp.right);
    }

    /**
     * Returns true if the binary operation is commutative, e.g., x + y == y + x.
     *
     * @return true if the binary operation is commutative
     */
    private boolean isCommutative() {
        switch (operationKind) {
            case PLUS:
                // String concatenation is not commutative.
                return !TypesUtils.isString(type);
            case MULTIPLY:
            case AND:
            case OR:
            case XOR:
            case EQUAL_TO:
            case NOT_EQUAL_TO:
            case CONDITIONAL_AND:
            case CONDITIONAL_OR:
                return true;
            default:
                return false;
        }
    }

    @Override
    public String toString() {
        // All binary operators are left-associative.
        int precedence = precedence(operationKind);
        // For int additions, `a + (b + c)` is always `a + b + c`. That does not hold for other
        // operations: `a * (b / c * d)` is not `a * b / c * d`.
        boolean isIntSum =
                operationKind == Tree.Kind.PLUS
                        && getType().getKind() == TypeKind.INT
                        && right instanceof BinaryOperation
                        && ((BinaryOperation) right).operationKind == Tree.Kind.PLUS;
        return operandToString(left, precedence)
                + " "
                + operationKindToString(operationKind)
                + " "
                + operandToString(right, isIntSum ? precedence : precedence + 1);
    }

    /**
     * Returns the Java source code representation of an operand, in parentheses if it is a binary
     * operation with a lower precedence than the given one.
     *
     * @param operand an operand of this operation
     * @param minPrecedence the lowest precedence of an operand without parentheses
     * @return the Java source code representation of the operand
     */
    private static String operandToString(JavaExpression operand, int minPrecedence) {
        if (operand instanceof BinaryOperation
                && precedence(((BinaryOperation) operand).operationKind) < minPrecedence) {
            return "(" + operand + ")";
        }
        return operand.toString();
    }

    /**
     * Returns the precedence of a binary operator. An operator with a higher precedence binds more
     * tightly.
     *
     * @param operationKind a binary operation kind
     * @return the precedence of the operator
     */
    private static int precedence(Tree.Kind operationKind) {
        switch (operationKind) {
            case CONDITIONAL_OR:
                return 1;
            case CONDITIONAL_AND:
                return 2;
            case OR:
                return 3;
            case XOR:
                return 4;
            case AND:
                return 5;
            case EQUAL_TO:
            case NOT_EQUAL_TO:
                return 6;
            case LESS_THAN:
            case LESS_THAN_EQUAL:
            case GREATER_THAN:
            case GREATER_THAN_EQUAL:
                return 7;
            case LEFT_SHIFT:
            case RIGHT_SHIFT:
            case UNSIGNED_RIGHT_SHIFT:
                return 8;
            case PLUS:
            case MINUS:
                return 9;
            case MULTIPLY:
            case DIVIDE:
            case REMAINDER:
                return 10;
            default:
                throw new BugInCF("unhandled " + operationKind);
        }
    }

    /**
     * Returns the Java source code representation of the given operation.
     *
     * @param operationKind an unary operation kind
     * @return the Java source code representation of the given operation
     */
    private String operationKindToString(Tree.Kind operationKind) {
        switch (operationKind) {
            case CONDITIONAL_AND:
                return "&&";
            case AND:
                return "&";
            case OR:
                return "|";
            case DIVIDE:
                return "/";
            case EQUAL_TO:
                return "==";
            case GREATER_THAN:
                return ">";
            case GREATER_THAN_EQUAL:
                return ">=";
            case LEFT_SHIFT:
                return "<<";
            case LESS_THAN:
                return "<";
            case LESS_THAN_EQUAL:
                return "<=";
            case MINUS:
                return "-";
            case MULTIPLY:
                return "*";
            case NOT_EQUAL_TO:
                return "!=";
            case CONDITIONAL_OR:
                return "||";
            case PLUS:
                return "+";
            case REMAINDER:
                return "%";
            case RIGHT_SHIFT:
                return ">>";
            case UNSIGNED_RIGHT_SHIFT:
                return ">>>";
            case XOR:
                return "^";
            default:
                throw new BugInCF("unhandled " + operationKind);
        }
    }

    @Override
    public <R, P> R accept(JavaExpressionVisitor<R, P> visitor, P p) {
        return visitor.visitBinaryOperation(this, p);
    }
}
