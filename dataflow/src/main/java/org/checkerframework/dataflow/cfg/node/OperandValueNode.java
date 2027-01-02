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
 * Represents the value of an operand whose expression can have another value when the operand is
 * used.
 *
 * <p>For example, in {@code f(x, x = y)}, the first argument keeps the original value of {@code x},
 * although {@code x} has been reassigned when {@code f} is invoked. Two nodes distinguish the
 * evaluation from its result:
 *
 * <ul>
 *   <li>A {@link LocalVariableNode} evaluates {@code x}. It is in a basic block, and the tree
 *       {@code x} maps to it.
 *   <li>An {@link OperandValueNode} for that node is the operand of the call. It represents the
 *       value that the evaluation produced. It evaluates nothing, so it is in no basic block, and
 *       an analysis has no store before or after it.
 * </ul>
 *
 * <p>The abstract value of this node is that of the original operand: {@code getValue} of an
 * analysis and of its result look it up there. But {@link JavaExpression#fromNode} returns an
 * {@link Unknown}, because the original expression might denote another value when the operand is
 * used. So a transfer function that learns something about the argument does not refine the current
 * value of {@code x}.
 *
 * <p>{@link #getTree} returns the tree of the original operand, and {@link #accept} visits the
 * original operand. Visitors and transfer functions need no method for this node, because an
 * analysis visits only nodes in basic blocks. Code that tests the class of an operand, or casts it,
 * can call {@link #withoutOperandValue} to get the original operand, but must not store a fact
 * about the expression of that operand.
 */
public final class OperandValueNode extends Node {

    /** The operand. */
    private final Node operand;

    /** The changes that evaluating other operands causes. */
    private final OperandChanges laterChanges;

    /**
     * The 0-based index in {@link #laterChanges} of the first operand that is evaluated after this
     * one.
     */
    private final int firstLater;

    /**
     * Creates an OperandValueNode.
     *
     * @param operand the operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param firstLater the 0-based index in {@code laterChanges} of the first operand that is
     *     evaluated after {@code operand}
     */
    private OperandValueNode(Node operand, OperandChanges laterChanges, int firstLater) {
        super(operand.getType());
        this.operand = operand;
        this.laterChanges = laterChanges;
        this.firstLater = firstLater;
    }

    /**
     * Returns the node to use for an operand: an {@link OperandValueNode} if a later operand can
     * change the value of its expression, and otherwise {@code operand} itself.
     *
     * @param operand the node for an operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param firstLater the 0-based index in {@code laterChanges} of the first operand that is
     *     evaluated after {@code operand}
     * @return {@code operand}, or an {@link OperandValueNode} for it
     */
    public static Node of(Node operand, OperandChanges laterChanges, int firstLater) {
        if (!laterChanges.haveSideEffects(firstLater, laterChanges.size())
                || !canChange(operand, laterChanges, firstLater)) {
            return operand;
        }
        OperandValueNode result = new OperandValueNode(operand, laterChanges, firstLater);
        result.setInSource(false);
        return result;
    }

    /**
     * Returns true if a later operand can change the value of an operand's expression.
     *
     * @param operand the node for an operand
     * @param laterChanges the changes that evaluating other operands causes
     * @param firstLater the 0-based index in {@code laterChanges} of the first operand that is
     *     evaluated after {@code operand}
     * @return true if a later operand can change the value
     */
    private static boolean canChange(Node operand, OperandChanges laterChanges, int firstLater) {
        // A fact about an assignment is a fact about its target and about the assigned expression.
        while (operand instanceof AssignmentNode) {
            AssignmentNode assignment = (AssignmentNode) operand;
            if (canChange(assignment.getTarget(), laterChanges, firstLater)) {
                return true;
            }
            operand = assignment.getExpression();
        }
        return laterChanges.canChange(
                JavaExpression.fromNode(operand), firstLater, laterChanges.size());
    }

    /**
     * Returns the node to use for a part of the operand, such as the receiver if the operand is a
     * method call. A later operand that changes the value of the operand does not necessarily
     * change the value of each part, so this checks the part separately.
     *
     * @param part a node that is evaluated as part of the operand
     * @return {@code part}, or an {@link OperandValueNode} for it
     */
    public Node ofPart(Node part) {
        Node result =
                operand instanceof OperandValueNode
                        ? ((OperandValueNode) operand).ofPart(part)
                        : part;
        return of(result, laterChanges, firstLater);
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

    /** Visits the operand. An analysis does not call this, because this node is in no block. */
    @Override
    public <R, P> R accept(NodeVisitor<R, P> visitor, P p) {
        return operand.accept(visitor, p);
    }

    @Override
    public String toString() {
        return "OperandValue(" + operand + ")";
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof OperandValueNode)) {
            return false;
        }
        return operand.equals(((OperandValueNode) obj).operand);
    }

    @Override
    public int hashCode() {
        return Objects.hash(OperandValueNode.class, operand);
    }

    @Override
    @SideEffectFree
    public Collection<Node> getOperands() {
        return Collections.singletonList(operand);
    }
}
