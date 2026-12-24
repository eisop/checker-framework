package operandrevisit;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.ForwardAnalysisImpl;
import org.checkerframework.dataflow.analysis.ForwardTransferFunction;
import org.checkerframework.dataflow.analysis.RegularTransferResult;
import org.checkerframework.dataflow.analysis.Store;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.UnderlyingAST;
import org.checkerframework.dataflow.cfg.node.AbstractNodeVisitor;
import org.checkerframework.dataflow.cfg.node.LocalVariableNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.visualize.CFGVisualizeLauncher;
import org.checkerframework.dataflow.cfg.visualize.CFGVisualizer;
import org.checkerframework.dataflow.constantpropagation.Constant;
import org.checkerframework.dataflow.expression.JavaExpression;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/**
 * Used in the operandRevisitTest Gradle task to test that the forward analysis analyzes a node
 * again when the value of an operand in another block changes from none to a value, also when the
 * input of the node's block does not change.
 *
 * <p>The store is one boolean, initially false. In {@code consume(x, c ? 1 : 2)}, {@code x} has no
 * value if the store before it is false and top otherwise, and it makes the store false. {@code
 * consume(...)}, which is in another block because of the conditional expression, is 0 if {@code x}
 * has no value and top otherwise, and it makes the store true. In the second pass over the loop,
 * {@code x} gets a value, but the input of the block of {@code consume(...)} stays false, so only
 * the change of {@code x} makes the analysis visit that block again.
 *
 * <p>The same analysis analyzes {@code test1} and {@code test2}, so state from the first control
 * flow graph must not affect the second.
 */
public class OperandRevisit {

    /** Do not instantiate. */
    private OperandRevisit() {
        throw new Error("Do not instantiate");
    }

    /**
     * The main method expects to be run in the dataflow/tests/operand-revisit directory.
     *
     * @param args not used
     */
    public static void main(String[] args) {
        ForwardAnalysisImpl<Constant, FlagStore, FlagTransfer> analysis =
                new ForwardAnalysisImpl<>(new FlagTransfer());
        try (Writer out = Files.newBufferedWriter(Paths.get("Out.txt"), StandardCharsets.UTF_8)) {
            for (String method : new String[] {"test1", "test2"}) {
                ControlFlowGraph cfg =
                        CFGVisualizeLauncher.generateMethodCFG("Test.java", method, "Test", null);
                analysis.performAnalysis(cfg);
                Constant x = null;
                Constant consume = null;
                for (Node n : cfg.getAllNodes()) {
                    if (n instanceof LocalVariableNode
                            && ((LocalVariableNode) n).getName().equals("x")) {
                        x = analysis.getValue(n);
                    } else if (n instanceof MethodInvocationNode) {
                        consume = analysis.getValue(n);
                    }
                }
                out.write(method + ": x = " + x + ", consume(...) = " + consume + "\n");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A store that holds one boolean. */
    static class FlagStore implements Store<FlagStore> {
        /** The boolean. */
        final boolean flag;

        /**
         * Creates a store.
         *
         * @param flag the boolean
         */
        FlagStore(boolean flag) {
            this.flag = flag;
        }

        @Override
        public FlagStore copy() {
            return this;
        }

        @Override
        public FlagStore leastUpperBound(FlagStore other) {
            return new FlagStore(flag || other.flag);
        }

        @Override
        public FlagStore widenedUpperBound(FlagStore previous) {
            return leastUpperBound(previous);
        }

        @Override
        public boolean canAlias(JavaExpression a, JavaExpression b) {
            return true;
        }

        @Override
        public String visualize(CFGVisualizer<?, FlagStore, ?> viz) {
            return toString();
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof FlagStore && ((FlagStore) o).flag == flag;
        }

        @Override
        public int hashCode() {
            return Boolean.hashCode(flag);
        }

        @Override
        public String toString() {
            return "FlagStore(" + flag + ")";
        }
    }

    /** The transfer function described in the documentation of {@link OperandRevisit}. */
    static class FlagTransfer
            extends AbstractNodeVisitor<
                    TransferResult<Constant, FlagStore>, TransferInput<Constant, FlagStore>>
            implements ForwardTransferFunction<Constant, FlagStore> {

        @Override
        public FlagStore initialStore(
                UnderlyingAST underlyingAST, List<LocalVariableNode> parameters) {
            return new FlagStore(false);
        }

        @Override
        public TransferResult<Constant, FlagStore> visitNode(
                Node n, TransferInput<Constant, FlagStore> in) {
            return new RegularTransferResult<>(null, in.getRegularStore());
        }

        @Override
        public TransferResult<Constant, FlagStore> visitLocalVariable(
                LocalVariableNode n, TransferInput<Constant, FlagStore> in) {
            if (!n.getName().equals("x")) {
                return visitNode(n, in);
            }
            Constant value = in.getRegularStore().flag ? new Constant(Constant.Type.TOP) : null;
            return new RegularTransferResult<>(value, new FlagStore(false));
        }

        @Override
        public TransferResult<Constant, FlagStore> visitMethodInvocation(
                MethodInvocationNode n, TransferInput<Constant, FlagStore> in) {
            Constant x = in.getValueOfSubNode(n.getArgument(0));
            Constant value = x == null ? new Constant(0) : new Constant(Constant.Type.TOP);
            return new RegularTransferResult<>(value, new FlagStore(true));
        }
    }
}
