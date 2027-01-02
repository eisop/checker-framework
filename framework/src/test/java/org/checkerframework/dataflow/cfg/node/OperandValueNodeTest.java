package org.checkerframework.dataflow.cfg.node;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.tools.javac.api.BasicJavacTask;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;

import org.checkerframework.dataflow.analysis.AnalysisResult;
import org.checkerframework.dataflow.analysis.ForwardAnalysis;
import org.checkerframework.dataflow.analysis.ForwardAnalysisImpl;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.builder.CFGBuilder;
import org.checkerframework.dataflow.constantpropagation.Constant;
import org.checkerframework.dataflow.constantpropagation.ConstantPropagationStore;
import org.checkerframework.dataflow.constantpropagation.ConstantPropagationTransfer;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.framework.testutil.InMemoryJavac;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Tests {@link OperandValueNode}. */
public class OperandValueNodeTest {

    /**
     * The operand is evaluated once, and keeps its value when a later operand changes the variable.
     * {@link ConstantPropagationTransfer} has no code for an {@link OperandValueNode}.
     *
     * @throws IOException if javac cannot analyze the program
     */
    @Test
    public void operandIsEvaluatedOnceAndKeepsItsValue() throws IOException {
        ControlFlowGraph cfg = cfg("class C { void m(int x, int y) { x = 1; m(x, x = 2); } }");
        List<Constant> valuesAtCall = new ArrayList<>();
        ConstantPropagationTransfer transfer =
                new ConstantPropagationTransfer() {
                    @Override
                    public TransferResult<Constant, ConstantPropagationStore> visitMethodInvocation(
                            MethodInvocationNode n,
                            TransferInput<Constant, ConstantPropagationStore> p) {
                        valuesAtCall.add(p.getValueOfSubNode(n.getArgument(0)));
                        return super.visitMethodInvocation(n, p);
                    }
                };
        ForwardAnalysis<Constant, ConstantPropagationStore, ConstantPropagationTransfer> analysis =
                new ForwardAnalysisImpl<>(transfer);
        analysis.performAnalysis(cfg);
        AnalysisResult<Constant, ConstantPropagationStore> result = analysis.getResult();

        Node argument = onlyCall(cfg).getArgument(0);
        Assert.assertTrue(argument instanceof OperandValueNode);
        Assert.assertEquals(1, nodesWithTreeOf(argument, cfg));

        Assert.assertEquals(Collections.singletonList(new Constant(1)), valuesAtCall);
        Assert.assertEquals(new Constant(1), result.getValue(argument));
        Assert.assertEquals(new Constant(1), result.getValue(argument.getTree()));

        Assert.assertNull(argument.getBlock());
        Assert.assertNull(result.getStoreBefore(argument));
        Assert.assertNull(result.getStoreAfter(argument));

        Assert.assertTrue(JavaExpression.fromNode(argument) instanceof Unknown);
    }

    /**
     * An operand that no later operand changes is used directly.
     *
     * @throws IOException if javac cannot analyze the program
     */
    @Test
    public void unchangedOperandIsUsedDirectly() throws IOException {
        ControlFlowGraph cfg = cfg("class C { void m(int x, int y) { m(x, y = 2); } }");
        Assert.assertTrue(onlyCall(cfg).getArgument(0) instanceof LocalVariableNode);
    }

    /**
     * Returns the control flow graph of the only method of a class.
     *
     * @param code the source code of a class {@code C}
     * @return the control flow graph of its method
     * @throws IOException if javac cannot analyze the program
     */
    private static ControlFlowGraph cfg(String code) throws IOException {
        JavacTask task = InMemoryJavac.task("C", code);
        CompilationUnitTree root = task.parse().iterator().next();
        task.analyze();
        ClassTree classTree = (ClassTree) root.getTypeDecls().get(0);
        // Member 0 is the default constructor.
        MethodTree method = (MethodTree) classTree.getMembers().get(1);
        return CFGBuilder.build(
                root,
                method,
                classTree,
                JavacProcessingEnvironment.instance(((BasicJavacTask) task).getContext()));
    }

    /**
     * Returns the only method invocation in a control flow graph.
     *
     * @param cfg a control flow graph
     * @return the node for the method invocation
     */
    private static MethodInvocationNode onlyCall(ControlFlowGraph cfg) {
        MethodInvocationNode result = null;
        for (Node node : cfg.getAllNodes()) {
            if (node instanceof MethodInvocationNode) {
                Assert.assertNull(result);
                result = (MethodInvocationNode) node;
            }
        }
        Assert.assertNotNull(result);
        return result;
    }

    /**
     * Returns the number of nodes in a control flow graph that have the same tree as a node.
     *
     * @param node a node
     * @param cfg a control flow graph
     * @return the number of nodes in {@code cfg} that have the tree of {@code node}
     */
    @SuppressWarnings("interning:not.interned") // tree identity
    private static int nodesWithTreeOf(Node node, ControlFlowGraph cfg) {
        int result = 0;
        for (Node other : cfg.getAllNodes()) {
            if (other.getTree() == node.getTree()) {
                result++;
            }
        }
        return result;
    }
}
