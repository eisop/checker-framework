package org.checkerframework.dataflow.cfg.node;

import com.sun.source.tree.CaseTree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.plumelib.util.StringsPlume;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import javax.lang.model.type.TypeKind;
import javax.lang.model.util.Types;

/**
 * A node for a case in a switch statement. Although a case has no abstract value, it can imply
 * facts about the abstract values of its operands.
 *
 * <pre>
 *   case <em>constant</em>:
 * </pre>
 */
public class CaseNode extends Node {

    /** The tree for this node. */
    protected final CaseTree tree;

    /**
     * The Node for the assignment of the switch selector expression to a synthetic local variable.
     */
    protected final AssignmentNode selectorExprAssignment;

    /**
     * The case expressions to match the switch expression against: the operands of (possibly
     * multiple) case labels.
     */
    protected final List<Node> caseExprs;

    /**
     * The guard (the expression in the {@code when} clause) for this case. It is evaluated after
     * this node, only if the case labels match, and it is not an operand of this node.
     */
    protected @Nullable Node guard;

    /**
     * Create a new CaseNode.
     *
     * @param tree the tree for this node
     * @param selectorExprAssignment the Node for the assignment of the switch selector expression
     *     to a synthetic local variable
     * @param caseExprs the case expression(s) to match the switch expression against
     * @param guard the guard expression or null; the CFG builder passes null and sets the guard
     *     with {@link #setGuard} after building it
     * @param types a factory of utility methods for operating on types
     */
    public CaseNode(
            CaseTree tree,
            AssignmentNode selectorExprAssignment,
            List<Node> caseExprs,
            @Nullable Node guard,
            Types types) {
        super(types.getNoType(TypeKind.NONE));
        this.tree = tree;
        this.selectorExprAssignment = selectorExprAssignment;
        this.caseExprs = caseExprs;
        this.guard = guard;
    }

    /**
     * The Node for the assignment of the switch selector expression to a synthetic local variable.
     * This is used to refine the type of the switch selector expression in a case block.
     *
     * @return the assignment of the switch selector expression to a synthetic local variable
     */
    public AssignmentNode getSwitchOperand() {
        return selectorExprAssignment;
    }

    /**
     * Gets the nodes corresponding to the case expressions. There can be multiple expressions since
     * Java 12.
     *
     * @return the nodes corresponding to the (potentially multiple) case expressions
     */
    public List<Node> getCaseOperands() {
        return caseExprs;
    }

    /**
     * Gets the node for the guard (the expression in the {@code when} clause). The guard is
     * evaluated after this node, only if the case labels match, so it is not an operand of this
     * node and its value is not available to a transfer function for this node. For a guard of type
     * {@code Boolean}, it is the node that unboxes the guard.
     *
     * @return the node for the guard, or null if the case has no guard
     */
    public @Nullable Node getGuard() {
        return guard;
    }

    /**
     * Sets the node for the guard (the expression in the {@code when} clause). The CFG builder
     * builds the guard after this node, as it is evaluated only if the case labels match.
     *
     * @param guard the node for the guard
     */
    public void setGuard(Node guard) {
        this.guard = guard;
    }

    @Override
    public CaseTree getTree() {
        return tree;
    }

    @Override
    public <R, P> R accept(NodeVisitor<R, P> visitor, P p) {
        return visitor.visitCase(this, p);
    }

    @Override
    public String toString() {
        return "case " + StringsPlume.join(", ", getCaseOperands()) + ":";
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof CaseNode)) {
            return false;
        }
        CaseNode other = (CaseNode) obj;
        return getSwitchOperand().equals(other.getSwitchOperand())
                && getCaseOperands().equals(other.getCaseOperands());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getSwitchOperand(), getCaseOperands());
    }

    @Override
    @SideEffectFree
    public Collection<Node> getOperands() {
        List<Node> caseOperands = getCaseOperands();
        ArrayList<Node> operands = new ArrayList<>(caseOperands.size() + 1);
        operands.add(getSwitchOperand());
        operands.addAll(caseOperands);
        return operands;
    }
}
