package org.checkerframework.dataflow.cfg.node;

import com.sun.source.tree.Tree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.OperandChanges;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;

/**
 * A node for the value of an operand whose expression can have another value when the operand is
 * used, because a later operand can change it. An example is the first argument in {@code f(x, x =
 * y)}.
 *
 * <p>No expression denotes this value, so {@link JavaExpression#fromNode} returns an {@link
 * Unknown}. Therefore, a transfer function does not store a fact about the operand as a fact about
 * the expression.
 *
 * <p>An {@link OperandValueNode} does not correspond to any tree node in the parsed AST. Its tree
 * is that of the operand, but looking up the tree in the control flow graph does not return this
 * node.
 */
public class OperandValueNode extends Node {

    /** The operand. */
    protected final Node operand;

    /** The changes that evaluating other operands causes. */
    private final OperandChanges laterChanges;

    /** The index in {@link #laterChanges} of the first operand that is evaluated after this one. */
    private final int start;

    /**
     * Creates an OperandValueNode.
     *
     * @param operand the operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param start the index in {@code laterChanges} of the first operand that is evaluated after
     *     {@code operand}
     */
    private OperandValueNode(Node operand, OperandChanges laterChanges, int start) {
        super(operand.getType());
        this.operand = operand;
        this.laterChanges = laterChanges;
        this.start = start;
    }

    /**
     * Returns the node to use for an operand: an {@link OperandValueNode} if a later operand can
     * change the value of its expression, and otherwise {@code operand} itself.
     *
     * @param operand the node for an operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param start the index in {@code laterChanges} of the first operand that is evaluated after
     *     {@code operand}
     * @return {@code operand}, or an {@link OperandValueNode} for it
     */
    public static Node of(Node operand, OperandChanges laterChanges, int start) {
        if (!laterChanges.haveSideEffects(start, laterChanges.size())
                || !canChange(operand, laterChanges, start)) {
            return operand;
        }
        OperandValueNode result = new OperandValueNode(operand, laterChanges, start);
        result.setInSource(false);
        return result;
    }

    /**
     * Returns true if a later operand can change the value of an operand's expression.
     *
     * @param operand the node for an operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param start the index in {@code laterChanges} of the first operand that is evaluated after
     *     {@code operand}
     * @return true if a later operand can change the value
     */
    private static boolean canChange(Node operand, OperandChanges laterChanges, int start) {
        // A fact about an assignment is a fact about its target and about the assigned expression.
        while (operand instanceof AssignmentNode) {
            AssignmentNode assignment = (AssignmentNode) operand;
            if (canChange(assignment.getTarget(), laterChanges, start)) {
                return true;
            }
            operand = assignment.getExpression();
        }
        return laterChanges.canChange(JavaExpression.fromNode(operand), start, laterChanges.size());
    }

    /**
     * Returns the node to use for a node that is evaluated as part of the operand, such as the
     * receiver of a method call. The later operands need not change its value.
     *
     * @param part a node that is evaluated as part of the operand
     * @return {@code part}, or an {@link OperandValueNode} for it
     */
    public Node ofPart(Node part) {
        Node result =
                operand instanceof OperandValueNode
                        ? ((OperandValueNode) operand).ofPart(part)
                        : part;
        return of(result, laterChanges, start);
    }

    /**
     * Returns the operand if the given node is an {@link OperandValueNode}, and otherwise the node.
     *
     * @param node a node
     * @return {@code node}, without any {@link OperandValueNode} around it
     */
    public static Node withoutOperandValue(Node node) {
        while (node instanceof OperandValueNode) {
            node = ((OperandValueNode) node).getOperand();
        }
        return node;
    }

    /**
     * Returns the operand.
     *
     * @return the operand
     */
    public Node getOperand() {
        return operand;
    }

    @Override
    public @Nullable Tree getTree() {
        return operand.getTree();
    }

    @Override
    public <R, P> R accept(NodeVisitor<R, P> visitor, P p) {
        return visitor.visitOperandValue(this, p);
    }

    @Override
    public String toString() {
        return "OperandValue(" + getOperand() + ")";
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof OperandValueNode)) {
            return false;
        }
        return getOperand().equals(((OperandValueNode) obj).getOperand());
    }

    @Override
    public int hashCode() {
        return Objects.hash(OperandValueNode.class, getOperand());
    }

    @Override
    @SideEffectFree
    public Collection<Node> getOperands() {
        return Collections.singletonList(getOperand());
    }
}
