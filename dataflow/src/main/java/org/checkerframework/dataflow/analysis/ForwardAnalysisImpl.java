package org.checkerframework.dataflow.analysis;

import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodTree;

import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.UnderlyingAST;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGLambda;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.block.Block;
import org.checkerframework.dataflow.cfg.block.ConditionalBlock;
import org.checkerframework.dataflow.cfg.block.ExceptionBlock;
import org.checkerframework.dataflow.cfg.block.RegularBlock;
import org.checkerframework.dataflow.cfg.block.SpecialBlock;
import org.checkerframework.dataflow.cfg.node.LocalVariableNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.OperandValueNode;
import org.checkerframework.dataflow.cfg.node.ReturnNode;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.Pair;
import org.plumelib.util.CollectionsPlume;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.type.TypeMirror;

/**
 * An implementation of a forward analysis to solve a org.checkerframework.dataflow problem given a
 * control flow graph and a forward transfer function.
 *
 * @param <V> the abstract value type to be tracked by the analysis
 * @param <S> the store type used in the analysis
 * @param <T> the transfer function type that is used to approximate run-time behavior
 */
public class ForwardAnalysisImpl<
                V extends AbstractValue<V>,
                S extends Store<S>,
                T extends ForwardTransferFunction<V, S>>
        extends AbstractAnalysis<V, S, T> implements ForwardAnalysis<V, S, T> {

    /**
     * Number of times each block has been analyzed since the last time widening was applied. Null
     * if maxCountBeforeWidening is -1, which implies widening isn't used for this analysis.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #initFields}.
     */
    protected @Nullable IdentityHashMap<Block, Integer> blockCount;

    /**
     * Number of times a block can be analyzed before widening. -1 implies that widening shouldn't
     * be used.
     */
    protected final int maxCountBeforeWidening;

    /**
     * Then stores before every basic block (assumed to be 'no information' if not present).
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #initFields}.
     */
    protected IdentityHashMap<Block, S> thenStores;

    /**
     * Else stores before every basic block (assumed to be 'no information' if not present).
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #initFields}.
     */
    protected IdentityHashMap<Block, S> elseStores;

    /**
     * The stores after every return statement.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #initFields}.
     */
    protected IdentityHashMap<ReturnNode, TransferResult<V, S>> storesAtReturnStatements;

    /**
     * For the control flow graph being analyzed, a map from each node to the nodes in the graph
     * that have it as a direct operand. Null until it is first needed.
     */
    private @Nullable IdentityHashMap<Node, List<Node>> consumers = null;

    /**
     * The nodes that a transfer function of a node in another block read while they had no value.
     * Null until the first such read.
     */
    private @Nullable Set<Node> nodesReadWithoutValue = null;

    /**
     * The nodes of the block being analyzed whose value changed after a transfer function could
     * have read it. Null until the first such change.
     */
    private @Nullable List<Node> changedNodes = null;

    /**
     * A map from a block on the worklist to nodes in it that have a transitive operand whose value
     * changed. When the block has been analyzed, {@link #addConsumerBlocksToWorklist} continues
     * from these nodes as from changed nodes. Null until it is first needed.
     */
    private @Nullable IdentityHashMap<Block, List<Node>> deferredConsumers = null;

    // `@code`, not `@link`, because dataflow module doesn't depend on framework module.
    /**
     * Construct an object that can perform a org.checkerframework.dataflow forward analysis over a
     * control flow graph. When using this constructor, the transfer function is set later by the
     * subclass, e.g., {@code org.checkerframework.framework.flow.CFAbstractAnalysis}.
     *
     * @param maxCountBeforeWidening number of times a block can be analyzed before widening
     */
    public ForwardAnalysisImpl(int maxCountBeforeWidening) {
        super(Direction.FORWARD);
        this.maxCountBeforeWidening = maxCountBeforeWidening;
        this.blockCount = maxCountBeforeWidening == -1 ? null : new IdentityHashMap<>();
        this.thenStores = new IdentityHashMap<>();
        this.elseStores = new IdentityHashMap<>();
        this.storesAtReturnStatements = new IdentityHashMap<>();
    }

    /**
     * Construct an object that can perform a org.checkerframework.dataflow forward analysis over a
     * control flow graph given a transfer function.
     *
     * @param transferFunction the transfer function
     */
    public ForwardAnalysisImpl(T transferFunction) {
        this(-1);
        this.transferFunction = transferFunction;
    }

    @Override
    public void performAnalysis(ControlFlowGraph cfg) {
        if (isRunning) {
            throw new BugInCF(
                    "ForwardAnalysisImpl::performAnalysis() shouldn't be called when the analysis"
                            + " is running.");
        }
        isRunning = true;

        try {
            init(cfg);
            while (!worklist.isEmpty()) {
                Block b = worklist.remove();
                performAnalysisBlock(b);
                addConsumerBlocksToWorklist(b);
            }
        } finally {
            assert isRunning;
            // In case performAnalysisBlock crashed, reset isRunning to false.
            isRunning = false;
        }
    }

    @Override
    public void performAnalysisBlock(Block b) {
        switch (b.getType()) {
            case REGULAR_BLOCK:
                {
                    RegularBlock rb = (RegularBlock) b;
                    // Apply transfer function to contents
                    TransferInput<V, S> inputBefore = getInputBefore(rb);
                    assert inputBefore != null : "@AssumeAssertion(nullness): invariant";
                    currentInput = inputBefore.copy();
                    Node lastNode = null;
                    boolean addToWorklistAgain = false;
                    for (Node n : rb.getNodes()) {
                        assert currentInput != null : "@AssumeAssertion(nullness): invariant";
                        TransferResult<V, S> transferResult = callTransferFunction(n, currentInput);
                        addToWorklistAgain |= updateNodeValues(n, transferResult);
                        currentInput = new TransferInput<>(n, this, transferResult);
                        lastNode = n;
                    }
                    assert currentInput != null : "@AssumeAssertion(nullness): invariant";
                    // Loop will run at least once, making transferResult non-null
                    // Propagate store to successors
                    Block succ = rb.getSuccessor();
                    assert succ != null
                            : "@AssumeAssertion(nullness): regular basic block without"
                                    + " non-exceptional successor unexpected";
                    propagateStoresTo(
                            succ, lastNode, currentInput, rb.getFlowRule(), addToWorklistAgain);
                    return;
                }
            case EXCEPTION_BLOCK:
                {
                    ExceptionBlock eb = (ExceptionBlock) b;
                    // Apply transfer function to content
                    TransferInput<V, S> inputBefore = getInputBefore(eb);
                    assert inputBefore != null : "@AssumeAssertion(nullness): invariant";
                    currentInput = inputBefore.copy();
                    Node node = eb.getNode();
                    TransferResult<V, S> transferResult = callTransferFunction(node, currentInput);
                    boolean addToWorklistAgain = updateNodeValues(node, transferResult);
                    // Propagate store to successor
                    Block succ = eb.getSuccessor();
                    if (succ != null) {
                        currentInput = new TransferInput<>(node, this, transferResult);
                        propagateStoresTo(
                                succ, node, currentInput, eb.getFlowRule(), addToWorklistAgain);
                    }
                    // Propagate store to exceptional successors
                    for (Map.Entry<TypeMirror, Set<Block>> e :
                            eb.getExceptionalSuccessors().entrySet()) {
                        TypeMirror cause = e.getKey();
                        if (isIgnoredExceptionType(cause)) {
                            continue;
                        }
                        S exceptionalStore = transferResult.getExceptionalStore(cause);
                        if (exceptionalStore != null) {
                            for (Block exceptionSucc : e.getValue()) {
                                addStoreBefore(
                                        exceptionSucc,
                                        node,
                                        exceptionalStore,
                                        Store.Kind.BOTH,
                                        addToWorklistAgain);
                            }
                        } else {
                            S regular = inputBefore.getRegularStore();
                            for (Block exceptionSucc : e.getValue()) {
                                addStoreBefore(
                                        exceptionSucc,
                                        node,
                                        regular.copy(),
                                        Store.Kind.BOTH,
                                        addToWorklistAgain);
                            }
                        }
                    }
                    return;
                }
            case CONDITIONAL_BLOCK:
                {
                    ConditionalBlock cb = (ConditionalBlock) b;
                    // Get store before
                    TransferInput<V, S> inputBefore = getInputBefore(cb);
                    assert inputBefore != null : "@AssumeAssertion(nullness): invariant";
                    TransferInput<V, S> input = inputBefore.copy();
                    // Propagate store to successor
                    Block thenSucc = cb.getThenSuccessor();
                    Block elseSucc = cb.getElseSuccessor();
                    propagateStoresTo(thenSucc, null, input, cb.getThenFlowRule(), false);
                    propagateStoresTo(elseSucc, null, input, cb.getElseFlowRule(), false);
                    return;
                }
            case SPECIAL_BLOCK:
                {
                    // Special basic blocks are empty and cannot throw exceptions,
                    // thus there is no need to perform any analysis.
                    SpecialBlock sb = (SpecialBlock) b;
                    Block succ = sb.getSuccessor();
                    if (succ != null) {
                        TransferInput<V, S> input = getInputBefore(b);
                        assert input != null : "@AssumeAssertion(nullness): invariant";
                        propagateStoresTo(succ, null, input, sb.getFlowRule(), false);
                    }
                    return;
                }
                // No default: if a new BlockType is added, EP's MissingCasesInEnumSwitch fires
                // and the build breaks under -Werror, forcing the developer to handle the new case.
        }
        throw new BugInCF("Unexpected block type: " + b.getType());
    }

    @Override
    public @Nullable TransferInput<V, S> getInput(Block b) {
        return getInputBefore(b);
    }

    @Override
    @SuppressWarnings("nullness:contracts.precondition.override.invalid") // implementation field
    @RequiresNonNull("cfg")
    public List<Pair<ReturnNode, @Nullable TransferResult<V, S>>> getReturnStatementStores() {
        return CollectionsPlume
                .<ReturnNode, Pair<ReturnNode, @Nullable TransferResult<V, S>>>mapList(
                        returnNode -> Pair.of(returnNode, storesAtReturnStatements.get(returnNode)),
                        cfg.getReturnNodes());
    }

    @Override
    public S runAnalysisFor(
            @FindDistinct Node node,
            Analysis.BeforeOrAfter preOrPost,
            TransferInput<V, S> blockTransferInput,
            IdentityHashMap<Node, V> nodeValues,
            @Nullable Map<TransferInput<V, S>, IdentityHashMap<Node, TransferResult<V, S>>>
                    analysisCaches) {
        Block block = node.getBlock();
        assert block != null : "@AssumeAssertion(nullness): invariant";
        Node oldCurrentNode = currentNode;
        TransferInput<V, S> oldCurrentInput = currentInput;

        if (isRunning) {
            assert currentInput != null : "@AssumeAssertion(nullness): invariant";
            return currentInput.getRegularStore();
        }
        setNodeValues(nodeValues);
        isRunning = true;
        try {
            // Prepare cache (after the isRunning check to avoid creating empty cache entries when
            // the analysis is already running)
            IdentityHashMap<Node, TransferResult<V, S>> cache;
            if (analysisCaches != null) {
                cache =
                        analysisCaches.computeIfAbsent(
                                blockTransferInput, __ -> new IdentityHashMap<>());
            } else {
                cache = null;
            }
            switch (block.getType()) {
                case REGULAR_BLOCK:
                    {
                        RegularBlock rb = (RegularBlock) block;
                        // Apply transfer function to contents until we found the node we are
                        // looking for.
                        TransferInput<V, S> store = blockTransferInput;
                        boolean copied = false;
                        TransferResult<V, S> transferResult;
                        for (Node n : rb.getNodes()) {
                            setCurrentNode(n);
                            if (n == node && preOrPost == Analysis.BeforeOrAfter.BEFORE) {
                                return store.getRegularStore();
                            }
                            TransferResult<V, S> cached = cache != null ? cache.get(n) : null;
                            if (cached != null) {
                                transferResult = cached;
                            } else {
                                if (!copied) {
                                    // Copy the store once per block to avoid changing other blocks'
                                    // transfer inputs.
                                    store = store.copy();
                                    copied = true;
                                }
                                // As in performAnalysisBlock, so that a query for the store
                                // before the node being processed, made from within its transfer
                                // function, sees this input rather than the input left behind by
                                // the last analysis.
                                currentInput = store;
                                transferResult = callTransferFunction(n, store);
                                if (cache != null) {
                                    cache.put(n, transferResult);
                                }
                            }
                            if (n == node) {
                                return transferResult.getRegularStore();
                            }
                            store = new TransferInput<>(n, this, transferResult);
                        }
                        throw new BugInCF("node %s is not in node.getBlock()=%s", node, block);
                    }
                case EXCEPTION_BLOCK:
                    {
                        ExceptionBlock eb = (ExceptionBlock) block;
                        // Apply the transfer function to content
                        if (eb.getNode() != node) {
                            throw new BugInCF(
                                    "Node should be equal to eb.getNode(). But get: node: "
                                            + node
                                            + "\teb.getNode(): "
                                            + eb.getNode());
                        }
                        if (preOrPost == Analysis.BeforeOrAfter.BEFORE) {
                            return blockTransferInput.getRegularStore();
                        }
                        setCurrentNode(node);
                        TransferResult<V, S> transferResult;
                        TransferResult<V, S> cached = cache != null ? cache.get(node) : null;
                        if (cached != null) {
                            transferResult = cached;
                        } else {
                            // Copy the store to avoid changing other blocks' transfer inputs in
                            // {@link #inputs}.
                            currentInput = blockTransferInput.copy();
                            transferResult = callTransferFunction(node, currentInput);
                            if (cache != null) {
                                cache.put(node, transferResult);
                            }
                        }
                        return transferResult.getRegularStore();
                    }
                default:
                    // Only regular blocks and exceptional blocks can hold nodes.
                    throw new BugInCF("Unexpected block type: " + block.getType());
            }
        } finally {
            setCurrentNode(oldCurrentNode);
            currentInput = oldCurrentInput;
            isRunning = false;
        }
    }

    @Override
    protected void initFields(ControlFlowGraph cfg) {
        thenStores = new IdentityHashMap<>();
        elseStores = new IdentityHashMap<>();
        if (blockCount != null) {
            blockCount = new IdentityHashMap<>();
        }
        storesAtReturnStatements = new IdentityHashMap<>();
        consumers = null;
        nodesReadWithoutValue = null;
        changedNodes = null;
        deferredConsumers = null;
        super.initFields(cfg);
    }

    /**
     * {@inheritDoc}
     *
     * <p>This also records a read of a node in another block than the current node that has no
     * value, so that {@link #postNodeValueChange} knows that a transfer function read the node.
     */
    @Override
    public @Nullable V getValue(Node n) {
        V value = super.getValue(n);
        Node current = currentNode;
        if (value == null && isRunning && current != null) {
            n = OperandValueNode.withoutOperandValue(n);
            Block block = n.getBlock();
            @SuppressWarnings("interning:not.interned") // Looking for the exact block.
            boolean isOtherBlock = block != current.getBlock();
            if (block != null && isOtherBlock && !nodeValues.containsKey(n)) {
                Set<Node> nodesReadWithoutValue = this.nodesReadWithoutValue;
                if (nodesReadWithoutValue == null) {
                    nodesReadWithoutValue = Collections.newSetFromMap(new IdentityHashMap<>());
                    this.nodesReadWithoutValue = nodesReadWithoutValue;
                }
                nodesReadWithoutValue.add(n);
            }
        }
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>If a transfer function of a node in another block could have read {@code node}, that is,
     * if {@code node} had a value or {@link #getValue(Node)} recorded a read without one, this
     * remembers {@code node} for {@link #addConsumerBlocksToWorklist}. Otherwise, the change does
     * not make a value stale. In particular, the first value of a node does not, unless a node in
     * another block read it before: a node in the same block as {@code node} comes after its
     * operands, so its block analyzes it again after {@code node}.
     */
    @Override
    protected void postNodeValueChange(Node node, @Nullable V oldValue) {
        Set<Node> nodesReadWithoutValue = this.nodesReadWithoutValue;
        if (oldValue != null
                || (nodesReadWithoutValue != null && nodesReadWithoutValue.contains(node))) {
            List<Node> changedNodes = this.changedNodes;
            if (changedNodes == null) {
                changedNodes = new ArrayList<>();
                this.changedNodes = changedNodes;
            }
            changedNodes.add(node);
        }
    }

    /**
     * Adds to the worklist the blocks of the nodes in other blocks than {@code block} that a node
     * in {@link #changedNodes} is a transitive operand of, if those blocks already have an input.
     * Also does so for the nodes of {@code block} in {@link #deferredConsumers}. A block without an
     * input has not been analyzed yet, and it will be when it gets one.
     *
     * <p>The transfer function of such a node can read the value of a changed node, but the input
     * of its block can be unchanged although the value changed: for example, when a method
     * invocation between them removes a refinement of a field that the changed node reads, in every
     * pass over a loop. Transitive operands are needed, not only direct ones: a checker can compute
     * the value of a node from the full types of its subexpressions, but a value need not represent
     * all of a type, such as its type arguments. So the value of a node can depend on a change of a
     * transitive operand although the values of the nodes between them do not change. The nodes in
     * {@code block} need not be added: they come after their operands in the block, so they were
     * analyzed after the change.
     *
     * <p>This follows {@link #consumers} from the changed nodes through nodes in {@code block},
     * nodes in no block, and nodes in blocks without an input. At a node in another block with an
     * input, it adds the block to the worklist and records the node in {@link #deferredConsumers},
     * so that the nodes after it are followed once its block has been analyzed with its new operand
     * values. Each node is visited at most once here, so this takes time proportional to the nodes
     * and edges visited, which are mostly those of {@code block} and the edges that leave it.
     *
     * @param block the block that was just analyzed
     */
    private void addConsumerBlocksToWorklist(Block block) {
        List<Node> changedNodes = this.changedNodes;
        IdentityHashMap<Block, List<Node>> deferredConsumers = this.deferredConsumers;
        List<Node> deferred = deferredConsumers == null ? null : deferredConsumers.remove(block);
        if ((changedNodes == null || changedNodes.isEmpty()) && deferred == null) {
            return;
        }
        if (cfg == null) {
            throw new BugInCF("No control flow graph while analyzing " + block);
        }
        IdentityHashMap<Node, List<Node>> consumers = this.consumers;
        if (consumers == null) {
            consumers = computeConsumers(cfg);
            this.consumers = consumers;
        }
        ArrayDeque<Node> toVisit = new ArrayDeque<>();
        if (changedNodes != null) {
            for (Node changed : changedNodes) {
                addConsumers(consumers, changed, toVisit);
            }
            changedNodes.clear();
        }
        if (deferred != null) {
            for (Node node : deferred) {
                addConsumers(consumers, node, toVisit);
            }
        }
        Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!toVisit.isEmpty()) {
            Node consumer = toVisit.removeFirst();
            if (!visited.add(consumer)) {
                continue;
            }
            Block consumerBlock = consumer.getBlock();
            @SuppressWarnings("interning:not.interned") // Looking for the exact block.
            boolean isOtherBlock = consumerBlock != block;
            if (isOtherBlock && consumerBlock != null && getInputBefore(consumerBlock) != null) {
                addToWorklist(consumerBlock);
                if (deferredConsumers == null) {
                    deferredConsumers = new IdentityHashMap<>();
                    this.deferredConsumers = deferredConsumers;
                }
                deferredConsumers
                        .computeIfAbsent(consumerBlock, k -> new ArrayList<>())
                        .add(consumer);
                continue;
            }
            addConsumers(consumers, consumer, toVisit);
        }
    }

    /**
     * Adds the nodes that have {@code node} as a direct operand to {@code toVisit}.
     *
     * @param consumers a map from each node to the nodes that have it as a direct operand
     * @param node a node
     * @param toVisit the nodes to visit
     */
    private static void addConsumers(
            IdentityHashMap<Node, List<Node>> consumers, Node node, ArrayDeque<Node> toVisit) {
        List<Node> direct = consumers.get(node);
        if (direct != null) {
            toVisit.addAll(direct);
        }
    }

    /**
     * Returns a map from each node of {@code cfg}, and each transitive operand of one, to the nodes
     * that have it as a direct operand. A transitive operand need not be in a block of {@code cfg},
     * but {@link #getValue(Node)} can read a node through it.
     *
     * <p>This takes time and space proportional to the number of nodes and operand edges.
     *
     * @param cfg a control flow graph
     * @return a map from each node to the nodes that have it as a direct operand
     */
    private static IdentityHashMap<Node, List<Node>> computeConsumers(ControlFlowGraph cfg) {
        IdentityHashMap<Node, List<Node>> result = new IdentityHashMap<>();
        Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Node> toVisit = new ArrayDeque<>();
        for (Block block : cfg.getAllBlocks()) {
            for (Node n : block.getNodes()) {
                if (seen.add(n)) {
                    toVisit.add(n);
                }
            }
        }
        while (!toVisit.isEmpty()) {
            Node n = toVisit.removeFirst();
            for (Node operand : n.getOperands()) {
                result.computeIfAbsent(operand, k -> new ArrayList<>(1)).add(n);
                if (seen.add(operand)) {
                    toVisit.add(operand);
                }
            }
        }
        return result;
    }

    @Override
    @RequiresNonNull("cfg")
    protected void initInitialInputs() {
        worklist.process(cfg);
        Block entry = cfg.getEntryBlock();
        worklist.add(entry);
        UnderlyingAST underlyingAST = cfg.getUnderlyingAST();
        List<LocalVariableNode> parameters = getParameters(underlyingAST);
        assert transferFunction != null : "@AssumeAssertion(nullness): invariant";
        S initialStore;
        try {
            initialStore = transferFunction.initialStore(underlyingAST, parameters);
        } catch (Exception e) {
            throw new BugInCF(
                    "Problem with initial store for "
                            + underlyingAST
                            + ", parameters="
                            + parameters,
                    e);
        }
        thenStores.put(entry, initialStore);
        elseStores.put(entry, initialStore);
        inputs.put(entry, new TransferInput<>(null, this, initialStore));
    }

    /**
     * Returns the formal parameters for a method.
     *
     * @param underlyingAST the AST for the method
     * @return the formal parameters for the method
     */
    @SideEffectFree
    private List<LocalVariableNode> getParameters(UnderlyingAST underlyingAST) {
        switch (underlyingAST.getKind()) {
            case METHOD:
                MethodTree tree = ((CFGMethod) underlyingAST).getMethod();
                // TODO: document that LocalVariableNode has no block that it belongs to
                return CollectionsPlume.mapList(LocalVariableNode::new, tree.getParameters());
            case LAMBDA:
                LambdaExpressionTree lambda = ((CFGLambda) underlyingAST).getLambdaTree();
                // TODO: document that LocalVariableNode has no block that it belongs to
                return CollectionsPlume.mapList(LocalVariableNode::new, lambda.getParameters());
            default:
                return Collections.emptyList();
        }
    }

    @Override
    protected TransferResult<V, S> callTransferFunction(Node node, TransferInput<V, S> input) {
        TransferResult<V, S> transferResult = super.callTransferFunction(node, input);

        if (node instanceof ReturnNode) {
            // Save a copy of the store to later check if some property holds at a given return
            // statement.
            storesAtReturnStatements.put((ReturnNode) node, transferResult);
        }
        return transferResult;
    }

    @Override
    protected void propagateStoresTo(
            Block succ,
            @Nullable Node node,
            TransferInput<V, S> currentInput,
            Store.FlowRule flowRule,
            boolean addToWorklistAgain) {
        switch (flowRule) {
            case EACH_TO_EACH:
                if (currentInput.containsTwoStores()) {
                    addStoreBefore(
                            succ,
                            node,
                            currentInput.getThenStore(),
                            Store.Kind.THEN,
                            addToWorklistAgain);
                    addStoreBefore(
                            succ,
                            node,
                            currentInput.getElseStore(),
                            Store.Kind.ELSE,
                            addToWorklistAgain);
                } else {
                    addStoreBefore(
                            succ,
                            node,
                            currentInput.getRegularStore(),
                            Store.Kind.BOTH,
                            addToWorklistAgain);
                }
                break;
            case THEN_TO_BOTH:
                addStoreBefore(
                        succ,
                        node,
                        currentInput.getThenStore(),
                        Store.Kind.BOTH,
                        addToWorklistAgain);
                break;
            case ELSE_TO_BOTH:
                addStoreBefore(
                        succ,
                        node,
                        currentInput.getElseStore(),
                        Store.Kind.BOTH,
                        addToWorklistAgain);
                break;
            case THEN_TO_THEN:
                addStoreBefore(
                        succ,
                        node,
                        currentInput.getThenStore(),
                        Store.Kind.THEN,
                        addToWorklistAgain);
                break;
            case ELSE_TO_ELSE:
                addStoreBefore(
                        succ,
                        node,
                        currentInput.getElseStore(),
                        Store.Kind.ELSE,
                        addToWorklistAgain);
                break;
        }
    }

    /**
     * Add a store before the basic block {@code b} by merging with the existing stores for that
     * location.
     *
     * @param b a basic block
     * @param node the node of the basic block {@code b}
     * @param s the store being added
     * @param kind the kind of store {@code s}
     * @param addBlockToWorklist true if the basic block {@code b} should be added back to {@code
     *     Worklist}
     */
    protected void addStoreBefore(
            Block b, @Nullable Node node, S s, Store.Kind kind, boolean addBlockToWorklist) {
        boolean shouldWiden = false;
        if (blockCount != null) {
            Integer count = blockCount.getOrDefault(b, 0);
            shouldWiden = count >= maxCountBeforeWidening;
            if (shouldWiden) {
                blockCount.put(b, 0);
            } else {
                blockCount.put(b, count + 1);
            }
        }
        switch (kind) {
            case THEN:
                {
                    // Update the then store.
                    S thenStore = getStoreBefore(b, Store.Kind.THEN);
                    S newThenStore = mergeStores(s, thenStore, shouldWiden);
                    if (!newThenStore.equals(thenStore)) {
                        thenStores.put(b, newThenStore);
                        S elseStore = getStoreBefore(b, Store.Kind.ELSE);
                        if (elseStore != null) {
                            inputs.put(b, new TransferInput<>(node, this, newThenStore, elseStore));
                            addBlockToWorklist = true;
                        }
                    }
                    break;
                }
            case ELSE:
                {
                    // Update the else store.
                    S elseStore = getStoreBefore(b, Store.Kind.ELSE);
                    S newElseStore = mergeStores(s, elseStore, shouldWiden);
                    if (!newElseStore.equals(elseStore)) {
                        elseStores.put(b, newElseStore);
                        S thenStore = getStoreBefore(b, Store.Kind.THEN);
                        if (thenStore != null) {
                            inputs.put(b, new TransferInput<>(node, this, thenStore, newElseStore));
                            addBlockToWorklist = true;
                        }
                    }
                    break;
                }
            case BOTH:
                S thenStore = getStoreBefore(b, Store.Kind.THEN);
                S elseStore = getStoreBefore(b, Store.Kind.ELSE);
                @SuppressWarnings("interning:not.interned")
                boolean sameStore = (thenStore == elseStore);
                if (sameStore) {
                    // Currently there is only one regular store
                    S newStore = mergeStores(s, thenStore, shouldWiden);
                    if (!newStore.equals(thenStore)) {
                        thenStores.put(b, newStore);
                        elseStores.put(b, newStore);
                        inputs.put(b, new TransferInput<>(node, this, newStore));
                        addBlockToWorklist = true;
                    }
                } else {
                    boolean storeChanged = false;
                    S newThenStore = mergeStores(s, thenStore, shouldWiden);
                    if (!newThenStore.equals(thenStore)) {
                        thenStores.put(b, newThenStore);
                        storeChanged = true;
                    }
                    S newElseStore = mergeStores(s, elseStore, shouldWiden);
                    if (!newElseStore.equals(elseStore)) {
                        elseStores.put(b, newElseStore);
                        storeChanged = true;
                    }
                    if (storeChanged) {
                        inputs.put(b, new TransferInput<>(node, this, newThenStore, newElseStore));
                        addBlockToWorklist = true;
                    }
                }
        }
        if (addBlockToWorklist) {
            addToWorklist(b);
        }
    }

    /**
     * Merge two stores, possibly widening the result.
     *
     * @param newStore the new Store
     * @param previousStore the previous Store
     * @param shouldWiden should widen or not
     * @return the merged Store
     */
    private S mergeStores(S newStore, @Nullable S previousStore, boolean shouldWiden) {
        if (previousStore == null) {
            return newStore;
        } else if (shouldWiden) {
            return newStore.widenedUpperBound(previousStore);
        } else {
            return newStore.leastUpperBound(previousStore);
        }
    }

    /**
     * Returns the store corresponding to the location right before the basic block {@code b}.
     *
     * @param b a block
     * @param kind the kind of store which will be returned
     * @return the store corresponding to the location right before the basic block {@code b}
     */
    protected @Nullable S getStoreBefore(Block b, Store.Kind kind) {
        switch (kind) {
            case THEN:
                return thenStores.get(b);
            case ELSE:
                return elseStores.get(b);
            default:
                throw new BugInCF("Unexpected Store.Kind: " + kind);
        }
    }

    /**
     * Returns the transfer input corresponding to the location right before the basic block {@code
     * b}.
     *
     * @param b a block
     * @return the transfer input corresponding to the location right before the basic block {@code
     *     b}
     */
    protected @Nullable TransferInput<V, S> getInputBefore(Block b) {
        return inputs.get(b);
    }
}
