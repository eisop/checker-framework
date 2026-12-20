package org.checkerframework.framework.flow;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.dataflow.analysis.ForwardAnalysisImpl;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.block.Block;
import org.checkerframework.dataflow.cfg.node.AssignmentNode;
import org.checkerframework.dataflow.cfg.node.LocalVariableNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.VariableDeclarationNode;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.TypeHierarchy;
import org.checkerframework.framework.util.dependenttypes.DependentTypesHelper;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Types;

/**
 * {@link CFAbstractAnalysis} is an extensible org.checkerframework.dataflow analysis for the
 * Checker Framework that tracks the annotations using a flow-sensitive analysis. It uses an {@link
 * AnnotatedTypeFactory} to provide checker-specific logic how to combine types (e.g., what is the
 * type of a string concatenation, given the types of the two operands) and as an abstraction
 * function (e.g., determine the annotations on literals).
 *
 * <p>The purpose of this class is twofold: Firstly, it serves as factory for abstract values,
 * stores and the transfer function. Furthermore, it makes it easy for the transfer function and the
 * stores to access the {@link AnnotatedTypeFactory}, the qualifier hierarchy, etc.
 */
public abstract class CFAbstractAnalysis<
                V extends CFAbstractValue<V>,
                S extends CFAbstractStore<V, S>,
                T extends CFAbstractTransfer<V, S, T>>
        extends ForwardAnalysisImpl<V, S, T> {
    /** The qualifier hierarchy for which to track annotations. */
    protected final QualifierHierarchy qualHierarchy;

    /** The type hierarchy. */
    protected final TypeHierarchy typeHierarchy;

    /**
     * The dependent type helper used to standardize both annotations belonging to the type
     * hierarchy, and contract expressions.
     */
    protected final DependentTypesHelper dependentTypesHelper;

    /** A type factory that can provide static type annotations for AST Trees. */
    protected final GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>>
            atypeFactory;

    /** A checker that contains command-line arguments and other information. */
    protected final SourceChecker checker;

    /**
     * A triple of field, value corresponding to the annotations on its declared type, value of its
     * initializer. The value of the initializer is {@code null} if the field does not have one.
     *
     * @param <V> type of value
     */
    public static class FieldInitialValue<V extends CFAbstractValue<V>> {

        /** A field access that corresponds to the declaration of a field. */
        public final FieldAccess fieldDecl;

        /** The value corresponding to the annotations on the declared type of the field. */
        public final V declared;

        /** The value of the initializer of the field, or null if no initializer exists. */
        public final @Nullable V initializer;

        /**
         * Creates a new FieldInitialValue.
         *
         * @param fieldDecl a field access that corresponds to the declaration of a field
         * @param declared value corresponding to the annotations on the declared type of {@code
         *     field}
         * @param initializer value of the initializer of {@code field}, or null if no initializer
         *     exists
         */
        public FieldInitialValue(FieldAccess fieldDecl, V declared, @Nullable V initializer) {
            this.fieldDecl = fieldDecl;
            this.declared = declared;
            this.initializer = initializer;
        }
    }

    /** Initial abstract types for fields. */
    protected final List<FieldInitialValue<V>> fieldValues;

    /** The associated processing environment. */
    protected final ProcessingEnvironment env;

    /** Instance of the types utility. */
    protected final Types types;

    /**
     * Create a CFAbstractAnalysis.
     *
     * @param checker a checker that contains command-line arguments and other information
     * @param factory an annotated type factory to introduce type and dataflow rules
     * @param maxCountBeforeWidening number of times a block can be analyzed before widening
     */
    @SuppressWarnings("this-escape")
    protected CFAbstractAnalysis(
            BaseTypeChecker checker,
            GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>> factory,
            int maxCountBeforeWidening) {
        super(maxCountBeforeWidening);
        env = checker.getProcessingEnvironment();
        types = env.getTypeUtils();
        qualHierarchy = factory.getQualifierHierarchy();
        typeHierarchy = factory.getTypeHierarchy();
        dependentTypesHelper = factory.getDependentTypesHelper();
        this.atypeFactory = factory;
        this.checker = checker;
        this.transferFunction = createTransferFunction();
        this.fieldValues = new ArrayList<>();
    }

    /**
     * Create a CFAbstractAnalysis.
     *
     * @param checker a checker that contains command-line arguments and other information
     * @param factory an annotated type factory to introduce type and dataflow rules
     */
    protected CFAbstractAnalysis(
            BaseTypeChecker checker,
            GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>> factory) {
        this(checker, factory, factory.getQualifierHierarchy().numberOfIterationsBeforeWidening());
    }

    /**
     * Analyze the given control flow graph.
     *
     * @param cfg control flow graph to analyze
     * @param fieldValues initial values of the fields
     */
    public void performAnalysis(ControlFlowGraph cfg, List<FieldInitialValue<V>> fieldValues) {
        this.fieldValues.clear();
        this.fieldValues.addAll(fieldValues);
        super.performAnalysis(cfg);
    }

    /**
     * A list of initial abstract values for the fields.
     *
     * @return a list of initial abstract values for the fields
     */
    public List<FieldInitialValue<V>> getFieldInitialValues() {
        return fieldValues;
    }

    /**
     * Returns the transfer function to be used by the analysis.
     *
     * @return the transfer function to be used by the analysis
     */
    public T createTransferFunction() {
        return atypeFactory.createFlowTransferFunction(this);
    }

    /**
     * Returns an empty store of the appropriate type.
     *
     * @return an empty store of the appropriate type
     */
    public abstract S createEmptyStore(boolean sequentialSemantics);

    /**
     * Returns an identical copy of the store {@code s}.
     *
     * @return an identical copy of the store {@code s}
     */
    public abstract S createCopiedStore(S s);

    /**
     * Creates an abstract value from the annotated type mirror. The value contains the set of
     * primary annotations on the type, unless the type is an AnnotatedWildcardType. For an
     * AnnotatedWildcardType, the annotations in the created value are the primary annotations on
     * the extends bound. See {@link CFAbstractValue} for an explanation.
     *
     * @param type the type to convert into an abstract value
     * @return an abstract value containing the given annotated {@code type}
     */
    public @Nullable V createAbstractValue(AnnotatedTypeMirror type) {
        AnnotationMirrorSet annos;
        if (type.getKind() == TypeKind.WILDCARD) {
            annos = ((AnnotatedWildcardType) type).getExtendsBound().getAnnotations();
        } else if (TypesUtils.isCapturedTypeVariable(type.getUnderlyingType())) {
            annos = ((AnnotatedTypeVariable) type).getUpperBound().getAnnotations();
        } else {
            annos = type.getAnnotations();
        }
        return createAbstractValue(annos, type.getUnderlyingType());
    }

    /**
     * Returns an abstract value containing the given {@code annotations} and {@code
     * underlyingType}. Returns null if the annotation set has missing annotations.
     *
     * @param annotations the annotations for the result annotated type
     * @param underlyingType the unannotated type for the result annotated type
     * @return an abstract value containing the given {@code annotations} and {@code underlyingType}
     */
    public abstract @Nullable V createAbstractValue(
            AnnotationMirrorSet annotations, TypeMirror underlyingType);

    // This cannot be inlined into `createAbstractValue()`, because the Java type system forbids it.
    /**
     * Default implementation for {@link #createAbstractValue(AnnotationMirrorSet, TypeMirror)}.
     *
     * @param analysis the analysis
     * @param annotations the annotations for the result annotated type
     * @param underlyingType the unannotated type for the result annotated type
     * @return an abstract value containing the given {@code annotations} and {@code underlyingType}
     */
    public final @Nullable CFValue defaultCreateAbstractValue(
            CFAbstractAnalysis<CFValue, ?, ?> analysis,
            AnnotationMirrorSet annotations,
            TypeMirror underlyingType) {
        if (!CFAbstractValue.validateSet(annotations, underlyingType, atypeFactory)) {
            return null;
        }
        return new CFValue(analysis, annotations, underlyingType);
    }

    /**
     * Returns the type hierarchy.
     *
     * @return the type hierarchy
     */
    public TypeHierarchy getTypeHierarchy() {
        return typeHierarchy;
    }

    public GenericAnnotatedTypeFactory<V, S, T, ? extends CFAbstractAnalysis<V, S, T>>
            getTypeFactory() {
        return atypeFactory;
    }

    /**
     * For the control flow graph being analyzed, a map from each local variable to the blocks of
     * the nodes that read it; see {@link #computeBlocksReadingVariable}. It is computed when the
     * type of the initializer of a variable declared using {@code var} first changes, which is
     * rare, and reset for each control flow graph; null until then.
     */
    private @Nullable IdentityHashMap<VariableElement, Set<Block>> blocksReadingVariable = null;

    @Override
    protected void initFields(ControlFlowGraph cfg) {
        blocksReadingVariable = null;
        // A change recorded outside updateNodeValues, as while the analysis of a block is re-run
        // to compute a store, does not concern this control flow graph.
        atypeFactory.getAndClearVarWithChangedInitializerType();
        super.initFields(cfg);
    }

    /**
     * {@inheritDoc}
     *
     * <p>If {@code node} is the initializer of a variable declared using {@code var} whose type
     * changed, also adds the blocks that read the variable to the worklist; see {@link
     * GenericAnnotatedTypeFactory#getAndClearVarWithChangedInitializerType()}. The type of such a
     * use, and of the expressions that contain it, is computed from the type of the initializer,
     * but the value of the initializer and the store keep only its primary annotations, so they can
     * be unchanged although its type arguments changed. Only a block that already has an input is
     * added: a block without one has not been reached yet, and will be visited with the new type
     * when it is, or is reachable only through an ignored exception. Adding a block to the worklist
     * does not change its input. An added block can contain the node of an initializer, also that
     * of {@code node}, which is then visited again; its type changes again only if the annotations
     * of a type that it is computed from changed, so the analysis still terminates.
     */
    @Override
    protected boolean updateNodeValues(Node node, TransferResult<V, S> transferResult) {
        boolean changed = super.updateNodeValues(node, transferResult);
        VariableElement var = atypeFactory.getAndClearVarWithChangedInitializerType();
        if (var != null && cfg != null) {
            if (blocksReadingVariable == null) {
                blocksReadingVariable = computeBlocksReadingVariable(cfg);
            }
            for (Block block : blocksReadingVariable.getOrDefault(var, Collections.emptySet())) {
                if (getInputBefore(block) != null) {
                    addToWorklist(block);
                }
            }
        }
        return changed;
    }

    /**
     * Returns a map from each local variable read in {@code cfg} to the blocks of the nodes that
     * read it, directly or through an operand, which may be in another block.
     *
     * <p>A node that reads an artificial variable also reads the variables read by the expressions
     * assigned to that variable. The control flow graph uses an artificial variable for the result
     * of a {@code switch} expression and for the iterator or the array of an enhanced {@code for}
     * loop; the type of a node that reads it is computed from the trees of those expressions.
     *
     * @param cfg a control flow graph
     * @return a map from each local variable read in {@code cfg} to the blocks that read it
     */
    private static IdentityHashMap<VariableElement, Set<Block>> computeBlocksReadingVariable(
            ControlFlowGraph cfg) {
        IdentityHashMap<VariableElement, Set<Block>> result = new IdentityHashMap<>();
        Set<VariableElement> artificialVariables =
                Collections.newSetFromMap(new IdentityHashMap<>());
        // For each read of a variable in an expression assigned to a local variable, the assigned
        // variable and the variable read, at the same index.
        List<VariableElement> assignedVariables = new ArrayList<>();
        List<VariableElement> variablesReadByAssigned = new ArrayList<>();
        for (Block block : cfg.getAllBlocks()) {
            for (Node n : block.getNodes()) {
                if (n instanceof VariableDeclarationNode && !n.getInSource()) {
                    artificialVariables.add(
                            TreeUtils.elementFromDeclaration(
                                    ((VariableDeclarationNode) n).getTree()));
                }
                VariableElement assigned = null;
                if (n instanceof AssignmentNode) {
                    Node target = ((AssignmentNode) n).getTarget();
                    if (target instanceof LocalVariableNode) {
                        assigned = ((LocalVariableNode) target).getElement();
                    }
                }
                List<Node> nodes = new ArrayList<>(n.getTransitiveOperands());
                nodes.add(n);
                for (Node operand : nodes) {
                    if (operand instanceof LocalVariableNode && !operand.isLValue()) {
                        VariableElement read = ((LocalVariableNode) operand).getElement();
                        result.computeIfAbsent(
                                        read,
                                        k -> Collections.newSetFromMap(new IdentityHashMap<>()))
                                .add(block);
                        if (assigned != null) {
                            assignedVariables.add(assigned);
                            variablesReadByAssigned.add(read);
                        }
                    }
                }
            }
        }
        if (artificialVariables.isEmpty()) {
            return result;
        }
        // An artificial variable can be assigned an expression that reads another one.
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < assignedVariables.size(); i++) {
                VariableElement assigned = assignedVariables.get(i);
                Set<Block> blocks =
                        artificialVariables.contains(assigned) ? result.get(assigned) : null;
                if (blocks != null) {
                    Set<Block> blocksOfRead = result.get(variablesReadByAssigned.get(i));
                    assert blocksOfRead != null : "@AssumeAssertion(nullness): added above";
                    changed |= blocksOfRead.addAll(blocks);
                }
            }
        }
        return result;
    }

    @Override
    protected TransferResult<V, S> callTransferFunction(Node node, TransferInput<V, S> input) {
        TransferResult<V, S> result;
        try {
            result = super.callTransferFunction(node, input);
        } catch (Exception e) {
            throw new BugInCF(node.getTree(), e);
        }
        return result;
    }

    /**
     * Returns an abstract value containing an annotated type with the annotation {@code anno}, and
     * 'top' for all other hierarchies. The underlying type is {@code underlyingType}.
     *
     * @param anno the annotation for the result annotated type
     * @param underlyingType the unannotated type for the result annotated type
     * @return an abstract value with {@code anno} and {@code underlyingType}
     */
    public V createSingleAnnotationValue(AnnotationMirror anno, TypeMirror underlyingType) {
        QualifierHierarchy hierarchy = getTypeFactory().getQualifierHierarchy();
        AnnotationMirrorSet annos = new AnnotationMirrorSet();
        annos.addAll(hierarchy.getTopAnnotations());
        AnnotationMirror f = hierarchy.findAnnotationInSameHierarchy(annos, anno);
        annos.remove(f);
        annos.add(anno);
        return createAbstractValue(annos, underlyingType);
    }

    /**
     * Returns the types utility.
     *
     * @return {@link #types}
     */
    public Types getTypes() {
        return types;
    }

    /**
     * Returns the processing environment.
     *
     * @return {@link #env}
     */
    public ProcessingEnvironment getEnv() {
        return env;
    }
}
