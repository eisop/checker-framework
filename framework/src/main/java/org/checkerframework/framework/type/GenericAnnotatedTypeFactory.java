package org.checkerframework.framework.type;

import com.google.common.collect.Ordering;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;

import org.checkerframework.checker.formatter.qual.FormatMethod;
import org.checkerframework.checker.initialization.qual.UnderInitialization;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.dataflow.analysis.Analysis;
import org.checkerframework.dataflow.analysis.Analysis.BeforeOrAfter;
import org.checkerframework.dataflow.analysis.AnalysisResult;
import org.checkerframework.dataflow.analysis.TransferInput;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.UnderlyingAST;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGLambda;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGMethod;
import org.checkerframework.dataflow.cfg.UnderlyingAST.CFGStatement;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.ObjectCreationNode;
import org.checkerframework.dataflow.cfg.node.ReturnNode;
import org.checkerframework.dataflow.cfg.visualize.CFGVisualizer;
import org.checkerframework.dataflow.cfg.visualize.DOTCFGVisualizer;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.framework.flow.CFAbstractAnalysis;
import org.checkerframework.framework.flow.CFAbstractAnalysis.FieldInitialValue;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFAbstractTransfer;
import org.checkerframework.framework.flow.CFAbstractValue;
import org.checkerframework.framework.flow.CFAnalysis;
import org.checkerframework.framework.flow.CFCFGBuilder;
import org.checkerframework.framework.flow.CFStore;
import org.checkerframework.framework.flow.CFTransfer;
import org.checkerframework.framework.flow.CFValue;
import org.checkerframework.framework.flow.FlowRefinementSources;
import org.checkerframework.framework.qual.AnnotatedFor;
import org.checkerframework.framework.qual.DefaultFor;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.DefaultQualifierInHierarchy;
import org.checkerframework.framework.qual.EnsuresQualifier;
import org.checkerframework.framework.qual.EnsuresQualifierIf;
import org.checkerframework.framework.qual.MonotonicQualifier;
import org.checkerframework.framework.qual.QualifierForLiterals;
import org.checkerframework.framework.qual.RelevantJavaTypes;
import org.checkerframework.framework.qual.RequiresQualifier;
import org.checkerframework.framework.qual.TypeUseLocation;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.poly.DefaultQualifierPolymorphism;
import org.checkerframework.framework.type.poly.QualifierPolymorphism;
import org.checkerframework.framework.type.treeannotator.ListTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.LiteralTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.PropagationTreeAnnotator;
import org.checkerframework.framework.type.treeannotator.TreeAnnotator;
import org.checkerframework.framework.type.typeannotator.DefaultForTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.DefaultQualifierForUseTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.IrrelevantTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.ListTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.PropagationTypeAnnotator;
import org.checkerframework.framework.type.typeannotator.TypeAnnotator;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.Contract;
import org.checkerframework.framework.util.ContractsFromMethod;
import org.checkerframework.framework.util.DefaultContractsFromMethod;
import org.checkerframework.framework.util.NoContractsFromMethod;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.framework.util.defaults.QualifierDefaults;
import org.checkerframework.framework.util.dependenttypes.DependentTypesHelper;
import org.checkerframework.framework.util.dependenttypes.DependentTypesTreeAnnotator;
import org.checkerframework.framework.util.typeinference8.DefaultTypeArgumentInference;
import org.checkerframework.framework.util.typeinference8.types.InferenceFactory;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.CaseUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.InstanceOfUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.SwitchExpressionUtils;
import org.checkerframework.javacutil.TypeSystemError;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.UserError;
import org.plumelib.reflection.Signatures;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.MapsP;
import org.plumelib.util.SystemPlume;

import java.lang.annotation.Annotation;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * A factory that extends {@link AnnotatedTypeFactory} to optionally use flow-sensitive qualifier
 * inference.
 *
 * <p>It also adds other features: qualifier polymorphism, default annotations via {@link
 * DefaultFor}, user-specified defaults via {@link DefaultQualifier}, standardization via {@link
 * DependentTypesHelper}, etc. Those features, and {@link #addComputedTypeAnnotations} (other than
 * the part related to flow-sensitivity), could and should be in the superclass {@link
 * AnnotatedTypeFactory}; it is not clear why they are defined in this class.
 *
 * @param <Value> the value type
 * @param <Store> the store type
 * @param <TransferFunction> the transfer function type
 * @param <FlowAnalysis> the flow analysis type
 */
@AnnotatedFor("nullness")
@SuppressWarnings("nullness") // TODO: fix all remaining errors
public abstract class GenericAnnotatedTypeFactory<
                Value extends CFAbstractValue<Value>,
                Store extends CFAbstractStore<Value, Store>,
                TransferFunction extends CFAbstractTransfer<Value, Store, TransferFunction>,
                FlowAnalysis extends CFAbstractAnalysis<Value, Store, TransferFunction>>
        extends AnnotatedTypeFactory {

    /**
     * Whether to output verbose, low-level debugging messages. Also see {@code TreeAnnotator.debug}
     * and {@link AnnotatedTypeFactory#debugStubParser}.
     */
    private static final boolean debug = false;

    /** To cache the supported monotonic type qualifiers. */
    private @MonotonicNonNull Set<Class<? extends Annotation>> supportedMonotonicQuals;

    /**
     * Used to annotate types based on the given un-annotated types. The type may be for source code
     * or bytecode.
     */
    protected TypeAnnotator typeAnnotator;

    /** for use in addAnnotationsFromDefaultForType */
    private DefaultQualifierForUseTypeAnnotator defaultQualifierForUseTypeAnnotator;

    /** for use in addAnnotationsFromDefaultForType */
    private DefaultForTypeAnnotator defaultForTypeAnnotator;

    /** Used to annotate types based on a given tree. */
    protected TreeAnnotator treeAnnotator;

    /** to handle any polymorphic types */
    protected QualifierPolymorphism poly;

    /** to handle defaults specified by the user */
    protected QualifierDefaults defaults;

    /** To handle dependent type annotations and contract expressions. */
    protected DependentTypesHelper dependentTypesHelper;

    /** To handle method pre- and postconditions. */
    protected final ContractsFromMethod contractsUtils;

    /**
     * The Java types on which users may write this type system's type annotations. null means no
     * restrictions. Arrays are handled by separate field {@code #arraysAreRelevant}.
     *
     * <p>If the relevant type is generic, this contains its erasure.
     *
     * <p>Although a {@code Class<?>} object exists for every element, this does not contain those
     * {@code Class<?>} objects because the elements will be compared to TypeMirrors for which Class
     * objects may not exist (they might not be on the classpath).
     */
    public final @Nullable Set<TypeMirror> relevantJavaTypes;

    /**
     * True if users may write type annotations on arrays. Ignored unless {@link #relevantJavaTypes}
     * is non-null.
     */
    protected final boolean arraysAreRelevant;

    // Flow related fields

    /** Should flow be used by default? */
    protected static boolean flowByDefault = true;

    /**
     * Should use flow-sensitive type refinement analysis? This value can be changed when an
     * AnnotatedTypeMirror without annotations from data flow is required.
     *
     * @see #getAnnotatedTypeLhs(Tree)
     */
    private boolean useFlow;

    /** Is this type factory configured to use flow-sensitive type refinement? */
    private final boolean everUseFlow;

    /** True if "-AignoreDeadCode" is enabled. */
    private final boolean ignoreDeadCode;

    /**
     * Should the local variable default annotation be applied to type variables?
     *
     * <p>It is initialized to true if data flow is used by the checker. It is set to false when
     * getting the assignment context for type argument inference.
     *
     * @see GenericAnnotatedTypeFactory#getAnnotatedTypeLhsNoTypeVarDefault
     */
    private boolean shouldDefaultTypeVarLocals;

    /**
     * The inferred types applier utility to use. Initialized in postInit() and should not be
     * re-assigned after initialization.
     */
    private DefaultInferredTypesApplier inferredTypesApplier;

    /**
     * Elements representing variables for which the type of the initializer is being determined in
     * order to apply qualifier parameter defaults.
     *
     * <p>Local variables with a qualifier parameter get their declared type from the type of their
     * initializer. Sometimes the initializer's type depends on the type of the variable, such as
     * during type variable inference or when a variable is used in its own initializer as in
     * "Object o = (o = null)". This creates a circular dependency resulting in infinite recursion.
     * To prevent this, variables in this set should not be typed based on their initializer, but by
     * using normal defaults.
     *
     * <p>This set should only be modified in
     * GenericAnnotatedTypeFactory#applyLocalVariableQualifierParameterDefaults which clears
     * variables after computing their initializer types.
     *
     * @see GenericAnnotatedTypeFactory#applyLocalVariableQualifierParameterDefaults
     */
    private final Set<VariableElement> variablesUnderInitialization = new HashSet<>();

    /**
     * Caches types of initializers for local variables with a qualifier parameter, so that they
     * aren't computed each time the type of a variable is looked up.
     *
     * @see GenericAnnotatedTypeFactory#applyLocalVariableQualifierParameterDefaults
     */
    private final Map<Tree, AnnotatedTypeMirror> initializerCache;

    /**
     * Should the analysis assume that side effects to a value can change the type of aliased
     * references?
     *
     * <p>For many type systems, once a local variable's type is refined, side effects to the
     * variable's value do not change the variable's type annotations. For some type systems, a side
     * effect to the value could change them; set this field to true.
     */
    // Not final so that subclasses can set it.
    public boolean sideEffectsUnrefineAliases = false;

    /**
     * True if this checker either has one or more subcheckers, or if this checker is a subchecker.
     * False otherwise. All uses of the methods {@link #addSharedCFGForTree(Tree, ControlFlowGraph)}
     * and {@link #getSharedCFGForTree(Tree)} should be guarded by a check that this is true.
     */
    public final boolean hasOrIsSubchecker;

    /** An empty store. */
    // Set in postInit only
    protected Store emptyStore;

    /**
     * {@code analysis.getResult()} is the result of the most recent analysis. Compare to {@link
     * #flowResult}.
     */
    // Set in postInit only
    protected FlowAnalysis analysis;

    // Set in postInit only
    protected TransferFunction transfer;

    // Maintain for every class the store that is used when we analyze initialization code
    protected Store initializationStore;

    // Maintain for every class the store that is used when we analyze static initialization code
    protected Store initializationStaticStore;

    /**
     * Caches for {@link AnalysisResult#runAnalysisFor(Node, Analysis.BeforeOrAfter, TransferInput,
     * IdentityHashMap, Map)}. This cache is enabled if {@link #shouldCache} is true. The cache size
     * is derived from {@link #getCacheSize()}.
     *
     * @see AnalysisResult#runAnalysisFor(Node, Analysis.BeforeOrAfter, TransferInput,
     *     IdentityHashMap, Map)
     */
    // This is only used in `getStoreBefore()` and `getStoreAfter()`.
    // We do not understand its relationship to the `analysisCaches` field of each result.
    protected final Map<
                    TransferInput<Value, Store>,
                    IdentityHashMap<Node, TransferResult<Value, Store>>>
            flowResultAnalysisCaches;

    /**
     * Subcheckers share the same ControlFlowGraph for each analyzed code statement. This maps from
     * code statements to the shared control flow graphs. This map is null in all subcheckers (i.e.
     * any checker for which getParentChecker() returns non-null). This map is also unused (and
     * therefore null) for a checker with no subcheckers with which it can share CFGs.
     *
     * <p>This is not a cache, so it is used even if {@link #shouldCache} is false. A checker can
     * use the results of a subchecker by looking them up by the blocks of its own CFG, as the
     * Resource Leak Checker does for the Must Call Checker. That works only if both use the same
     * CFG.
     *
     * <p>The initial capacity of the map is set by {@link #getCacheSize()}.
     *
     * <p>This field is intentionally not final; it is only assigned by {@link
     * #addSharedCFGForTree(Tree, ControlFlowGraph)}, when the first CFG is added.
     */
    protected @MonotonicNonNull IdentityHashMap<Tree, ControlFlowGraph> subcheckerSharedCFG;

    /**
     * If true, {@link #setRoot(CompilationUnitTree)} should clear the {@link #subcheckerSharedCFG}
     * map, freeing memory.
     *
     * <p>For each compilation unit, all the subcheckers run first and finally the ultimate parent
     * checker runs. The ultimate parent checker's {@link #setRoot(CompilationUnitTree)} (the last
     * to run) sets this field to true.
     *
     * <p>In first subchecker to run for the next compilation unit, {@link
     * #setRoot(CompilationUnitTree)} observes the true value, clears the {@link
     * #subcheckerSharedCFG} map, and sets this field back to false. That first subchecker will
     * create a CFG and re-populate the map, and subsequent subcheckers will use the map.
     */
    protected boolean shouldClearSubcheckerSharedCFGs = true;

    /**
     * Creates a type factory. Its compilation unit is not yet set.
     *
     * @param checker the checker to which this type factory belongs
     * @param useFlow true if flow analysis should be performed
     */
    @SuppressWarnings("this-escape")
    protected GenericAnnotatedTypeFactory(BaseTypeChecker checker, boolean useFlow) {
        super(checker);

        this.everUseFlow = useFlow;
        this.shouldDefaultTypeVarLocals = useFlow;
        this.useFlow = useFlow;

        this.flowResult = null;
        this.regularExitStores = new IdentityHashMap<>();
        this.exceptionalExitStores = new IdentityHashMap<>();
        this.returnStatementStores = new IdentityHashMap<>();

        this.initializationStore = null;
        this.initializationStaticStore = null;

        this.cfgVisualizer = createCFGVisualizer();
        this.handleCFGViz = checker.hasOption("flowdotdir") || checker.hasOption("cfgviz");
        this.ignoreDeadCode = checker.getBooleanOption("ignoreDeadCode");

        if (shouldCache) {
            int cacheSize = getCacheSize();
            flowResultAnalysisCaches = MapsP.createLruCache(cacheSize);
            initializerCache = MapsP.createLruCache(cacheSize);
        } else {
            flowResultAnalysisCaches = null;
            initializerCache = null;
        }

        Set<Class<?>> classes = checker.getRelevantJavaTypes();
        if (classes == null) {
            this.relevantJavaTypes = null;
            this.arraysAreRelevant = true;
        } else {
            Types types = getChecker().getTypeUtils();
            Elements elements = getElementUtils();
            Set<TypeMirror> relevantJavaTypesTemp =
                    new HashSet<>(MapsP.mapCapacity(classes.size()));
            boolean arraysAreRelevantTemp = false;
            for (Class<?> clazz : classes) {
                if (clazz == Object[].class) {
                    arraysAreRelevantTemp = true;
                } else if (clazz.isArray()) {
                    throw new TypeSystemError(
                            "Don't use arrays other than Object[] in @RelevantJavaTypes on "
                                    + this.getClass().getSimpleName());
                } else {
                    TypeMirror relevantType = TypesUtils.typeFromClass(clazz, types, elements);
                    TypeMirror erased = types.erasure(relevantType);
                    relevantJavaTypesTemp.add(erased);
                }
            }
            this.relevantJavaTypes = Collections.unmodifiableSet(relevantJavaTypesTemp);
            this.arraysAreRelevant = arraysAreRelevantTemp;
        }

        contractsUtils = createContractsFromMethod();

        hasOrIsSubchecker =
                !this.getChecker().getSubcheckers().isEmpty()
                        || this.getChecker().getParentChecker() != null;

        // Every subclass must call postInit, but it must be called after
        // all other initialization is finished.
    }

    /**
     * Determines whether flow-sensitive type refinement should be used or not.
     *
     * @return whether flow-sensitive type refinement should be used or not
     * @see #useFlow
     */
    protected boolean getUseFlow() {
        return useFlow;
    }

    @Override
    protected void postInit(
            @UnderInitialization(GenericAnnotatedTypeFactory.class) GenericAnnotatedTypeFactory<Value, Store, TransferFunction, FlowAnalysis>
                            this) {
        super.postInit();

        this.dependentTypesHelper = createDependentTypesHelper();
        this.defaults = createAndInitQualifierDefaults();
        this.treeAnnotator = createTreeAnnotator();
        this.typeAnnotator = createTypeAnnotator();
        this.defaultQualifierForUseTypeAnnotator = createDefaultForUseTypeAnnotator();
        this.defaultForTypeAnnotator = createDefaultForTypeAnnotator();

        this.poly = createQualifierPolymorphism();

        this.analysis = createFlowAnalysis();
        this.transfer = analysis.getTransferFunction();
        this.emptyStore = analysis.createEmptyStore(transfer.usesSequentialSemantics());

        this.parseAnnotationFiles();

        this.inferredTypesApplier = new DefaultInferredTypesApplier(getQualifierHierarchy(), this);
    }

    @Override
    public QualifierDefaults getQualifierDefaults() {
        return defaults;
    }

    /**
     * Performs flow-sensitive type refinement on {@code classTree} if this type factory is
     * configured to do so.
     *
     * @param classTree tree on which to perform flow-sensitive type refinement
     */
    @Override
    public void preProcessClassTree(ClassTree classTree) {
        if (this.everUseFlow) {
            performFlowAnalysisForClassOnce(classTree);
        }
    }

    /**
     * Creates a type factory. Its compilation unit is not yet set. This constructor might get
     * reflectively called by BaseTypeVisitor.createTypeFactory and uses flowByDefault to determine
     * whether flow refinement should be enabled. Subclasses should instead use the two-parameter
     * constructor and explicitly set whether to use flow refinement.
     *
     * @param checker the checker to which this type factory belongs
     */
    protected GenericAnnotatedTypeFactory(BaseTypeChecker checker) {
        this(checker, flowByDefault);
    }

    @Override
    public void setRoot(@Nullable CompilationUnitTree root) {
        if (this.defaultQualifierForUseTypeAnnotator == null) {
            throw new TypeSystemError(
                    "Does the constructor for %s call postInit()?",
                    this.getClass().getSimpleName());
        }

        super.setRoot(root);
        this.scannedClasses = new IdentityHashMap<>();
        this.reachableNodes.clear();
        this.flowResult = null;
        this.finalLocalValuesByDeclarer.clear();
        this.flowAnalysisSkippedMethods.clear();
        this.varTypes.clear();
        this.varTypesInOrder.clear();
        this.regularExitStores = new IdentityHashMap<>();
        this.exceptionalExitStores = new IdentityHashMap<>();
        this.returnStatementStores = new IdentityHashMap<>();
        this.initializationStore = null;
        this.initializationStaticStore = null;

        if (shouldCache) {
            this.flowResultAnalysisCaches.clear();
            this.initializerCache.clear();
            this.defaultQualifierForUseTypeAnnotator.clearCache();
        }

        // The shared CFGs are not a cache; see subcheckerSharedCFG.
        if (this.checker.getParentChecker() == null) {
            // This is an ultimate parent checker, so after it runs the shared CFG it is using
            // will no longer be needed, and can be cleared.
            this.shouldClearSubcheckerSharedCFGs = true;
            if (this.checker.getSubcheckers().isEmpty()) {
                // If this checker has no subcheckers, then any maps that are currently
                // being maintained should be cleared right away.
                clearSharedCFG(this);
            }
        } else {
            GenericAnnotatedTypeFactory<?, ?, ?, ?> ultimateParentATF =
                    this.checker.getUltimateParentChecker().getTypeFactory();
            clearSharedCFG(ultimateParentATF);
        }
    }

    /**
     * Clears the shared control flow graphs for the given type factory, if it is safe to do so.
     *
     * @param factory a type factory
     */
    private void clearSharedCFG(GenericAnnotatedTypeFactory<?, ?, ?, ?> factory) {
        if (factory.shouldClearSubcheckerSharedCFGs) {
            // This is the first subchecker running in a group that share CFGs, so it must clear its
            // ultimate parent's shared CFG before adding a new shared CFG.
            factory.shouldClearSubcheckerSharedCFGs = false;
            // Unlike the per-CU maps in setRoot, do not re-instantiate here: the map must stay null
            // for a factory that never shares CFGs (see the field's invariant), and when it is
            // used it is lazily created pre-sized to getCacheSize() by addSharedCFGForTree.
            // Reallocating with a default-capacity map would break both properties.
            if (factory.subcheckerSharedCFG != null) {
                factory.subcheckerSharedCFG.clear();
            }
        }
    }

    // **********************************************************************
    // Factory Methods for the appropriate annotator classes
    // **********************************************************************

    /**
     * Returns an immutable set of the <em>monotonic</em> type qualifiers supported by this checker.
     *
     * @return the monotonic type qualifiers supported this processor, or an empty set if none
     * @see MonotonicQualifier
     */
    public final Set<Class<? extends Annotation>> getSupportedMonotonicTypeQualifiers() {
        if (supportedMonotonicQuals == null) {
            supportedMonotonicQuals = new HashSet<>();
            for (Class<? extends Annotation> anno : getSupportedTypeQualifiers()) {
                MonotonicQualifier mono = anno.getAnnotation(MonotonicQualifier.class);
                if (mono != null) {
                    supportedMonotonicQuals.add(anno);
                }
            }
        }
        return supportedMonotonicQuals;
    }

    /**
     * Returns a {@link TreeAnnotator} that adds annotations to a type based on the contents of a
     * tree.
     *
     * <p>The default tree annotator is a {@link ListTreeAnnotator} of the following:
     *
     * <ol>
     *   <li>{@link PropagationTreeAnnotator}: Propagates annotations from subtrees
     *   <li>{@link LiteralTreeAnnotator}: Adds annotations based on {@link QualifierForLiterals}
     *       meta-annotations
     *   <li>{@link DependentTypesTreeAnnotator}: Adapts dependent annotations based on context
     * </ol>
     *
     * <p>Subclasses may override this method to specify additional tree annotators, for example:
     *
     * <pre>
     * new ListTreeAnnotator(super.createTreeAnnotator(), new KeyLookupTreeAnnotator(this));
     * </pre>
     *
     * @return a tree annotator
     */
    protected TreeAnnotator createTreeAnnotator() {
        List<TreeAnnotator> treeAnnotators = new ArrayList<>(2);
        treeAnnotators.add(new PropagationTreeAnnotator(this));
        treeAnnotators.add(new LiteralTreeAnnotator(this).addStandardLiteralQualifiers());
        if (dependentTypesHelper.hasDependentAnnotations()) {
            treeAnnotators.add(dependentTypesHelper.createDependentTypesTreeAnnotator());
        }
        return new ListTreeAnnotator(treeAnnotators);
    }

    /**
     * Returns a {@link DefaultForTypeAnnotator} that adds annotations to a type based on the
     * content of the type itself.
     *
     * <p>Subclass may override this method. The default type annotator is a {@link
     * ListTypeAnnotator} of the following:
     *
     * <ol>
     *   <li>{@link IrrelevantTypeAnnotator}: Adds top to types not listed in the {@code @}{@link
     *       RelevantJavaTypes} annotation on the checker.
     *   <li>{@link PropagationTypeAnnotator}: Propagates annotation onto wildcards.
     * </ol>
     *
     * @return a type annotator
     */
    protected TypeAnnotator createTypeAnnotator() {
        List<TypeAnnotator> typeAnnotators = new ArrayList<>(1);
        if (relevantJavaTypes != null) {
            typeAnnotators.add(new IrrelevantTypeAnnotator(this));
        }
        typeAnnotators.add(new PropagationTypeAnnotator(this));
        return new ListTypeAnnotator(typeAnnotators);
    }

    /**
     * Returns the annotations that should appear on the given irrelevant Java type. If the type is
     * relevant, this method's behavior is undefined.
     *
     * @param tm an irrelevant Java type
     * @return the annotations that should appear on the given irrelevant Java type
     */
    public AnnotationMirrorSet annotationsForIrrelevantJavaType(TypeMirror tm) {
        return getQualifierHierarchy().getTopAnnotations();
    }

    /**
     * Creates an {@link DefaultQualifierForUseTypeAnnotator}.
     *
     * @return a new {@link DefaultQualifierForUseTypeAnnotator}
     */
    protected DefaultQualifierForUseTypeAnnotator createDefaultForUseTypeAnnotator() {
        return new DefaultQualifierForUseTypeAnnotator(this);
    }

    @Override
    protected AnnotationMirrorSet getDefaultAnnosForUses(Element element) {
        // The annotator is created in postInit, so it is null while the type factory is still
        // being constructed; a type queried that early has no default-for-use qualifiers yet.
        if (defaultQualifierForUseTypeAnnotator != null) {
            return defaultQualifierForUseTypeAnnotator.getDefaultAnnosForUses(element);
        }
        return AnnotationMirrorSet.emptySet();
    }

    /**
     * Creates an {@link DefaultForTypeAnnotator}.
     *
     * @return a new {@link DefaultForTypeAnnotator}
     */
    protected DefaultForTypeAnnotator createDefaultForTypeAnnotator() {
        return new DefaultForTypeAnnotator(this);
    }

    /**
     * Returns the {@link DefaultForTypeAnnotator}.
     *
     * @return the {@link DefaultForTypeAnnotator}
     */
    public DefaultForTypeAnnotator getDefaultForTypeAnnotator() {
        return defaultForTypeAnnotator;
    }

    /**
     * Returns the appropriate flow analysis class that is used for the
     * org.checkerframework.dataflow analysis.
     *
     * <p>This implementation uses the checker naming convention to create the appropriate analysis.
     * If no transfer function is found, it returns an instance of {@link CFAnalysis}.
     *
     * <p>Subclasses have to override this method to create the appropriate analysis if they do not
     * follow the checker naming convention.
     *
     * @return the appropriate flow analysis class that is used for the
     *     org.checkerframework.dataflow analysis
     */
    @SuppressWarnings({
        "unchecked",
        "rawtypes",
        // The cast type has the qualifiers of the operand, which FlowAnalysis need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    protected FlowAnalysis createFlowAnalysis() {
        // Try to reflectively load the visitor.
        Class<?> checkerClass = checker.getClass();

        while (checkerClass != BaseTypeChecker.class) {
            FlowAnalysis result =
                    BaseTypeChecker.invokeConstructorFor(
                            BaseTypeChecker.getRelatedClassName(checkerClass, "Analysis"),
                            new Class<?>[] {BaseTypeChecker.class, this.getClass()},
                            new Object[] {checker, this});
            if (result != null) {
                return result;
            }
            checkerClass = checkerClass.getSuperclass();
        }

        // If an analysis couldn't be loaded reflectively, return the default.
        return (FlowAnalysis) new CFAnalysis(checker, (GenericAnnotatedTypeFactory) this);
    }

    /**
     * Returns the appropriate transfer function that is used for the given
     * org.checkerframework.dataflow analysis.
     *
     * <p>This implementation uses the checker naming convention to create the appropriate transfer
     * function. If no transfer function is found, it returns an instance of {@link CFTransfer}.
     *
     * <p>Subclasses have to override this method to create the appropriate transfer function if
     * they do not follow the checker naming convention.
     *
     * @param analysis a dataflow analysis
     * @return a new transfer function
     */
    // A more precise type for the parameter would be FlowAnalysis, which
    // is the type parameter bounded by the current parameter type CFAbstractAnalysis<Value, Store,
    // TransferFunction>.
    // However, we ran into issues in callers of the method if we used that type.
    @SuppressWarnings({
        // The cast type has the qualifiers of the operand, which TransferFunction need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    public TransferFunction createFlowTransferFunction(
            CFAbstractAnalysis<Value, Store, TransferFunction> analysis) {
        // Try to reflectively load the visitor.
        Class<?> checkerClass = checker.getClass();

        while (checkerClass != BaseTypeChecker.class) {
            TransferFunction result =
                    BaseTypeChecker.invokeConstructorFor(
                            BaseTypeChecker.getRelatedClassName(checkerClass, "Transfer"),
                            new Class<?>[] {analysis.getClass()},
                            new Object[] {analysis});
            if (result != null) {
                return result;
            }
            checkerClass = checkerClass.getSuperclass();
        }

        // If a transfer function couldn't be loaded reflectively, return the default.
        @SuppressWarnings("unchecked")
        TransferFunction ret =
                (TransferFunction)
                        new CFTransfer((CFAbstractAnalysis<CFValue, CFStore, CFTransfer>) analysis);
        return ret;
    }

    /**
     * Creates a {@link DependentTypesHelper} and returns it. Use {@link #getDependentTypesHelper}
     * to access the value.
     *
     * @return a new {@link DependentTypesHelper}
     */
    protected DependentTypesHelper createDependentTypesHelper() {
        return new DependentTypesHelper(this);
    }

    /**
     * Returns the DependentTypesHelper.
     *
     * @return the DependentTypesHelper
     */
    public DependentTypesHelper getDependentTypesHelper() {
        return dependentTypesHelper;
    }

    /**
     * Creates an {@link DefaultContractsFromMethod} and returns it. If contract annotations are not
     * used for a type system, override this method and return a {@link NoContractsFromMethod}.
     *
     * @return a new {@link ContractsFromMethod}
     */
    protected ContractsFromMethod createContractsFromMethod() {
        return new DefaultContractsFromMethod(this);
    }

    /**
     * Returns the helper for method pre- and postconditions.
     *
     * @return the helper for method pre- and postconditions
     */
    public ContractsFromMethod getContractsFromMethod() {
        return contractsUtils;
    }

    @Override
    protected List<AnnotatedTypeMirror> getExplicitNewClassClassTypeArgs(
            NewClassTree newClassTree) {
        List<AnnotatedTypeMirror> superResult =
                super.getExplicitNewClassClassTypeArgs(newClassTree);
        for (AnnotatedTypeMirror superR : superResult) {
            dependentTypesHelper.atExpression(superR, newClassTree);
        }
        return superResult;
    }

    @Override
    public AnnotationMirrorSet getExplicitNewClassAnnos(NewClassTree newClassTree) {
        AnnotationMirrorSet superResult = super.getExplicitNewClassAnnos(newClassTree);
        AnnotatedTypeMirror dummy = getAnnotatedNullType(superResult);
        dependentTypesHelper.atExpression(dummy, newClassTree);
        return dummy.getAnnotations();
    }

    /**
     * Create {@link QualifierDefaults} which handles checker specified defaults, and initialize the
     * created {@link QualifierDefaults}. Subclasses should override {@link
     * GenericAnnotatedTypeFactory#addCheckedCodeDefaults(QualifierDefaults defs)} to add more
     * defaults or use different defaults.
     *
     * @return the QualifierDefaults object
     */
    // TODO: When changing this method, also look into
    // {@link
    // org.checkerframework.common.wholeprograminference.WholeProgramInferenceScenesHelper#shouldIgnore}.
    // Both methods should have some functionality merged into a single location.
    // See Issue 683
    // https://github.com/typetools/checker-framework/issues/683
    protected final QualifierDefaults createAndInitQualifierDefaults() {
        QualifierDefaults defs = createQualifierDefaults();
        addCheckedCodeDefaults(defs);
        addCheckedStandardDefaults(defs);
        addUncheckedStandardDefaults(defs);
        checkForDefaultQualifierInHierarchy(defs);

        return defs;
    }

    /**
     * Create {@link QualifierDefaults} which handles checker specified defaults. Sub-classes
     * override this method to provide a different {@code QualifierDefault} implementation.
     */
    protected QualifierDefaults createQualifierDefaults() {
        return new QualifierDefaults(elements, this);
    }

    /**
     * Creates and returns a string containing the number of qualifiers and the canonical class
     * names of each qualifier that has been added to this checker's supported qualifier set. The
     * names are alphabetically sorted.
     *
     * @return a string containing the number of qualifiers and canonical names of each qualifier
     */
    protected final String getSortedQualifierNames() {
        Set<Class<? extends Annotation>> stq = getSupportedTypeQualifiers();
        if (stq.isEmpty()) {
            return "No qualifiers examined";
        }
        if (stq.size() == 1) {
            return "1 qualifier examined: " + stq.iterator().next().getCanonicalName();
        }

        // Create a list of the supported qualifiers and sort the list alphabetically
        List<Class<? extends Annotation>> sortedSupportedQuals = new ArrayList<>(stq);
        sortedSupportedQuals.sort(Comparator.comparing(Class::getCanonicalName));

        // display the number of qualifiers as well as the names of each qualifier.
        StringJoiner sj =
                new StringJoiner(", ", sortedSupportedQuals.size() + " qualifiers examined: ", "");
        for (Class<? extends Annotation> qual : sortedSupportedQuals) {
            sj.add(qual.getCanonicalName());
        }
        return sj.toString();
    }

    /**
     * Adds default qualifiers for type-checked code by reading {@link DefaultFor} and {@link
     * DefaultQualifierInHierarchy} meta-annotations. Subclasses may override this method to add
     * defaults that cannot be specified with a {@link DefaultFor} or {@link
     * DefaultQualifierInHierarchy} meta-annotations.
     *
     * @param defs the QualifierDefault object to which defaults are added
     */
    protected void addCheckedCodeDefaults(QualifierDefaults defs) {
        // Add defaults from @DefaultFor and @DefaultQualifierInHierarchy
        for (Class<? extends Annotation> qual : getSupportedTypeQualifiers()) {
            DefaultFor defaultFor = qual.getAnnotation(DefaultFor.class);
            if (defaultFor != null) {
                TypeUseLocation[] locations = defaultFor.value();
                defs.addCheckedCodeDefaults(AnnotationBuilder.fromClass(elements, qual), locations);
            }

            if (qual.getAnnotation(DefaultQualifierInHierarchy.class) != null) {
                defs.addCheckedCodeDefault(
                        AnnotationBuilder.fromClass(elements, qual), TypeUseLocation.OTHERWISE);
            }
        }
    }

    /**
     * Adds the standard CLIMB defaults that do not conflict with previously added defaults.
     *
     * @param defs {@link QualifierDefaults} object to which defaults are added
     */
    protected void addCheckedStandardDefaults(QualifierDefaults defs) {
        if (this.everUseFlow) {
            defs.addClimbStandardDefaults();
        }
    }

    /**
     * Adds the defaults for unchecked code of each mode the command-line options enable. Subclasses
     * may override this method to customize unchecked-code defaults.
     *
     * @param defs {@link QualifierDefaults} object to which defaults are added
     */
    protected void addUncheckedStandardDefaults(QualifierDefaults defs) {
        defs.addUncheckedStandardDefaults();
    }

    /**
     * Check that a default qualifier (in at least one hierarchy) has been set and issue an error if
     * not.
     *
     * @param defs {@link QualifierDefaults} object to which defaults are added
     */
    protected void checkForDefaultQualifierInHierarchy(QualifierDefaults defs) {
        if (!defs.hasDefaultsForCheckedCode()) {
            throw new BugInCF(
                    "GenericAnnotatedTypeFactory.createQualifierDefaults:"
                            + " @DefaultQualifierInHierarchy or @DefaultFor(TypeUseLocation.OTHERWISE)"
                            + " not found. Every checker must specify a default qualifier. "
                            + getSortedQualifierNames());
        }

        // If a default unchecked code qualifier isn't specified, the defaults
        // for checked code will be used.
    }

    /**
     * Creates the {@link QualifierPolymorphism} instance which supports the QualifierPolymorphism
     * mechanism.
     *
     * @return the QualifierPolymorphism instance to use
     */
    protected QualifierPolymorphism createQualifierPolymorphism() {
        return new DefaultQualifierPolymorphism(processingEnv, this);
    }

    /**
     * Gives the current {@link QualifierPolymorphism} instance which supports the
     * QualifierPolymorphism mechanism.
     *
     * @return the QualifierPolymorphism instance to use
     */
    public QualifierPolymorphism getQualifierPolymorphism() {
        return this.poly;
    }

    // **********************************************************************
    // Factory Methods for the appropriate annotator classes
    // **********************************************************************

    /**
     * Returns the primary annotation with {@code clazz} on {@code expression}'s type, at a
     * particular location. The returned annotation may be null even if the expression should have a
     * primary annotation of {@code clazz}. This is because {@link JavaExpression}s do not always
     * have enough information to get an annotated type.
     *
     * <p>This method should only be used if a tree, element, or node is not available for {@code
     * expression}. Use {@link #getAnnotatedType(Tree)} or {@link #getAnnotatedType(Element)}
     * instead.
     *
     * @param expression the expression for which the annotation is returned
     * @param tree current tree
     * @param path location at which expression is evaluated
     * @param clazz the annotation class for which to look
     * @return the annotation of {@code clazz} on {@code expression}'s type, or null if one does not
     *     exist or if {@code expression} does not have enough information to get the annotated type
     * @throws JavaExpressionParseException thrown if the expression cannot be parsed
     */
    public @Nullable AnnotationMirror getAnnotationFromJavaExpressionString(
            String expression, Tree tree, TreePath path, Class<? extends Annotation> clazz)
            throws JavaExpressionParseException {
        JavaExpression expressionObj = parseJavaExpressionString(expression, path);
        return getAnnotationFromJavaExpression(expressionObj, tree, clazz);
    }

    /**
     * Returns the primary annotation with {@code clazz} on {@code expr}'s type, at a particular
     * location. The returned annotation may be null even if the expression should have a primary
     * annotation of {@code clazz}. This is because {@link JavaExpression}s do not always have
     * enough information to get an annotated type.
     *
     * <p>This method should only be used if a tree, element, or node is not available for {@code
     * expr}. Use {@link #getAnnotatedType(Tree)} or {@link #getAnnotatedType(Element)} instead.
     *
     * @param expr the expression for which the annotation is returned
     * @param tree current tree
     * @param clazz the annotation class for which to look
     * @return the annotation of {@code clazz} on {@code expr}'s type, or null if one does not exist
     *     or if {@code expr} does not have enough information to get the annotated type
     */
    public @Nullable AnnotationMirror getAnnotationFromJavaExpression(
            JavaExpression expr, Tree tree, Class<? extends Annotation> clazz) {
        return getAnnotationByClass(getAnnotationsFromJavaExpression(expr, tree), clazz);
    }

    /**
     * Returns the primary annotations on an expression, at a particular location. The returned set
     * of annotations may be empty even if the expression should have primary annotations. This is
     * because {@link JavaExpression} do not always have enough information to get an annotated
     * type.
     *
     * <p>This method should only be used if a tree, element, or node is not available for {@code
     * expr}. Use {@link #getAnnotatedType(Tree)} or {@link #getAnnotatedType(Element)} instead.
     *
     * @param expr the expression for which the annotation is returned
     * @param tree current tree
     * @return the annotations on the expression. May be empty if {@code expr} does not have enough
     *     information to get the annotated type.
     */
    public AnnotationMirrorSet getAnnotationsFromJavaExpression(JavaExpression expr, Tree tree) {
        // Look in the store
        if (CFAbstractStore.canInsertJavaExpression(expr)) {
            Store store = getStoreBefore(tree);
            // `store` can be null if the tree is in a field initializer.
            if (store != null) {
                Value value = store.getValue(expr);
                if (value != null) {
                    return value.getAnnotations();
                }
            }
        }

        // Look in the type factory, if not found in the store.
        if (expr instanceof LocalVariable) {
            Element ele = ((LocalVariable) expr).getElement();
            // Because of
            // https://github.com/eisop/checker-framework/issues/14
            // and the workaround in
            // org.checkerframework.framework.type.ElementAnnotationApplier.applyInternal
            // The annotationMirror may not contain all explicitly written annotations.
            return getAnnotatedType(ele).getAnnotations();
        } else if (expr instanceof FieldAccess) {
            Element ele = ((FieldAccess) expr).getField();
            return getAnnotatedType(ele).getAnnotations();
        } else {
            return AnnotationMirrorSet.emptySet();
        }
    }

    /**
     * Produces the JavaExpression as if {@code expression} were written at {@code currentPath}.
     *
     * @param expression a Java expression
     * @param currentPath the current path
     * @return the JavaExpression associated with expression on currentPath
     * @throws JavaExpressionParseException thrown if the expression cannot be parsed
     */
    public JavaExpression parseJavaExpressionString(String expression, TreePath currentPath)
            throws JavaExpressionParseException {
        return StringToJavaExpression.atPath(expression, currentPath, checker);
    }

    /**
     * Produces the JavaExpression and offset associated with an expression. For instance, "n+1" has
     * no associated JavaExpression, but this method produces a pair of a JavaExpression (for "n")
     * and an offset ("1").
     *
     * @param expression a Java expression, possibly with a constant offset
     * @param currentPath location at which expression is evaluated
     * @return the JavaExpression and offset for the given expression
     * @throws JavaExpressionParseException thrown if the expression cannot be parsed
     */
    public Pair<JavaExpression, String> getExpressionAndOffsetFromJavaExpressionString(
            String expression, TreePath currentPath) throws JavaExpressionParseException {
        Pair<String, String> p = getExpressionAndOffset(expression);
        JavaExpression r = parseJavaExpressionString(p.first, currentPath);
        return Pair.of(r, p.second);
    }

    /**
     * Returns the annotation mirror from dataflow for {@code expression}.
     *
     * <p>This will output a different annotation than {@link
     * #getAnnotationFromJavaExpressionString(String, Tree, TreePath, Class)}, because if the
     * specified annotation isn't found in the store, the type from the factory is used.
     *
     * @param expression a Java expression
     * @param tree the tree at the location to parse the expression
     * @param currentPath location at which expression is evaluated
     * @throws JavaExpressionParseException thrown if the expression cannot be parsed
     * @return an AnnotationMirror representing the type in the store at the given location from
     *     this type factory's type system, or null if one is not available
     */
    public @Nullable AnnotationMirror getAnnotationMirrorFromJavaExpressionString(
            String expression, Tree tree, TreePath currentPath)
            throws JavaExpressionParseException {
        JavaExpression je = parseJavaExpressionString(expression, currentPath);
        if (je == null || !CFAbstractStore.canInsertJavaExpression(je)) {
            return null;
        }
        Store store = getStoreBefore(tree);
        Value value = store.getValue(je);
        return value != null ? value.getAnnotations().iterator().next() : null;
    }

    /**
     * Returns true if the {@code exprTree} is unreachable. This is a conservative estimate and may
     * return {@code false} even though the {@code exprTree} is unreachable. Only meaningful when
     * "-AignoreDeadCode" was passed on the command line; otherwise always returns {@code false}.
     *
     * @param exprTree an expression tree
     * @return true if the {@code exprTree} is unreachable
     */
    public boolean isUnreachable(ExpressionTree exprTree) {
        if (!everUseFlow || !ignoreDeadCode) {
            return false;
        }
        Set<Node> nodes = getNodesForTree(exprTree);
        if (nodes == null) {
            // Dataflow has no any information about the tree, so conservatively consider the tree
            // reachable.
            return false;
        }
        for (Node n : nodes) {
            if (n.getTree() != null && reachableNodes.contains(n.getTree())) {
                return false;
            }
        }
        // None of the corresponding nodes is reachable, so this tree is dead.
        return true;
    }

    /**
     * Track the state of org.checkerframework.dataflow analysis scanning for each class tree in the
     * compilation unit.
     */
    protected enum ScanState {
        /** Dataflow analysis in progress. */
        IN_PROGRESS,
        /** Dataflow analysis finished. */
        FINISHED
    }

    /**
     * Map from ClassTree to their dataflow analysis state.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #performFlowAnalysisForClass}.
     */
    protected IdentityHashMap<ClassTree, ScanState> scannedClasses = new IdentityHashMap<>();

    @Override
    public boolean isAnonymousDiamondSupertypeFinal(NewClassTree creation) {
        // Without dataflow analysis the types of the arguments cannot change, so the inferred
        // supertype is final from the start. Otherwise, the anonymous class is analyzed after the
        // method that contains it.
        return !everUseFlow || scannedClasses.containsKey(creation.getClassBody());
    }

    /**
     * The number of active calls to {@link #performFlowAnalysisForClass}; see {@link
     * #canUseCachedFlowDependentType(ExpressionTree)}.
     */
    private int flowAnalysisDepth = 0;

    /**
     * A set of trees whose corresponding nodes are reachable. This is not an exhaustive set of
     * reachable trees. Use {@link #isUnreachable(ExpressionTree)} instead of this set directly.
     * Only populated when "-AignoreDeadCode" was passed on the command line.
     *
     * <p>This cannot be a set of Nodes, because two LocalVariableNodes are equal if they have the
     * same name but represent different uses of the variable. So instead of storing Nodes, it
     * stores the result of {@code Node#getTree}.
     */
    private final Set<Tree> reachableNodes = new HashSet<>();

    /**
     * The merged result of all the analyses performed in the current compilation unit. Invariant:
     *
     * <pre>
     *  scannedClasses.get(c) == FINISHED for some class c &rArr; flowResult != null
     * </pre>
     *
     * Note that flowResult contains analysis results for Trees from multiple classes which are
     * produced by multiple calls to performFlowAnalysisForClass.
     */
    protected @MonotonicNonNull AnalysisResult<Value, Store> flowResult;

    /**
     * A mapping from methods (or other code blocks) to their regular exit store (used to check
     * postconditions).
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #performFlowAnalysisForClass}.
     */
    protected IdentityHashMap<Tree, Store> regularExitStores;

    /**
     * A mapping from methods (or other code blocks) to their exceptional exit store.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #performFlowAnalysisForClass}.
     */
    protected IdentityHashMap<Tree, Store> exceptionalExitStores;

    /**
     * A mapping from methods to a list with all return statements and the corresponding store.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #performFlowAnalysisForClass}.
     */
    protected IdentityHashMap<MethodTree, List<Pair<ReturnNode, TransferResult<Value, Store>>>>
            returnStatementStores;

    /**
     * Returns the regular exit store for a method or another code block (such as static
     * initializers). Returns {@code null} if there is no such store. This can happen because the
     * method cannot exit through the regular exit block, or it is abstract or in an interface.
     *
     * @param tree a MethodTree or other code block, such as a static initializer
     * @return the regular exit store, or {@code null}
     */
    public @Nullable Store getRegularExitStore(Tree tree) {
        if (regularExitStores == null) {
            if (tree instanceof MethodTree) {
                if (((MethodTree) tree).getBody() == null) {
                    // No body: the method is abstract or in an interface
                    return null;
                }
            }
            throw new BugInCF("regularExitStores==null for [" + tree.getClass() + "]" + tree);
        }
        return regularExitStores.get(tree);
    }

    /**
     * Returns the exceptional exit store for a method or another code block (such as static
     * initializers).
     *
     * @param tree a MethodTree or other code block, such as a static initializer
     * @return the exceptional exit store, or {@code null}, if there is no such store
     */
    public @Nullable Store getExceptionalExitStore(Tree tree) {
        return exceptionalExitStores.get(tree);
    }

    /**
     * Returns a list of all return statements of {@code method} paired with their corresponding
     * {@link TransferResult}. If {@code method} has no return statement, then the empty list is
     * returned.
     *
     * @param methodTree method whose return statements should be returned
     * @return a list of all return statements of {@code method} paired with their corresponding
     *     {@link TransferResult} or an empty list if {@code method} has no return statements
     */
    public List<Pair<ReturnNode, TransferResult<Value, Store>>> getReturnStatementStores(
            MethodTree methodTree) {
        assert returnStatementStores.containsKey(methodTree);
        return returnStatementStores.get(methodTree);
    }

    /**
     * Returns the store immediately before a given {@link Tree}.
     *
     * @param tree the tree
     * @return the store immediately before a given {@link Tree}
     */
    public @Nullable Store getStoreBefore(Tree tree) {
        if (analysis.isRunning()) {
            return analysis.getStoreBefore(tree, flowResultAnalysisCaches);
        }
        return flowResult.getStoreBefore(tree);
    }

    /**
     * Returns the store immediately before a given node.
     *
     * @param node a node whose pre-store to return
     * @return the store immediately before {@code node}
     */
    public @Nullable Store getStoreBefore(Node node) {
        if (analysis.isRunning()) {
            return analysis.getStoreBefore(node, flowResultAnalysisCaches);
        }
        return flowResult.getStoreBefore(node);
    }

    /**
     * Returns the store immediately after a given tree.
     *
     * <p>May return null; for example, after a {@code return} statement.
     *
     * @param tree the tree whose post-store to return
     * @return the store immediately after a given tree
     */
    public @Nullable Store getStoreAfter(Tree tree) {
        if (analysis.isRunning()) {
            return analysis.getStoreAfter(tree, flowResultAnalysisCaches);
        }
        return flowResult.getStoreAfter(tree);
    }

    /**
     * Returns the store immediately after a given {@link Node}.
     *
     * @param node node after which the store is returned
     * @return the store immediately after a given {@link Node}
     */
    public Store getStoreAfter(Node node) {
        if (analysis.isRunning()) {
            return analysis.getStoreAfter(node, flowResultAnalysisCaches);
        }
        return flowResult.getStoreAfter(node);
    }

    /**
     * See {@link org.checkerframework.dataflow.analysis.AnalysisResult#getNodesForTree(Tree)}.
     *
     * @param tree a tree
     * @return the {@link Node}s for a given {@link Tree}
     * @see org.checkerframework.dataflow.analysis.AnalysisResult#getNodesForTree(Tree)
     */
    public @Nullable Set<Node> getNodesForTree(Tree tree) {
        return flowResult.getNodesForTree(tree);
    }

    /**
     * Returns the first {@link Node} for a given {@link Tree} that has class {@code kind}.
     *
     * <p>You probably don't want to use this function: iterate over the result of {@link
     * #getNodesForTree(Tree)} yourself or ask for a conservative approximation of the store using
     * {@link #getStoreBefore(Tree)} or {@link #getStoreAfter(Tree)}. This method is for code that
     * uses a {@link Node} in a rather unusual way. Callers should probably be rewritten to not use
     * a {@link Node} at all.
     *
     * @param <T> the class of the node to return
     * @param tree a tree in which to search for a node of class {@code kind}
     * @param kind the class of the node to return
     * @return the first {@link Node} for a given {@link Tree} that has class {@code kind}
     * @see #getNodesForTree(Tree)
     * @see #getStoreBefore(Tree)
     * @see #getStoreAfter(Tree)
     */
    public <T extends Node> @Nullable T getFirstNodeOfKindForTree(Tree tree, Class<T> kind) {
        Set<Node> nodes = getNodesForTree(tree);
        for (Node node : nodes) {
            if (node.getClass() == kind) {
                return kind.cast(node);
            }
        }
        return null;
    }

    /**
     * Returns the value of effectively final local variables.
     *
     * @return the value of effectively final local variables
     */
    public Map<VariableElement, Value> getFinalLocalValues() {
        return flowResult.getFinalLocalValues();
    }

    /**
     * The values of effectively-final local variables, indexed by the element that declares the
     * variable's enclosing method/lambda/initializer. Contains the same entries as {@link
     * #getFinalLocalValues()}; maintained in {@link #analyze} so that {@link
     * org.checkerframework.framework.flow.CFAbstractTransfer} can look up the final locals declared
     * in one enclosing element without scanning every final local in the compilation unit for each
     * analyzed method (which is quadratic in the number of methods).
     */
    private final IdentityHashMap<Element, Map<VariableElement, Value>> finalLocalValuesByDeclarer =
            new IdentityHashMap<>();

    /**
     * Returns the values of the effectively-final local variables whose declaration is directly
     * enclosed by the given element.
     *
     * @param declarer an element, typically a method, lambda, or initializer
     * @return the values of the effectively-final local variables declared directly in {@code
     *     declarer}; the empty map if there are none
     */
    public Map<VariableElement, Value> getFinalLocalValues(Element declarer) {
        Map<VariableElement, Value> result = finalLocalValuesByDeclarer.get(declarer);
        return result != null ? result : Collections.emptyMap();
    }

    /**
     * Returns true if the receiver of a method or constructor might not be fully initialized.
     *
     * @param methodDeclTree the declaration of the method or constructor
     * @return true if the receiver of a method or constructor might not be fully initialized
     */
    @Pure
    public boolean isNotFullyInitializedReceiver(MethodTree methodDeclTree) {
        return TreeUtils.isConstructor(methodDeclTree);
    }

    /**
     * Perform a org.checkerframework.dataflow analysis over a single class tree and its nested
     * classes.
     *
     * <p>This method does the bookkeeping that {@link
     * #canUseCachedFlowDependentType(ExpressionTree)} relies on: it counts the active analyses and
     * discards the cached types of expressions that the analysis may refine. It is final so that no
     * subclass can skip it; a subclass customizes the analysis by overriding {@link
     * #performFlowAnalysisForClassImpl(ClassTree)}.
     *
     * @param classTree the class to analyze
     */
    protected final void performFlowAnalysisForClass(ClassTree classTree) {
        flowAnalysisDepth++;
        try {
            if (fromExpressionTreeCache != null) {
                // The analysis may refine the types of flow-dependent trees that were cached
                // before it started, and the type arguments inferred from them.
                fromExpressionTreeCache.clear();
            }
            if (inferenceResultCache != null) {
                inferenceResultCache.clear();
            }
            clearNodeValueInferenceResults();
            clearFlowDependentParameterTypes();
            performFlowAnalysisForClassImpl(classTree);
        } finally {
            flowAnalysisDepth--;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>When no dataflow analysis is running, the refined types of the trees of all classes that
     * have been analyzed are final, and a class is analyzed before any of its trees are
     * type-checked; the cached types of the trees of a class that has not been analyzed yet are
     * discarded when its analysis starts.
     *
     * <p>While a class is analyzed, a cached type is used only for a tree that is evaluated before
     * the tree whose node the analysis is computing: a proper subexpression of that tree, or part
     * of the receiver or of an earlier argument of an enclosing invocation. The node of such a tree
     * was visited before the current node in the current pass, so its cached type was computed in
     * the current pass and not in an earlier one (see {@link
     * #canCacheFlowDependentType(ExpressionTree)}). The cached type of any other tree may be from
     * an earlier pass over a loop: for example, inferring the type arguments of {@code bar()} in
     * {@code foo(bar(), id(x))} also types the later argument {@code id(x)}, whose node has not
     * been visited yet. A backward analysis would need another rule.
     */
    @Override
    protected boolean canUseCachedFlowDependentType(ExpressionTree tree) {
        if (useFlow != everUseFlow) {
            return false;
        }
        return flowAnalysisDepth == 0 || isEvaluatedBeforeAnalyzedTree(tree);
    }

    /**
     * {@inheritDoc}
     *
     * <p>While a class is analyzed, the type of a tree is cached only when the analysis computes
     * the value of the tree's own node and the tree is its own type argument inference problem,
     * that is, not a poly expression whose type arguments are inferred together with an enclosing
     * invocation. Then its type depends only on its subexpressions, whose nodes have been visited
     * in the current pass, and the tree's own node recomputes its type at each visit. The type of
     * {@code bar()} in {@code foo(bar(), id(x))} depends on the type of {@code id(x)}, whose node
     * is visited after that of {@code bar()}.
     */
    @Override
    protected boolean canCacheFlowDependentType(ExpressionTree tree) {
        if (useFlow != everUseFlow) {
            return false;
        }
        if (flowAnalysisDepth == 0) {
            return true;
        }
        if (!isAnalyzingNodeOf(tree)) {
            return false;
        }
        TreePath path = getPath(tree);
        if (path == null) {
            return false;
        }
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isInferenceRoot =
                DefaultTypeArgumentInference.outerInference(tree, path.getParentPath()) == tree;
        return isInferenceRoot;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The analysis computes the value of a node in {@link
     * org.checkerframework.framework.flow.CFAbstractTransfer#getValueFromFactory}, which sets the
     * analysis's current tree for the duration of the computation and clears the reused results
     * before and after it.
     */
    @Override
    protected boolean isComputingNodeValue() {
        return analysis != null && analysis.isRunning() && analysis.getCurrentTree() != null;
    }

    /**
     * Returns the type of {@code tree} for the dataflow value of its node, computed as if {@code
     * tree} were not nested in another expression, or null if the value is computed from {@link
     * #getAnnotatedType(Tree)} as usual.
     *
     * <p>This applies to a diamond that does not create an anonymous class, has no poly expression
     * argument, and is inferred together with an enclosing invocation, such as {@code new Pair<>(a,
     * b)} in {@code Arrays.asList(new Pair<>(a, b), ...)}. Its type arguments come from that
     * invocation, but its primary annotations, which are all that a dataflow value keeps of its
     * type, do not; inferring the enclosing invocation for each such argument would take time
     * quadratic in the number of arguments. The underlying type of the result is not the one javac
     * infers, so the caller uses only its primary annotations.
     *
     * <p>The primary annotations of such a diamond are the same with and without the enclosing
     * inference: a test that compared them for every nested diamond in the Checker Framework's
     * tests and in a large project found no difference (see performance-notes.md and
     * framework/tests/standalone-diamond). That is not so for a generic method invocation, whose
     * return type can be a type variable that only the enclosing inference determines, nor for a
     * lambda, which has no type without its target, so neither may be a direct argument.
     *
     * @param tree a tree whose node's value is being computed
     * @return the type of {@code tree} inferred without its enclosing invocation, or null
     */
    @SuppressWarnings("interning:not.interned") // comparing trees for identity
    public @Nullable AnnotatedTypeMirror getStandaloneTypeForNodeValue(Tree tree) {
        if (!(tree instanceof NewClassTree)
                || !(typeArgumentInference instanceof DefaultTypeArgumentInference)
                || ((DefaultTypeArgumentInference) typeArgumentInference).isInferring()) {
            return null;
        }
        NewClassTree newClassTree = (NewClassTree) tree;
        if (!TreeUtils.isDiamondTree(newClassTree) || newClassTree.getClassBody() != null) {
            return null;
        }
        // Inferring newClassTree on its own must not change the type of any other tree, so its
        // inference problem must contain only newClassTree.  A poly expression joins the problem
        // of an enclosing expression only through a chain of poly expressions: outerInference
        // returns a standalone expression as its own root.  So a poly expression nested in a
        // standalone argument, such as make() in new Box<>(encrypt(make())), has its root within
        // that argument and is inferred the same either way, and it suffices to reject a poly
        // expression as a direct argument.
        for (ExpressionTree arg : newClassTree.getArguments()) {
            if (InferenceFactory.isPolyExpression(arg)) {
                return null;
            }
        }
        TreePath path = getPath(newClassTree);
        if (path == null
                || DefaultTypeArgumentInference.outerInference(newClassTree, path.getParentPath())
                        == newClassTree) {
            return null;
        }
        return ((DefaultTypeArgumentInference) typeArgumentInference)
                .inferStandalone(newClassTree, () -> getAnnotatedType(newClassTree));
    }

    /**
     * Returns true if the dataflow analysis is computing the value of a node of {@code tree}.
     *
     * @param tree an expression tree
     * @return true if the dataflow analysis is computing the value of a node of {@code tree}
     */
    private boolean isAnalyzingNodeOf(ExpressionTree tree) {
        if (!analysis.isRunning()) {
            return false;
        }
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isCurrent = analysis.getCurrentTree() == tree;
        return isCurrent;
    }

    /**
     * Returns true if {@code tree} is evaluated before the tree whose node the dataflow analysis is
     * computing, which is {@code analysis.getCurrentTree()} or else the tree of {@code
     * analysis.getCurrentNode()}: {@code tree} is a proper subexpression of that tree, or it is
     * part of the receiver or of an earlier argument of an invocation that has that tree in a later
     * argument. The search stops at an enclosing lambda, method, or class, whose body is another
     * control flow graph.
     *
     * @param tree an expression tree
     * @return true if {@code tree} is evaluated before the tree whose node the dataflow analysis is
     *     computing
     */
    private boolean isEvaluatedBeforeAnalyzedTree(ExpressionTree tree) {
        if (!analysis.isRunning()) {
            return false;
        }
        Tree current = analysis.getCurrentTree();
        if (current == null) {
            // The transfer function queries a type outside of getValueFromFactory.
            Node currentNode = analysis.getCurrentNode();
            current = currentNode == null ? null : currentNode.getTree();
        }
        if (current == null) {
            return false;
        }
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isSame = current == tree;
        if (isSame) {
            return false;
        }
        TreePath path = getPath(tree);
        if (path == null) {
            return false;
        }
        TreePath currentPath = null;
        Tree child = tree;
        for (TreePath p = path.getParentPath(); p != null; p = p.getParentPath()) {
            Tree leaf = p.getLeaf();
            if (isOtherControlFlowGraph(leaf)) {
                return false;
            }
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isCurrent = leaf == current;
            if (isCurrent) {
                return true;
            }
            int index = evaluationIndex(leaf, child);
            if (index >= 0) {
                if (currentPath == null) {
                    currentPath = getPath(current);
                    if (currentPath == null) {
                        return false;
                    }
                }
                Tree currentChild = childTowards(currentPath, leaf);
                if (currentChild != null) {
                    // leaf is the innermost invocation that contains both trees.
                    return evaluationIndex(leaf, currentChild) > index;
                }
            }
            child = leaf;
        }
        return false;
    }

    /**
     * Returns true if {@code tree} has its own control flow graph or is outside of any.
     *
     * @param tree a tree
     * @return true if {@code tree} is a lambda, method, or class
     */
    private static boolean isOtherControlFlowGraph(Tree tree) {
        return tree instanceof LambdaExpressionTree
                || tree instanceof MethodTree
                || tree instanceof ClassTree;
    }

    /**
     * Returns the position of {@code child} in the evaluation order of the receiver and the
     * arguments of the invocation {@code parent}.
     *
     * @param parent a tree
     * @param child a child of {@code parent}
     * @return the position of {@code child} in the evaluation order of the receiver, the arguments,
     *     and the artificial array of the variable arguments of {@code parent}, or -1 if {@code
     *     parent} is not a method invocation or a new class expression, or {@code child} is neither
     *     its receiver nor an argument
     */
    private static int evaluationIndex(Tree parent, Tree child) {
        List<? extends ExpressionTree> arguments;
        if (parent instanceof MethodInvocationTree) {
            MethodInvocationTree invocation = (MethodInvocationTree) parent;
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isReceiver = invocation.getMethodSelect() == child;
            if (isReceiver) {
                return 0;
            }
            arguments = invocation.getArguments();
        } else if (parent instanceof NewClassTree) {
            NewClassTree newClass = (NewClassTree) parent;
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isEnclosing = newClass.getEnclosingExpression() == child;
            if (isEnclosing) {
                return 0;
            }
            arguments = newClass.getArguments();
        } else {
            return -1;
        }
        for (int i = 0; i < arguments.size(); i++) {
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isArgument = arguments.get(i) == child;
            if (isArgument) {
                return i + 1;
            }
        }
        if (child instanceof NewArrayTree) {
            // The artificial array of the variable arguments, which the control flow graph
            // creates after all arguments.
            return arguments.size() + 1;
        }
        return -1;
    }

    /**
     * Returns the child of {@code ancestor} on {@code path}, within the control flow graph of the
     * leaf of {@code path}.
     *
     * @param path a path
     * @param ancestor a tree
     * @return the child of {@code ancestor} on {@code path}, or null if {@code ancestor} is not on
     *     {@code path} within the same control flow graph
     */
    private static @Nullable Tree childTowards(TreePath path, Tree ancestor) {
        Tree child = path.getLeaf();
        for (TreePath p = path.getParentPath(); p != null; p = p.getParentPath()) {
            Tree leaf = p.getLeaf();
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isAncestor = leaf == ancestor;
            if (isAncestor) {
                return child;
            }
            if (isOtherControlFlowGraph(leaf)) {
                return null;
            }
            child = leaf;
        }
        return null;
    }

    /**
     * Performs the dataflow analysis for {@link #performFlowAnalysisForClass}, which calls this
     * method between its bookkeeping. A subclass that does not run its own analysis, or runs it
     * only under some condition, overrides this method and not {@code performFlowAnalysisForClass},
     * which it cannot override.
     *
     * @param classTree the class to analyze
     */
    protected void performFlowAnalysisForClassImpl(ClassTree classTree) {
        if (flowResult == null) {
            this.regularExitStores = new IdentityHashMap<>();
            this.exceptionalExitStores = new IdentityHashMap<>();
            this.returnStatementStores = new IdentityHashMap<>();
            this.flowResult = new AnalysisResult<>(flowResultAnalysisCaches);
        }

        // no need to scan annotations
        if (classTree.getKind() == Tree.Kind.ANNOTATION_TYPE) {
            // Mark finished so that default annotations will be applied.
            scannedClasses.put(classTree, ScanState.FINISHED);
            return;
        }

        // class trees and their initial stores
        Queue<Pair<ClassTree, Store>> classQueue = new ArrayDeque<>();
        List<FieldInitialValue<Value>> fieldValues = new ArrayList<>();

        // No captured store for top-level classes.
        classQueue.add(Pair.of(classTree, null));

        while (!classQueue.isEmpty()) {
            Pair<ClassTree, Store> qel = classQueue.remove();
            ClassTree ct = qel.first;
            Store capturedStore = qel.second;
            scannedClasses.put(ct, ScanState.IN_PROGRESS);

            TreePath preTreePath = getVisitorTreePath();

            // Query the TreePathCacher directly, not AnnotatedTypeFactory#getPath, so that this
            // does not depend on visitorTreePath. The lookup is a cache hit when the class was
            // reached through the visitor (BaseTypeVisitor.visitClass records its path), is a
            // member of a class analyzed earlier in this loop (recorded below), or is declared in
            // a body analyzed earlier in this loop (the CFG builder records it). Searching the
            // compilation unit instead would cost O(file) per class, which is quadratic over a
            // file with many anonymous or local classes.
            TreePath classPath = checker.getTreePathCacher().getPath(this.getRoot(), ct);
            setVisitorTreePath(classPath);

            // start with the captured store as initialization store
            initializationStaticStore = capturedStore;
            initializationStore = capturedStore;

            // The store is null if the lambda is unreachable.
            Queue<Pair<LambdaExpressionTree, @Nullable Store>> lambdaQueue = new ArrayDeque<>();

            // Queue up classes (for top-level `while` loop) and methods (for within this `try`
            // construct); analyze top-level blocks and variable initializers as they are
            // encountered.
            try {
                List<CFGMethod> methods = new ArrayList<>();
                List<? extends Tree> members = ct.getMembers();
                if (!Ordering.from(sortVariablesFirst).isOrdered(members)) {
                    members = new ArrayList<>(members);
                    // Process variables before methods, so all field initializers are observed
                    // before the constructor is analyzed and reports uninitialized variables.
                    members.sort(sortVariablesFirst);
                }
                for (Tree m : members) {
                    switch (TreeUtils.getKindRecordAsClass(m)) {
                        case CLASS: // Including RECORD
                        case ANNOTATION_TYPE:
                        case INTERFACE:
                        case ENUM:
                            // Visit inner and nested class trees.
                            // TODO: Use no store for them? What can be captured?
                            if (classPath != null
                                    && checker.getTreePathCacher().getCachedPath(m) == null) {
                                // A member's path extends the class path by one step.
                                checker.getTreePathCacher().addPath(m, new TreePath(classPath, m));
                            }
                            classQueue.add(Pair.of((ClassTree) m, capturedStore));
                            break;
                        case METHOD:
                            MethodTree mt = (MethodTree) m;

                            // Skip abstract and native methods because they have no body.
                            Set<Modifier> flags = mt.getModifiers().getFlags();
                            if (flags.contains(Modifier.ABSTRACT)
                                    || flags.contains(Modifier.NATIVE)) {
                                break;
                            }
                            // Abstract methods in an interface have a null body but do not have an
                            // ABSTRACT flag.
                            if (mt.getBody() == null) {
                                break;
                            }

                            // Wait with scanning the method until all other members
                            // have been processed.
                            CFGMethod method = new CFGMethod(mt, ct);
                            methods.add(method);
                            break;
                        case VARIABLE:
                            VariableTree vt = (VariableTree) m;
                            ExpressionTree initializer = vt.getInitializer();
                            AnnotatedTypeMirror declaredType = getAnnotatedTypeLhs(vt);
                            Value declaredValue = analysis.createAbstractValue(declaredType);
                            FieldAccess fieldExpr =
                                    (FieldAccess) JavaExpression.fromVariableTree(vt);
                            // analyze initializer if present
                            if (initializer != null) {
                                boolean isStatic =
                                        vt.getModifiers().getFlags().contains(Modifier.STATIC);
                                ControlFlowGraph cfg =
                                        analyze(
                                                classQueue,
                                                lambdaQueue,
                                                new CFGStatement(vt, ct),
                                                fieldValues,
                                                null,
                                                true,
                                                true,
                                                isStatic,
                                                capturedStore);
                                postAnalyzeWithBodyPath(cfg);
                                Value initializerValue = flowResult.getValue(initializer);
                                if (initializerValue != null) {
                                    fieldValues.add(
                                            new FieldInitialValue<>(
                                                    fieldExpr, declaredValue, initializerValue));
                                    break;
                                }
                            }
                            fieldValues.add(
                                    new FieldInitialValue<>(fieldExpr, declaredValue, null));
                            break;
                        case BLOCK:
                            BlockTree b = (BlockTree) m;
                            ControlFlowGraph cfg =
                                    analyze(
                                            classQueue,
                                            lambdaQueue,
                                            new CFGStatement(b, ct),
                                            fieldValues,
                                            null,
                                            true,
                                            true,
                                            b.isStatic(),
                                            capturedStore);
                            postAnalyzeWithBodyPath(cfg);
                            break;
                        default:
                            assert false : "Unexpected member: " + m.getKind();
                            break;
                    }
                }

                // Now analyze all methods.
                // TODO: at this point, we don't have any information about
                // fields of superclasses.
                for (CFGMethod method : methods) {
                    performFlowAnalysisForMethod(
                            ct, method, classQueue, fieldValues, capturedStore);
                }

                while (!lambdaQueue.isEmpty()) {
                    Pair<LambdaExpressionTree, @Nullable Store> lambdaPair = lambdaQueue.remove();
                    MethodTree mt =
                            (MethodTree)
                                    TreePathUtil.enclosingOfKind(
                                            getPath(lambdaPair.first), Tree.Kind.METHOD);
                    ControlFlowGraph cfg =
                            analyze(
                                    classQueue,
                                    lambdaQueue,
                                    new CFGLambda(lambdaPair.first, ct, mt),
                                    fieldValues,
                                    null,
                                    false,
                                    false,
                                    false,
                                    lambdaPair.second);
                    postAnalyzeWithBodyPath(cfg);
                }

                // By convention, we store the static initialization store as the regular exit
                // store of the class node, so that it can later be used to check
                // that all fields are initialized properly.
                // See InitializationVisitor.visitClass().
                if (initializationStaticStore == null) {
                    regularExitStores.put(ct, emptyStore);
                } else {
                    regularExitStores.put(ct, initializationStaticStore);
                }
            } finally {
                setVisitorTreePath(preTreePath);
            }

            scannedClasses.put(ct, ScanState.FINISHED);
        }
    }

    /**
     * Analyzes {@code method} and all lambdas contained within it.
     *
     * @param classTree class tree containing {@code method}
     * @param method method to analyze
     * @param classQueue classes found within {@code method} are added to this queue
     * @param fieldValues the abstract values for all fields of the same class
     * @param capturedStore the input Store to use
     */
    private void performFlowAnalysisForMethod(
            ClassTree classTree,
            CFGMethod method,
            Queue<Pair<ClassTree, @Nullable Store>> classQueue,
            List<FieldInitialValue<Value>> fieldValues,
            @Nullable Store capturedStore) {
        // Each value is a list containing one element for each `return` statement in the lambda
        // (which is the map key).
        Map<LambdaExpressionTree, List<AnnotationMirrorSet>> lambdaToResultTypes = new HashMap<>();
        Map<LambdaExpressionTree, ControlFlowGraph> lambdaToCFG = new HashMap<>();
        ControlFlowGraph methodCFG = null;
        MethodTree methodTree = method.getMethod();

        boolean isConstructor = TreeUtils.isConstructor(method.getMethod());

        // Analyze `method` and all lambdas contained in `method` until the type of the lambda
        // result expressions do not change.
        // The types of the variables declared using `var` that are computed from now on, which
        // are those at this index of varTypesInOrder and later, are computed again if the method
        // is analyzed again.
        int varTypesBefore = varTypesInOrder.size();
        while (true) {
            Queue<Pair<ClassTree, @Nullable Store>> classQueueInMethod = new ArrayDeque<>();
            Queue<Pair<LambdaExpressionTree, @Nullable Store>> lambdaQueueInMethod =
                    new ArrayDeque<>();
            methodCFG =
                    analyze(
                            classQueueInMethod,
                            lambdaQueueInMethod,
                            method,
                            fieldValues,
                            methodCFG,
                            isConstructor,
                            /* updateInitializationStore= */ false,
                            /* isStatic= */ false,
                            capturedStore);
            // Without the analysis of the method, the result types of its lambdas do not change,
            // so they need not be computed.
            boolean analysisSkipped = flowAnalysisSkippedMethods.contains(methodTree);
            boolean anyLambdaResultChanged = false;
            while (!lambdaQueueInMethod.isEmpty()) {
                Pair<LambdaExpressionTree, @Nullable Store> lambdaPair =
                        lambdaQueueInMethod.remove();
                LambdaExpressionTree lambda = lambdaPair.first;
                ControlFlowGraph cfgLambda =
                        analyze(
                                classQueueInMethod,
                                lambdaQueueInMethod,
                                new CFGLambda(lambda, classTree, methodTree),
                                fieldValues,
                                lambdaToCFG.get(lambda),
                                /* isInitializationCode= */ false,
                                /* updateInitializationStore= */ false,
                                /* isStatic= */ false,
                                lambdaPair.second);
                lambdaToCFG.put(lambda, cfgLambda);
                if (analysisSkipped || isVoidLambda(lambda)) {
                    // The result types of a void lambda cannot change the types in the method.
                    continue;
                }

                List<AnnotationMirrorSet> returnedExpressionAnnos =
                        CollectionsPlume.mapList(
                                tree -> getAnnotatedType(tree).getAnnotations(),
                                TreeUtils.getReturnedExpressions(lambda));
                List<AnnotationMirrorSet> prevReturnedExpressionAnnos =
                        lambdaToResultTypes.get(lambda);
                if (prevReturnedExpressionAnnos == null
                        || !prevReturnedExpressionAnnos.equals(returnedExpressionAnnos)) {
                    anyLambdaResultChanged = true;
                }
                lambdaToResultTypes.put(lambda, returnedExpressionAnnos);
            }

            if (!anyLambdaResultChanged) {
                classQueue.addAll(classQueueInMethod);
                break; // Done with this method.
            } else {
                if (fromExpressionTreeCache != null) {
                    // If one cache is not null, then neither are the others.
                    fromExpressionTreeCache.clear();
                    fromMemberTreeCache.clear();
                    fromTypeTreeCache.clear();
                }
                // The type of a variable declared using `var` in a lambda can have been computed
                // by the inference of an enclosing invocation before the lambda was analyzed.
                List<VariableTree> computed =
                        varTypesInOrder.subList(varTypesBefore, varTypesInOrder.size());
                for (VariableTree varTree : computed) {
                    varTypes.remove(varTree);
                    removeFromElementCaches(TreeUtils.elementFromDeclaration(varTree));
                }
                computed.clear();
                // The type of a parameter of an implicitly typed lambda is inferred from the
                // enclosing expression, whose type can depend on the result types of lambdas.
                for (LambdaExpressionTree lambda : lambdaToCFG.keySet()) {
                    if (TreeUtils.isImplicitlyTypedLambda(lambda)) {
                        for (VariableTree param : lambda.getParameters()) {
                            removeFromElementCaches(TreeUtils.elementFromDeclaration(param));
                        }
                    }
                }
            }
        }
        postAnalyzeWithBodyPath(methodCFG);
        lambdaToCFG.values().forEach(this::postAnalyzeWithBodyPath);
    }

    /**
     * Returns true if the function type of {@code lambda} has a void return type.
     *
     * @param lambda a lambda expression
     * @return true if the function type of {@code lambda} has a void return type
     */
    private boolean isVoidLambda(LambdaExpressionTree lambda) {
        return TypesUtils.findFunctionType(TreeUtils.typeOf(lambda), processingEnv)
                        .getReturnType()
                        .getKind()
                == TypeKind.VOID;
    }

    /** Sorts a list of trees with the variables first. */
    private final Comparator<Tree> sortVariablesFirst =
            (t1, t2) -> {
                boolean variable1 = t1 instanceof VariableTree;
                boolean variable2 = t2 instanceof VariableTree;
                if (variable1 && !variable2) {
                    return -1;
                } else if (!variable1 && variable2) {
                    return 1;
                } else {
                    return 0;
                }
            };

    /**
     * The methods of the current compilation unit whose dataflow analysis was skipped, because
     * {@link #isFlowAnalysisRedundant} returned true for them. Compared by reference.
     */
    private final Set<MethodTree> flowAnalysisSkippedMethods =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Returns true if the dataflow analysis of {@code method} cannot refine any type: every value
     * and every store that the analysis would compute contains no more information than the
     * declared types and the values that {@link #addRedundantFlowAnalysisValues} supplies. The
     * analysis of such a method, and of the lambdas in it, is skipped.
     *
     * <p>An override must return false if the transfer functions of the analysis have another
     * effect, such as reporting an error. It must also return false for a method that has a
     * postcondition: a skipped method has no exit stores, so its postconditions are not checked.
     *
     * <p>This method is only called for a method that is not a constructor, that has no captured
     * store, and whose initial store has no values of final local variables of an enclosing method,
     * and not with {@code -Acfgviz} or {@code -Aflowdotdir}.
     *
     * <p>{@link FlowRefinementSources} implements an override.
     *
     * @param method the method that is about to be analyzed
     * @param fieldValues the abstract values of the fields of the class of {@code method}
     * @return true if the dataflow analysis of {@code method} cannot refine any type
     */
    protected boolean isFlowAnalysisRedundant(
            CFGMethod method, List<FieldInitialValue<Value>> fieldValues) {
        return false;
    }

    /**
     * Adds the values that the dataflow analysis of {@code cfg} computes to {@code nodeValues}, for
     * a method or a lambda whose analysis is skipped because {@link #isFlowAnalysisRedundant}
     * returned true. An override supplies the values that are more precise than the declared types,
     * such as the values of local variables in a type system whose local variables have the top
     * type by default.
     *
     * @param cfg the control flow graph whose analysis is skipped
     * @param nodeValues the values of the nodes of {@code cfg}
     */
    protected void addRedundantFlowAnalysisValues(
            ControlFlowGraph cfg, IdentityHashMap<Node, Value> nodeValues) {}

    /**
     * Returns true if the dataflow analysis of {@code ast} is skipped.
     *
     * @param ast the AST that is about to be analyzed
     * @param fieldValues the abstract values of the fields of the class of {@code ast}
     * @param isInitializationCode whether {@code ast} is a field initializer, an initializer block,
     *     or a constructor
     * @param capturedStore the store of the captured variables, if any
     * @return true if the dataflow analysis of {@code ast} is skipped
     */
    private boolean skipFlowAnalysis(
            UnderlyingAST ast,
            List<FieldInitialValue<Value>> fieldValues,
            boolean isInitializationCode,
            @Nullable Store capturedStore) {
        // The analysis of initialization code updates the initialization store, a captured store
        // can have refined values, and the CFG visualizer shows the stores of the analysis.
        if (isInitializationCode || capturedStore != null || handleCFGViz) {
            return false;
        }
        /* NO-AFU
        // Whole-program inference records the types that the transfer functions see.
        if (getWholeProgramInference() != null) {
          return false;
        }
        */
        if (ast.getKind() == UnderlyingAST.Kind.LAMBDA) {
            MethodTree enclosingMethod = ((CFGLambda) ast).getEnclosingMethod();
            return enclosingMethod != null && flowAnalysisSkippedMethods.contains(enclosingMethod);
        }
        if (ast.getKind() != UnderlyingAST.Kind.METHOD) {
            return false;
        }
        CFGMethod method = (CFGMethod) ast;
        if (flowAnalysisSkippedMethods.contains(method.getMethod())) {
            return true;
        }
        // The initial store of a method contains the values of the effectively final local
        // variables of its enclosing methods.
        if (!finalLocalValuesByDeclarer.isEmpty()) {
            for (Element e = TreeUtils.elementFromDeclaration(method.getMethod());
                    e != null;
                    e = e.getEnclosingElement()) {
                if (finalLocalValuesByDeclarer.containsKey(e)) {
                    return false;
                }
            }
        }
        if (!isFlowAnalysisRedundant(method, fieldValues)) {
            return false;
        }
        flowAnalysisSkippedMethods.add(method.getMethod());
        return true;
    }

    /**
     * Returns true if {@code path}'s leaf is (by reference) the given {@code tree}.
     *
     * @param path a tree path
     * @param tree a tree
     * @return true if {@code path}'s leaf is {@code tree}
     */
    @SuppressWarnings("interning:not.interned") // reference equality on AST nodes is intended
    private static boolean treePathLeafIs(TreePath path, Tree tree) {
        return path.getLeaf() == tree;
    }

    /**
     * Analyze the AST {@code ast} and store the result. Additional operations that should be
     * performed after analysis should be implemented in {@link #postAnalyze(ControlFlowGraph)}.
     *
     * @param classQueue the queue for encountered class trees and their initial stores
     * @param lambdaQueue the queue for encountered lambda expression trees and their initial stores
     * @param ast the AST to analyze
     * @param fieldValues the abstract values for all fields of the same class
     * @param cfg control flow graph to use; if null, one will be created and returned
     * @param isInitializationCode are we analyzing a (static/non-static) initializer block of a
     *     class
     * @param updateInitializationStore should the initialization store be updated
     * @param isStatic are we analyzing a static construct
     * @param capturedStore the input Store to use for captured variables, e.g. in a lambda
     * @return the control flow graph for {@code ast}, which is {@code cfg} if {@code cfg} is
     *     non-null
     * @see #postAnalyze(org.checkerframework.dataflow.cfg.ControlFlowGraph)
     */
    protected ControlFlowGraph analyze(
            Queue<Pair<ClassTree, @Nullable Store>> classQueue,
            Queue<Pair<LambdaExpressionTree, @Nullable Store>> lambdaQueue,
            UnderlyingAST ast,
            List<FieldInitialValue<Value>> fieldValues,
            @Nullable ControlFlowGraph cfg,
            boolean isInitializationCode,
            boolean updateInitializationStore,
            boolean isStatic,
            @Nullable Store capturedStore) {
        boolean builtCfg = cfg == null;
        if (cfg == null) {
            // Prime the cache with this method body's path, built in O(1) from the enclosing class
            // path, so the getPath(root, code) lookups below (in CFCFGBuilder.build, and when the
            // visitor path is set before performAnalysis) are cache hits rather than an O(members)
            // scan from the compilation-unit root -- which, once per body, is quadratic over a
            // class with many methods. A method body path is an unambiguous two-step extension of
            // the class path (class -> method -> body). A lambda body path is a one-step extension
            // of the lambda's path, which was recorded when the lambda was queued (below).
            // Initializers (rarer) fall through to the normal lookup.
            if (ast.getKind() == UnderlyingAST.Kind.METHOD) {
                UnderlyingAST.CFGMethod cfgMethod = (UnderlyingAST.CFGMethod) ast;
                TreePath classPath = getVisitorTreePath();
                Tree body = cfgMethod.getCode();
                if (classPath != null
                        && body != null
                        && treePathLeafIs(classPath, cfgMethod.getClassTree())) {
                    checker.getTreePathCacher()
                            .addPath(
                                    body,
                                    new TreePath(
                                            new TreePath(classPath, cfgMethod.getMethod()), body));
                }
            } else if (ast.getKind() == UnderlyingAST.Kind.LAMBDA) {
                CFGLambda cfgLambda = (CFGLambda) ast;
                TreePath lambdaPath =
                        checker.getTreePathCacher().getCachedPath(cfgLambda.getLambdaTree());
                Tree body = cfgLambda.getCode();
                if (lambdaPath != null
                        && body != null
                        && checker.getTreePathCacher().getCachedPath(body) == null) {
                    checker.getTreePathCacher().addPath(body, new TreePath(lambdaPath, body));
                }
            }
            cfg = CFCFGBuilder.build(this.getRoot(), ast, checker, this, processingEnv);
            if (ignoreDeadCode) {
                cfg.getAllNodes(this::isIgnoredExceptionType)
                        .forEach(node -> {
                            if (node.getTree() != null) {
                                reachableNodes.add(node.getTree());
                            }
                        });
            }
        }
        if (skipFlowAnalysis(ast, fieldValues, isInitializationCode, capturedStore)) {
            if (builtCfg) {
                // Record which nodes belong to which tree; there are no stores.
                IdentityHashMap<Node, Value> redundantValues = new IdentityHashMap<>();
                addRedundantFlowAnalysisValues(cfg, redundantValues);
                flowResult.combine(
                        new AnalysisResult<Value, Store>(
                                redundantValues,
                                new IdentityHashMap<>(),
                                cfg.getTreeLookup(),
                                cfg.getPostfixNodeLookup(),
                                Collections.emptyMap()));
            }
        } else {
            boolean isLambda = ast.getKind() == UnderlyingAST.Kind.LAMBDA;
            if (isLambda) {
                analyzedLambdaParameters =
                        parametersOfEnclosingLambdas(((CFGLambda) ast).getLambdaTree());
            }
            try {
                performAnalysis(
                        ast,
                        fieldValues,
                        cfg,
                        isInitializationCode,
                        updateInitializationStore,
                        isStatic,
                        capturedStore);
            } finally {
                if (isLambda) {
                    analyzedLambdaParameters = Collections.emptySet();
                    clearFlowDependentParameterTypes();
                }
            }
        }
        queueDeclaredClassesAndLambdas(classQueue, lambdaQueue, ast, cfg);
        return cfg;
    }

    /**
     * Runs the dataflow analysis on {@code cfg} and stores the result.
     *
     * @param ast the AST to analyze
     * @param fieldValues the abstract values for all fields of the same class
     * @param cfg the control flow graph of {@code ast}
     * @param isInitializationCode are we analyzing a (static/non-static) initializer block of a
     *     class
     * @param updateInitializationStore should the initialization store be updated
     * @param isStatic are we analyzing a static construct
     * @param capturedStore the input Store to use for captured variables, e.g. in a lambda
     */
    private void performAnalysis(
            UnderlyingAST ast,
            List<FieldInitialValue<Value>> fieldValues,
            ControlFlowGraph cfg,
            boolean isInitializationCode,
            boolean updateInitializationStore,
            boolean isStatic,
            @Nullable Store capturedStore) {
        if (isInitializationCode) {
            Store initStore = !isStatic ? initializationStore : initializationStaticStore;
            if (initStore != null) {
                // we have already seen initialization code and analyzed it, and
                // the analysis ended with the store initStore.
                // use it to start the next analysis.
                transfer.setFixedInitialStore(initStore);
            } else {
                transfer.setFixedInitialStore(capturedStore);
            }
        } else {
            transfer.setFixedInitialStore(capturedStore);
        }
        // Point the visitor path at the body being analyzed. getPath() -- used by, e.g.,
        // type-argument inference triggered during the analysis below -- uses visitorTreePath as a
        // search-start hint. performFlowAnalysisForClass sets it to the enclosing *class*, so a
        // lookup for a tree inside this body rescans the whole class subtree, which is quadratic
        // in the number of members. The body's path was just cached by CFCFGBuilder.build above,
        // so this is a cache hit; query the cacher directly (not getPath) so this does not itself
        // depend on visitorTreePath. Restored in the finally so the class path is back in place
        // for the rest of performFlowAnalysisForClass.
        TreePath prevVisitorTreePath = getVisitorTreePath();
        setVisitorTreePath(checker.getTreePathCacher().getPath(this.getRoot(), ast.getCode()));
        try {
            analysis.performAnalysis(cfg, fieldValues);
        } finally {
            setVisitorTreePath(prevVisitorTreePath);
        }
        AnalysisResult<Value, Store> result = analysis.getResult();

        // store result
        flowResult.combine(result);
        // Maintain the by-declarer index of final local values in step with flowResult.
        for (Map.Entry<VariableElement, Value> e : result.getFinalLocalValues().entrySet()) {
            Element declarer = e.getKey().getEnclosingElement();
            if (declarer != null) {
                finalLocalValuesByDeclarer
                        .computeIfAbsent(declarer, k -> new HashMap<>(4))
                        .put(e.getKey(), e.getValue());
            }
        }
        if (ast.getKind() == UnderlyingAST.Kind.METHOD) {
            // store exit store (for checking postconditions)
            CFGMethod mast = (CFGMethod) ast;
            MethodTree method = mast.getMethod();
            Store regularExitStore = analysis.getRegularExitStore();
            if (regularExitStore != null) {
                regularExitStores.put(method, regularExitStore);
            }
            Store exceptionalExitStore = analysis.getExceptionalExitStore();
            if (exceptionalExitStore != null) {
                exceptionalExitStores.put(method, exceptionalExitStore);
            }
            returnStatementStores.put(method, analysis.getReturnStatementStores());
        } else if (ast.getKind() == UnderlyingAST.Kind.ARBITRARY_CODE) {
            CFGStatement block = (CFGStatement) ast;
            Store regularExitStore = analysis.getRegularExitStore();
            if (regularExitStore != null) {
                regularExitStores.put(block.getCode(), regularExitStore);
            }
            Store exceptionalExitStore = analysis.getExceptionalExitStore();
            if (exceptionalExitStore != null) {
                exceptionalExitStores.put(block.getCode(), exceptionalExitStore);
            }
        } else if (ast.getKind() == UnderlyingAST.Kind.LAMBDA) {
            // TODO: Postconditions?

            CFGLambda block = (CFGLambda) ast;
            Store regularExitStore = analysis.getRegularExitStore();
            if (regularExitStore != null) {
                regularExitStores.put(block.getCode(), regularExitStore);
            }
            Store exceptionalExitStore = analysis.getExceptionalExitStore();
            if (exceptionalExitStore != null) {
                exceptionalExitStores.put(block.getCode(), exceptionalExitStore);
            }
        } else {
            assert false : "Unexpected AST kind: " + ast.getKind();
        }

        if (isInitializationCode && updateInitializationStore) {
            Store newInitStore = analysis.getRegularExitStore();
            if (!isStatic) {
                initializationStore = newInitStore;
            } else {
                initializationStaticStore = newInitStore;
            }
        }
    }

    /**
     * Adds the classes and the lambdas that are declared in {@code cfg} to the queues.
     *
     * @param classQueue the queue for encountered class trees and their initial stores
     * @param lambdaQueue the queue for encountered lambda expression trees and their initial stores
     * @param ast the AST that {@code cfg} was built for
     * @param cfg the control flow graph of {@code ast}
     */
    private void queueDeclaredClassesAndLambdas(
            Queue<Pair<ClassTree, @Nullable Store>> classQueue,
            Queue<Pair<LambdaExpressionTree, @Nullable Store>> lambdaQueue,
            UnderlyingAST ast,
            ControlFlowGraph cfg) {
        List<ClassTree> declaredClasses = cfg.getDeclaredClasses();
        List<LambdaExpressionTree> declaredLambdas = cfg.getDeclaredLambdas();
        if (!declaredClasses.isEmpty() || !declaredLambdas.isEmpty()) {
            // Record the path of each class and lambda declared in this body, by a search that
            // starts at the body, so that their analysis (performFlowAnalysisForClassImpl, and
            // the lambda body lookup above) finds the paths in the cache instead of searching the
            // compilation unit for them: that search costs O(file) per class or lambda, which is
            // quadratic over a file with many anonymous classes, local classes, or lambdas.
            TreePath bodyPath = checker.getTreePathCacher().getPath(this.getRoot(), ast.getCode());
            if (bodyPath != null) {
                for (ClassTree cls : declaredClasses) {
                    checker.getTreePathCacher().getPath(bodyPath, cls);
                }
                for (LambdaExpressionTree lambda : declaredLambdas) {
                    checker.getTreePathCacher().getPath(bodyPath, lambda);
                }
            }
        }
        // add classes declared in CFG
        for (ClassTree cls : declaredClasses) {
            classQueue.add(Pair.of(cls, getStoreBefore(cls)));
        }
        // add lambdas declared in CFG
        for (LambdaExpressionTree lambda : declaredLambdas) {
            lambdaQueue.add(Pair.of(lambda, getStoreBefore(lambda)));
        }
    }

    /**
     * Calls {@link #postAnalyze(ControlFlowGraph)} for {@code cfg}, with the visitor tree path set
     * to the analyzed code.
     *
     * @param cfg a CFG that has been analyzed
     */
    private void postAnalyzeWithBodyPath(ControlFlowGraph cfg) {
        runWithBodyVisitorPath(cfg, () -> postAnalyze(cfg));
    }

    /**
     * Runs {@code action} with the visitor tree path set to the code of {@code cfg}, as {@link
     * #analyze} does for the analysis itself. Without it, a path lookup made by {@code action}
     * resolves against whatever path the visitor last set, fails, and {@link
     * AnnotatedTypeFactory#getPath} caches that failure for the rest of the compilation unit.
     *
     * @param cfg a CFG that has been analyzed
     * @param action the action to run
     */
    protected final void runWithBodyVisitorPath(ControlFlowGraph cfg, Runnable action) {
        TreePath prevPath = getVisitorTreePath();
        setVisitorTreePath(
                checker.getTreePathCacher()
                        .getPath(this.getRoot(), cfg.getUnderlyingAST().getCode()));
        try {
            action.run();
        } finally {
            setVisitorTreePath(prevPath);
        }
    }

    /**
     * Returns true if {@code typeMirror} is an exception type that should be ignored.
     *
     * @param typeMirror an exception type
     * @return true if {@code typeMirror} is an exception type that should be ignored
     */
    public boolean isIgnoredExceptionType(TypeMirror typeMirror) {
        return false;
    }

    /**
     * Perform any additional operations on a CFG. Called once per CFG, after the CFG has been
     * analyzed by {@link #analyze(Queue, Queue, UnderlyingAST, List, ControlFlowGraph, boolean,
     * boolean, boolean, CFAbstractStore)}. If the CFG is analyzed more than once, this method is
     * still only called one time after the last time the CFG is analyzed. This method can be used
     * to initialize additional state or to perform any analyzes that are easier to perform on the
     * CFG instead of the AST.
     *
     * <p>This implementation type-checks the method invocations that the CFG synthesized for
     * conversions, see {@link BaseTypeVisitor#checkSyntheticMethodInvocations}, and visualizes the
     * CFG if requested.
     *
     * @param cfg the CFG
     * @see #analyze(Queue, Queue, UnderlyingAST, List, ControlFlowGraph, boolean, boolean, boolean,
     *     CFAbstractStore)
     */
    protected void postAnalyze(ControlFlowGraph cfg) {
        checker.getVisitor().checkSyntheticMethodInvocations(cfg);
        handleCFGViz(cfg);
    }

    /** True if handling CFG visualization is necessary. */
    private final boolean handleCFGViz;

    /**
     * Handle the visualization of the CFG, if necessary.
     *
     * @param cfg the CFG
     */
    protected void handleCFGViz(ControlFlowGraph cfg) {
        if (handleCFGViz) {
            getCFGVisualizer().visualizeWithAction(cfg, cfg.getEntryBlock(), analysis);
        }
    }

    /**
     * Returns the type of the left-hand side of an assignment without applying local variable
     * defaults to type variables.
     *
     * <p>The type variables that are types of local variables are defaulted to top so that they can
     * be refined by dataflow. When these types are used as context during type argument inference,
     * this default is too conservative. So this method is used instead of {@link
     * GenericAnnotatedTypeFactory#getAnnotatedTypeLhs(Tree)}.
     *
     * <p>{@link
     * org.checkerframework.framework.util.typeinference8.types.InferenceFactory#assignedToVariable(AnnotatedTypeFactory,
     * Tree)} explains why a different type is used.
     *
     * @param lhsTree left-hand side of an assignment
     * @return AnnotatedTypeMirror of {@code lhsTree}
     */
    public AnnotatedTypeMirror getAnnotatedTypeLhsNoTypeVarDefault(Tree lhsTree) {
        boolean old = this.shouldDefaultTypeVarLocals;
        shouldDefaultTypeVarLocals = false;
        try {
            return getAnnotatedTypeLhs(lhsTree);
        } finally {
            this.shouldDefaultTypeVarLocals = old;
        }
    }

    /**
     * Whether {@link #getAnnotatedTypeLhs(Tree)} is running right now. This can be used by
     * subclasses whenever the type of expression differs depending on whether it occurs on the
     * left- or right-hand side of an assignment (e.g., in the presence of type refinements or for
     * uninitialized fields in the Initialization Checker.)
     *
     * @see #isComputingAnnotatedTypeMirrorOfLhs()
     */
    private boolean computingAnnotatedTypeMirrorOfLhs = false;

    /**
     * Returns whether {@link #getAnnotatedTypeLhs(Tree)} is running right now. This controls which
     * hierarchies' qualifiers are changed based on the receiver type and the declared annotations
     * for a field.
     *
     * @return whether {@link #getAnnotatedTypeLhs(Tree)} is running right now
     * @see #getAnnotatedTypeLhs(Tree)
     */
    public boolean isComputingAnnotatedTypeMirrorOfLhs() {
        return computingAnnotatedTypeMirrorOfLhs;
    }

    /**
     * Returns the type of a JavaExpression {@code expr} if it were evaluated before a tree {@code
     * tree}.
     *
     * <p>This is used by {@link BaseTypeVisitor#visitMethodInvocation(MethodInvocationTree, Void)}
     * to check the preconditions of method calls.
     *
     * @param expr the expression to type
     * @param tree a tree
     * @return the type of {@code expr} if it were evaluated before tree {@code tree}
     */
    public AnnotatedTypeMirror getAnnotatedTypeBefore(JavaExpression expr, ExpressionTree tree) {
        Store store = getStoreBefore(tree);
        Value value = null;
        if (CFAbstractStore.canInsertJavaExpression(expr)) {
            value = store.getValue(expr);
        }
        Set<? extends AnnotationMirror> annos = null;
        if (value != null) {
            annos = value.getAnnotations();
        } else {
            // If there is no information in the store (possible if e.g., no refinement
            // of the field has occurred), use top instead of automatically
            // issuing a warning. This is not perfectly precise: for example,
            // if jeExpr is a field it would be more precise to use the field's
            // declared type rather than top. However, doing so would be unsound
            // in at least three circumstances where the type of the field depends
            // on the type of the receiver: (1) all fields in Nullness Checker,
            // because of possibility that the receiver is under initialization,
            // (2) polymorphic fields, and (3) fields whose type is a type variable.
            // Using top here instead means that the method is always sound;
            // a subclass can then override it with a more precise implementation.
            annos = getQualifierHierarchy().getTopAnnotations();
        }

        AnnotatedTypeMirror res = AnnotatedTypeMirror.createType(expr.getType(), this, false);
        res.addAnnotations(annos);
        return res;
    }

    /**
     * Returns the type of a left-hand side of an assignment.
     *
     * <p>The default implementation returns the type without considering dataflow type refinement.
     * Subclass can override this method and add additional logic for computing the type of a LHS.
     *
     * @param lhsTree left-hand side of an assignment
     * @return AnnotatedTypeMirror of {@code lhsTree}
     */
    public AnnotatedTypeMirror getAnnotatedTypeLhs(Tree lhsTree) {
        AnnotatedTypeMirror res = getAnnotatedTypeWithoutFlow(lhsTree);
        // A field declaration initializer assigns to an implicit this.field.
        // Viewpoint-adapt the field's declared type to the enclosing class just as
        // for an explicit member access, against a use of the class.
        if (viewpointAdapter != null && lhsTree instanceof VariableTree) {
            VariableElement field = TreeUtils.elementFromDeclaration((VariableTree) lhsTree);
            if (field.getKind().isField() && !ElementUtils.isStatic(field)) {
                TypeElement enclosingType = (TypeElement) field.getEnclosingElement();
                AnnotatedTypeMirror adapted = res.shallowCopy();
                viewpointAdapter.viewpointAdaptMember(
                        getAnnotatedType(enclosingType).asUse(), field, adapted);
                res = adapted;
            }
        }
        return res;
    }

    /**
     * Returns the type of a left-hand side of an assignment without flow-sensitive refinement. For
     * the declaration of a field, this is the declared type, whereas {@link #getAnnotatedTypeLhs}
     * viewpoint-adapts it to the enclosing class.
     *
     * @param lhsTree left-hand side of an assignment
     * @return the type of {@code lhsTree} without flow-sensitive refinement
     */
    /*package-private*/ AnnotatedTypeMirror getAnnotatedTypeWithoutFlow(Tree lhsTree) {
        boolean oldUseFlow = useFlow;
        boolean oldShouldCache = shouldCache;
        boolean oldComputingAnnotatedTypeMirrorOfLhs = computingAnnotatedTypeMirrorOfLhs;
        useFlow = false;
        // Don't cache the result because getAnnotatedType(lhsTree) could
        // be called from elsewhere and would expect flow-sensitive type refinements.
        shouldCache = false;
        computingAnnotatedTypeMirrorOfLhs = true;

        try {
            return getAnnotatedTypeLhsWithoutFlow(lhsTree, oldShouldCache);
        } finally {
            // In case computing the type crashed, restore the state: the next compilation unit
            // uses this type factory, too.
            useFlow = oldUseFlow;
            shouldCache = oldShouldCache;
            computingAnnotatedTypeMirrorOfLhs = oldComputingAnnotatedTypeMirrorOfLhs;
        }
    }

    /**
     * Computes the type of a left-hand side of an assignment, after {@link #getAnnotatedTypeLhs}
     * has disabled flow-sensitive refinement and caching.
     *
     * @param lhsTree left-hand side of an assignment
     * @param oldShouldCache the value of {@link #shouldCache} before {@link #getAnnotatedTypeLhs}
     *     disabled caching; it is restored for a variable declared using {@code var}
     * @return AnnotatedTypeMirror of {@code lhsTree}
     */
    private AnnotatedTypeMirror getAnnotatedTypeLhsWithoutFlow(
            Tree lhsTree, boolean oldShouldCache) {
        AnnotatedTypeMirror res;
        switch (lhsTree.getKind()) {
            case VARIABLE:
                VariableTree varTree = (VariableTree) lhsTree;
                boolean isVarTree = TreeUtils.isVariableTreeDeclaredUsingVar(varTree);
                if (isVarTree) {
                    // If this variable is declared using `var`, re-enable caching to avoid
                    // re-computing the initializer expression type.
                    shouldCache = oldShouldCache;
                }
                res = getAnnotatedType(lhsTree);
                // Value of shouldCache no longer used below, so no need to reset.
                break;
            case IDENTIFIER:
                Element elt = TreeUtils.elementFromTree(lhsTree);
                if (elt != null) {
                    Tree decl = declarationFromElement(elt);
                    if (decl instanceof VariableTree
                            && TreeUtils.isVariableTreeDeclaredUsingVar((VariableTree) decl)) {
                        // If this identifier accesses a variable that was declared using `var`,
                        // re-enable caching to avoid re-computing the initializer expression type.
                        shouldCache = oldShouldCache;
                    }
                }
                res = getAnnotatedType(lhsTree);
                // Value of shouldCache no longer used below, so no need to reset.
                break;
            case MEMBER_SELECT:
            case ARRAY_ACCESS:
                res = getAnnotatedType(lhsTree);
                break;
            case PARENTHESIZED:
                res = getAnnotatedTypeLhs(TreeUtils.withoutParens((ExpressionTree) lhsTree));
                break;
            default:
                if (TreeUtils.isTypeTree(lhsTree)) {
                    // lhsTree is a type tree at the pseudo assignment of a returned expression to
                    // declared return type.
                    res = getAnnotatedType(lhsTree);
                } else {
                    throw new BugInCF(
                            "GenericAnnotatedTypeFactory: Unexpected tree passed to"
                                    + " getAnnotatedTypeLhs. lhsTree: "
                                    + lhsTree
                                    + " Tree.Kind: "
                                    + lhsTree.getKind());
                }
        }
        return res;
    }

    /**
     * As long as everUseFlow is true, always enable flow refinement for the receiver. This method
     * is an implementation detail and visible inside the package only. See the comment in this
     * testcase for more details framework/tests/viewpointtest/TestGetAnnotatedLhs.java.
     *
     * @see #getAnnotatedType(Tree)
     * @see #getAnnotatedTypeLhs(Tree)
     * @param tree an expression tree
     * @return the refined type of the expression tree
     */
    /*package-private*/ AnnotatedTypeMirror getAnnotatedTypeWithReceiverRefinement(Tree tree) {
        boolean oldUseFlow = useFlow;
        useFlow = everUseFlow;
        try {
            return getAnnotatedType(tree);
        } finally {
            useFlow = oldUseFlow;
        }
    }

    /**
     * The types of the variables declared using {@code var}, and of the pattern variables without a
     * type tree, in the current compilation unit, as computed by {@link #getVarType}. A null value
     * means that the type of the variable is javac's type. The types are frozen; {@link
     * #getVarType} returns copies. This is part of the semantics of the type system, not a cache:
     * it is used whether or not types are cached. Use {@link #recordVarType} to add an entry.
     */
    private final IdentityHashMap<VariableTree, @Nullable AnnotatedTypeMirror> varTypes =
            new IdentityHashMap<>();

    /** The keys of {@link #varTypes}, in the order in which they were added. */
    private final List<VariableTree> varTypesInOrder = new ArrayList<>();

    /**
     * {@inheritDoc}
     *
     * <p>While the dataflow analysis computes the node of an expression from whose type the type of
     * a variable declared using {@code var} is computed, this records the type of the variable,
     * unless it has already been recorded; see {@link #getVarType}. The refined values of the
     * subexpressions of the expression are available only while the analysis computes its node.
     */
    @Override
    public AnnotatedTypeMirror getAnnotatedType(Tree tree) {
        AnnotatedTypeMirror type = super.getAnnotatedType(tree);
        if (useFlow == everUseFlow && TreeUtils.isExpressionTree(tree) && !isInferring()) {
            ExpressionTree expr = TreeUtils.withoutParens((ExpressionTree) tree);
            if (isAnalyzingNodeOf(expr)) {
                recordVarTypesComputedFrom(expr, type);
            }
        }
        return type;
    }

    /**
     * Records the types of the variables declared using {@code var} whose types are computed from
     * {@code expr}, if they have not been recorded yet: the variable whose initializer is {@code
     * expr}, the variable of the enhanced {@code for} loop whose expression is {@code expr}, or the
     * pattern variables in the patterns matched against {@code expr}, the operand of an {@code
     * instanceof} or the selector of a {@code switch}.
     *
     * @param expr an expression tree without enclosing parentheses, whose node the dataflow
     *     analysis is computing
     * @param type the type of {@code expr}; not modified
     */
    @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
    private void recordVarTypesComputedFrom(ExpressionTree expr, AnnotatedTypeMirror type) {
        TreePath path = getPath(expr);
        if (path == null || path.getParentPath() == null) {
            return;
        }
        Pair<Tree, Tree> enclosing = TreePathUtil.enclosingNonParen(path);
        Tree parent = enclosing.first;
        // expr, possibly in parentheses
        Tree child = enclosing.second;
        if (parent instanceof VariableTree) {
            VariableTree varTree = (VariableTree) parent;
            if (varTree.getInitializer() == child
                    && TreeUtils.isVariableTreeDeclaredUsingVar(varTree)
                    && !varTypes.containsKey(varTree)) {
                recordVarType(varTree, TypeFromMemberVisitor.varTypeFromSourceType(type, this));
            }
        } else if (parent instanceof EnhancedForLoopTree) {
            EnhancedForLoopTree loop = (EnhancedForLoopTree) parent;
            VariableTree loopVariable = loop.getVariable();
            if (loop.getExpression() == child
                    && TreeUtils.isVariableTreeDeclaredUsingVar(loopVariable)
                    && !varTypes.containsKey(loopVariable)) {
                recordVarType(
                        loopVariable,
                        TypeFromMemberVisitor.varTypeFromSourceType(
                                getIterableElementType(expr, type), this));
            }
        } else if (parent instanceof InstanceOfTree) {
            InstanceOfTree instanceOf = (InstanceOfTree) parent;
            if (instanceOf.getExpression() == child) {
                recordPatternVarTypes(InstanceOfUtils.getPattern(instanceOf), type);
            }
        } else {
            List<? extends CaseTree> cases = null;
            if (parent instanceof SwitchTree) {
                SwitchTree switchTree = (SwitchTree) parent;
                cases = switchTree.getExpression() == child ? switchTree.getCases() : null;
            } else if (TreeUtils.isSwitchExpression(parent)) {
                cases =
                        SwitchExpressionUtils.getExpression(parent) == child
                                ? SwitchExpressionUtils.getCases(parent)
                                : null;
            }
            if (cases != null) {
                for (CaseTree caseTree : cases) {
                    // The labels are the patterns of pattern case labels and the expressions of
                    // constant case labels.
                    for (Tree label : CaseUtils.getLabels(caseTree)) {
                        recordPatternVarTypes(label, type);
                    }
                }
            }
        }
    }

    /**
     * Records the types of the pattern variables declared using {@code var}, or without a type
     * tree, in {@code pattern}, if it is a record pattern, unless they have already been recorded.
     * The type of such a variable is computed from the type of a record component, whose type
     * arguments are inferred from {@code operandType} if the record pattern does not write them.
     *
     * @param pattern a pattern, a case label, or null
     * @param operandType the type of the value that {@code pattern} is matched against; not
     *     modified
     */
    private void recordPatternVarTypes(@Nullable Tree pattern, AnnotatedTypeMirror operandType) {
        if (pattern == null || !TreeUtils.isDeconstructionPatternTree(pattern)) {
            return;
        }
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitVariable(VariableTree variableTree, Void p) {
                if ((variableTree.getType() == null
                                || TreeUtils.isVariableTreeDeclaredUsingVar(variableTree))
                        && !varTypes.containsKey(variableTree)) {
                    recordVarType(
                            variableTree,
                            TypeFromMemberVisitor.varTypeFromSourceType(
                                    AnnotatedTypes.getRecordComponentType(
                                            GenericAnnotatedTypeFactory.this,
                                            variableTree,
                                            operandType),
                                    GenericAnnotatedTypeFactory.this));
                }
                return super.visitVariable(variableTree, p);
            }
        }.scan(pattern, null);
    }

    /**
     * Records {@code type} as the type of {@code varTree}, a variable declared using {@code var},
     * unless a type has already been recorded for it. A computation of a type can record the type
     * of the same variable, as when it computes the type of the initializer while the dataflow
     * analysis computes its node; the type recorded first is kept.
     *
     * @param varTree a variable declared using {@code var}
     * @param type the type of {@code varTree}, which {@link #varTypes} takes ownership of and
     *     freezes, or null if the type of {@code varTree} is javac's type
     */
    private void recordVarType(VariableTree varTree, @Nullable AnnotatedTypeMirror type) {
        if (!varTypes.containsKey(varTree)) {
            if (type != null) {
                type.freeze();
            }
            varTypes.put(varTree, type);
            varTypesInOrder.add(varTree);
        }
    }

    /**
     * Returns the type of {@code varTree}, a variable declared using {@code var} or a pattern
     * variable without a type tree, as computed from the type from which javac computes its type:
     * the type of its initializer, the element type of the expression of an enhanced {@code for}
     * loop, or the type of the record component that a pattern variable is bound to. It is the type
     * that was recorded while the dataflow analysis computed the node of that expression for the
     * first time, or, if the type of the variable is requested before that, the type that {@code
     * computeType} computes, with flow refinement at that time. The same type is returned for every
     * later request in the compilation unit, whether or not types are cached, so that a variable
     * has one type, as if it were written in the declaration. The exception is a method that is
     * analyzed again because the result types of its lambdas changed: the types computed during its
     * analysis are computed again, as the inference of an invocation can compute the type of a
     * variable in a lambda before the lambda is analyzed. {@code BaseTypeVisitor} checks that the
     * type from which it is computed when the analysis has finished is compatible with it, as for a
     * declaration with an explicit type: that type can be different, for example after a later pass
     * over a loop.
     *
     * @param varTree a variable declared using {@code var} or a pattern variable without a type
     *     tree
     * @param computeType computes the type of {@code varTree}, which the caller does not retain, or
     *     returns null if the type of {@code varTree} is javac's type
     * @return the type of {@code varTree}, which the caller may modify, or null if the type of
     *     {@code varTree} is javac's type
     */
    /*package-private*/ @Nullable AnnotatedTypeMirror getVarType(
            VariableTree varTree, Supplier<@Nullable AnnotatedTypeMirror> computeType) {
        if (!varTypes.containsKey(varTree)) {
            boolean oldUseFlow = useFlow;
            useFlow = everUseFlow;
            try {
                recordVarType(varTree, computeType.get());
            } finally {
                useFlow = oldUseFlow;
            }
        }
        AnnotatedTypeMirror type = varTypes.get(varTree);
        return type == null ? null : type.deepCopy();
    }

    /**
     * Returns true if the type recorded for {@code varTree}, a variable whose type is computed by
     * {@link #getVarType}, has the annotations of the type computed from {@code sourceType}: the
     * type of its initializer, the element type of the expression of an enhanced {@code for} loop,
     * or the type of the record component that a pattern variable is bound to. The annotations of
     * the type arguments, enclosing types, and other components of the types are compared, as well
     * as the primary annotations. Then only the primary annotations of {@code sourceType} need to
     * be checked against the type of the variable, whose primary annotations are defaulted rather
     * than recorded. The underlying types are not compared, as a captured type variable is a new
     * one each time {@code sourceType} is computed.
     *
     * @param varTree a variable
     * @param sourceType the type from which the type of {@code varTree} is computed, as computed
     *     when the analysis has finished; not modified
     * @return true if the type of {@code varTree} is computed by {@link #getVarType} and the type
     *     recorded for it has the annotations of the type computed from {@code sourceType}
     */
    public boolean isVarTypeOf(VariableTree varTree, AnnotatedTypeMirror sourceType) {
        AnnotatedTypeMirror recordedType = varTypes.get(varTree);
        if (recordedType == null) {
            return false;
        }
        // The comparison only reads the types, so it does not need an independent copy.
        AnnotatedTypeMirror type = TypeFromMemberVisitor.upperBoundOfCaptures(sourceType, this);
        return sameAnnotationsComparer.visit(recordedType, type, null);
    }

    /** Compares the annotations of two types, including those of enclosing types. */
    private final SameAnnotationsComparer sameAnnotationsComparer = new SameAnnotationsComparer();

    /**
     * Compares the annotations of two types computed from the same expression, the source of the
     * type of a variable declared using {@code var} (see {@link #isVarTypeOf}): the type of the
     * variable and the type computed when the analysis has finished. If their annotations are the
     * same, the type of the initializer is a subtype of the type of the variable, and the check is
     * redundant.
     *
     * <p>The annotations of enclosing types are compared, as they determine the types of members.
     * The underlying types are not compared, as a captured type variable is a new one each time the
     * type of the initializer is computed; their kinds are. Two types of the same expression have
     * the same structure, but lists of component types of different lengths are not the same, so
     * that a difference in structure does not skip the check.
     *
     * <p>{@link AnnotatedTypeMirror#equals} is not suitable, in either direction:
     *
     * <ul>
     *   <li>It ignores the enclosing types of declared types. For {@code var x = polyInner(s)} in a
     *       loop, where {@code polyInner} returns {@code Outer<@PolyNull String>.Inner} and {@code
     *       s} becomes null in a later pass, the Java type of the initializer is the declared
     *       return type in every pass, and only the annotation of the enclosing type argument
     *       changes. {@code equals} would skip the check, which is unsound.
     *   <li>It compares the underlying types. Without caching, the type of the initializer {@code
     *       r.wildcardField} of type {@code List<? extends @Lost Object>} has a new captured type
     *       variable each time it is computed. {@code equals} would require the check, which fails
     *       because {@code @Lost} is not a subtype of itself.
     * </ul>
     *
     * <p>A comparison by subtyping, such as {@link StructuralEqualityComparer}, has the second
     * problem for any qualifier that is not a subtype of itself.
     *
     * <p>This is not a general equality of annotated types.
     */
    private static class SameAnnotationsComparer extends EqualityAtmComparer {

        /** Creates a SameAnnotationsComparer. */
        SameAnnotationsComparer() {}

        @Override
        protected Boolean scan(
                List<? extends AnnotatedTypeMirror> types1,
                List<? extends AnnotatedTypeMirror> types2,
                Void p) {
            if (types1.size() != types2.size()) {
                return false;
            }
            return super.scan(types1, types2, p);
        }

        @Override
        protected boolean compare(
                @Nullable AnnotatedTypeMirror type1, @Nullable AnnotatedTypeMirror type2) {
            if (type1 == type2) {
                return true;
            }
            if (type1 == null || type2 == null) {
                return false;
            }
            return type1.getKind() == type2.getKind() && arePrimaryAnnosEqual(type1, type2);
        }

        @Override
        public Boolean visitDeclared_Declared(
                AnnotatedDeclaredType type1, AnnotatedDeclaredType type2, Void p) {
            if (visited.contains(type1, type2)) {
                return visited.getResult(type1, type2);
            }
            Boolean result = super.visitDeclared_Declared(type1, type2, p);
            AnnotatedDeclaredType enclosing1 = type1.getEnclosingType();
            AnnotatedDeclaredType enclosing2 = type2.getEnclosingType();
            if (enclosing1 == null || enclosing2 == null) {
                return reduce(enclosing1 == null && enclosing2 == null, result);
            }
            return scanAndReduce(enclosing1, enclosing2, p, result);
        }
    }

    /**
     * Returns the type of a varargs array of a method invocation or a constructor invocation.
     * Returns null only if private field {@code useFlow} is false.
     *
     * @param tree a method invocation or a constructor invocation
     * @return AnnotatedTypeMirror of varargs array for a method or constructor invocation {@code
     *     tree}; returns null if private field {@code useFlow} is false
     */
    public @Nullable AnnotatedTypeMirror getAnnotatedTypeVarargsArray(Tree tree) {
        if (!useFlow) {
            return null;
        }

        // Get the synthetic NewArray tree that dataflow creates as the last argument of a call to a
        // vararg method. Do this by getting the MethodInvocationNode to which "tree" maps. The last
        // argument node of the MethodInvocationNode stores the synthetic NewArray tree.
        List<Node> args;
        switch (tree.getKind()) {
            case METHOD_INVOCATION:
                args = getFirstNodeOfKindForTree(tree, MethodInvocationNode.class).getArguments();
                break;
            case NEW_CLASS:
                args = getFirstNodeOfKindForTree(tree, ObjectCreationNode.class).getArguments();
                break;
            default:
                throw new BugInCF("Unexpected kind of tree: " + tree);
        }

        assert !args.isEmpty() : "Arguments are empty";
        Node varargsArray = args.get(args.size() - 1);
        Tree varargsArrayTree = varargsArray.getTree();
        // The synthetic vararg array tree (created during CFG construction) is not part of the
        // compilation unit, so getPath -- called when defaulting its type just below -- would
        // rescan the whole unit to (fail to) find it. That is O(unit) per vararg call and therefore
        // quadratic over a file of vararg calls. Register the array's path under the call site so
        // the lookup is a cache hit instead. The call tree's own path is cheap here: the vararg
        // call is being visited, so it is on or just above the current visitor path.
        if (varargsArrayTree != null) {
            TreePath callPath = getPath(tree);
            if (callPath != null) {
                setPathForArtificialTree(
                        varargsArrayTree, new TreePath(callPath, varargsArrayTree));
            }
        }
        AnnotatedTypeMirror varargtype = getAnnotatedType(varargsArrayTree);
        return varargtype;
    }

    /**
     * Returns the type of {@code v + 1} or {@code v - 1} where {@code v} is the expression in the
     * postfixed increment or decrement expression.
     *
     * @param tree a postfixed increment or decrement tree
     * @return AnnotatedTypeMirror of a right-hand side of an assignment for unary operation
     */
    public AnnotatedTypeMirror getAnnotatedTypeRhsUnaryAssign(UnaryTree tree) {
        if (!useFlow) {
            return getAnnotatedType(tree);
        }
        BinaryTree binaryTree = flowResult.getPostfixBinaryTree(tree);
        return getAnnotatedType(binaryTree);
    }

    @Override
    protected ParameterizedExecutableType constructorFromUse(
            NewClassTree tree, boolean inferTypeArgs) {
        ParameterizedExecutableType mType = super.constructorFromUse(tree, inferTypeArgs);
        AnnotatedExecutableType method = mType.executableType;
        dependentTypesHelper.atConstructorInvocation(method, tree);
        return mType;
    }

    @Override
    protected void constructorFromUsePreSubstitution(
            NewClassTree tree, AnnotatedExecutableType type, boolean resolvePolyQuals) {
        if (resolvePolyQuals) {
            poly.resolve(tree, type);
        }
    }

    @Override
    public AnnotatedTypeMirror getMethodReturnType(MethodTree m) {
        AnnotatedTypeMirror returnType = super.getMethodReturnType(m);
        dependentTypesHelper.atMethodBody(returnType, m);
        return returnType;
    }

    @Override
    public void addDefaultAnnotations(AnnotatedTypeMirror type) {
        addAnnotationsFromDefaultForType(null, type);
        typeAnnotator.visit(type, null);
        defaults.annotate((Element) null, type);
    }

    /**
     * Removes all primary annotations on a copy of the type and calculates the default annotations
     * that apply to the copied type, without type refinements.
     *
     * @param tree tree where the type is used
     * @param type type to determine the defaulted version for
     * @return the annotated type mirror with default annotations
     */
    public AnnotatedTypeMirror getDefaultAnnotations(Tree tree, AnnotatedTypeMirror type) {
        AnnotatedTypeMirror copy = type.deepCopy();
        copy.removeAnnotations(type.getAnnotationsField());
        addComputedTypeAnnotationsWithoutFlow(tree, copy);
        return copy;
    }

    /**
     * A helper method to add computed type annotations to a type without using flow information.
     *
     * <p>This method is final; override {@link #addComputedTypeAnnotations(Tree,
     * AnnotatedTypeMirror)} instead.
     *
     * @param tree an AST node
     * @param type the type obtained from tree
     * @see #addComputedTypeAnnotations(Tree, AnnotatedTypeMirror)
     */
    protected final void addComputedTypeAnnotationsWithoutFlow(
            Tree tree, AnnotatedTypeMirror type) {
        boolean oldUseflow = useFlow;
        useFlow = false;
        try {
            addComputedTypeAnnotations(tree, type);
        } finally {
            useFlow = oldUseflow;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>This method adds defaults and flow-sensitive type refinements.
     *
     * @see #addComputedTypeAnnotationsWithoutFlow(Tree, AnnotatedTypeMirror)
     */
    @Override
    protected void addComputedTypeAnnotations(Tree tree, AnnotatedTypeMirror type) {
        if (this.getRoot() == null && ajavaTypes.isParsing()) {
            return;
        }
        assert this.getRoot() != null
                : "GenericAnnotatedTypeFactory.addComputedTypeAnnotations: "
                        + " root needs to be set when used on trees; factory: "
                        + this.getClass();

        String thisClass = null;
        String treeString = null;
        if (debug) {
            thisClass = this.getClass().getSimpleName();
            if (thisClass.endsWith("AnnotatedTypeFactory")) {
                thisClass =
                        thisClass.substring(
                                0, thisClass.length() - "AnnotatedTypeFactory".length());
            }
            treeString = TreeUtils.toStringTruncated(tree, 60);
            log(
                    "%s GATF.addComputedTypeAnnotations#1(%s, %s, %s)%n",
                    thisClass, treeString, type, this.useFlow);
        }
        boolean isExpressionTree = TreeUtils.isExpressionTree(tree);
        if (!isExpressionTree) {
            // Don't apply defaults to expressions. Their types may be computed from subexpressions
            // in treeAnnotator.
            addAnnotationsFromDefaultForType(TreeUtils.elementFromTree(tree), type);
            if (debug) {
                log("%s GATF.addComputedTypeAnnotations#2(%s, %s)%n", thisClass, treeString, type);
            }
        }
        applyQualifierParameterDefaults(tree, type);
        if (debug) {
            log("%s GATF.addComputedTypeAnnotations#3(%s, %s)%n", thisClass, treeString, type);
        }
        addNullMatchingComponentAnnotations(tree, type);
        treeAnnotator.visit(tree, type);
        if (debug) {
            log(
                    "%s GATF.addComputedTypeAnnotations#4(%s, %s)%n  treeAnnotator=%s%n",
                    thisClass, treeString, type, treeAnnotator);
        }
        if (isExpressionTree) {
            // If a tree annotator did not add a type, add the DefaultForUse default.
            addAnnotationsFromDefaultForType(TreeUtils.elementFromTree(tree), type);
            if (debug) {
                log("%s GATF.addComputedTypeAnnotations#5(%s, %s)%n", thisClass, treeString, type);
            }
        }
        typeAnnotator.visit(type, null);
        if (debug) {
            log(
                    "%s GATF.addComputedTypeAnnotations#6(%s, %s)%n  typeAnnotator=%s%n",
                    thisClass, treeString, type, typeAnnotator);
        }
        defaults.annotate(tree, type);
        if (debug) {
            log("%s GATF.addComputedTypeAnnotations#7(%s, %s)%n", thisClass, treeString, type);
        }

        if (this.useFlow) {
            Value inferred = getInferredValueFor(tree);
            if (inferred != null) {
                applyInferredAnnotations(type, inferred);
                if (debug) {
                    log(
                            "%s GATF.addComputedTypeAnnotations#8(%s, %s), inferred=%s%n",
                            thisClass, treeString, type, inferred);
                }
            }
        }
        if (debug) {
            log(
                    "%s GATF.addComputedTypeAnnotations#9(%s, %s, %s) done%n",
                    thisClass, treeString, type, this.useFlow);
        }
    }

    /**
     * If {@code tree} is the declaration or a use of a pattern variable whose pattern is nested in
     * a record pattern and matches every value of its record component (see {@link
     * AnnotatedTypes#getNullMatchingComponentType}), gives {@code type} the qualifiers of the
     * record component, in every hierarchy in which the declaration of the variable does not write
     * a qualifier. The variable is bound without a test, as by an assignment, so its type is that
     * of the component rather than the default for a pattern variable. A dependent type qualifier
     * is not used, because its expression is only valid in the record, and neither is a qualifier
     * that is not permitted on a local variable. {@code type} may already contain default
     * annotations, which this method replaces.
     *
     * <p>If the variable is declared with a type variable as its type and the record component is
     * an unannotated use of that type variable, or is bounded by one, as a captured type variable
     * can be, then {@code type} is an unannotated use of the type variable, too.
     *
     * @param tree an AST node
     * @param type the type of {@code tree}; is side-effected by this method
     */
    private void addNullMatchingComponentAnnotations(Tree tree, AnnotatedTypeMirror type) {
        Tree bindingVariable = null;
        if (tree instanceof VariableTree) {
            if (ElementUtils.isBindingVariable(
                    TreeUtils.elementFromDeclaration((VariableTree) tree))) {
                bindingVariable = tree;
            }
        } else if (tree instanceof IdentifierTree) {
            Element elt = TreeUtils.elementFromUse((IdentifierTree) tree);
            if (elt != null && ElementUtils.isBindingVariable(elt)) {
                bindingVariable = declarationFromElement(elt);
            }
        }
        if (!(bindingVariable instanceof VariableTree)) {
            return;
        }
        VariableTree bindingVariableTree = (VariableTree) bindingVariable;
        AnnotatedTypeMirror componentType =
                AnnotatedTypes.getNullMatchingComponentType(this, bindingVariableTree);
        if (componentType == null) {
            return;
        }
        // The type of a variable declared using `var` is not written. VariableTree#getType returns
        // null for such a variable on some javac versions.
        AnnotatedTypeMirror explicitType =
                bindingVariableTree.getType() == null
                                || TreeUtils.isVariableTreeDeclaredUsingVar(bindingVariableTree)
                        ? null
                        : fromElement(TreeUtils.elementFromDeclaration(bindingVariableTree));
        // As for a variable declared using `var`, a captured type variable stands for its upper
        // bound.
        AnnotatedTypeMirror valueType =
                TypeFromMemberVisitor.upperBoundOfCaptures(componentType, this);
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            if (explicitType != null && explicitType.hasAnnotationInHierarchy(top)) {
                continue;
            }
            AnnotationMirror componentAnno = valueType.getEffectiveAnnotationInHierarchy(top);
            if (componentAnno == null
                    || !defaults.permittedAtLocation(
                            componentAnno, TypeUseLocation.LOCAL_VARIABLE)) {
                continue;
            }
            // The bottom qualifier is more precise than the type variable.
            if (!AnnotationUtils.areSame(componentAnno, qualHierarchy.getBottomAnnotation(top))
                    && isBoundedByUnannotatedUse(componentType, type, top)) {
                type.removeAnnotationInHierarchy(top);
            } else if (!dependentTypesHelper.isExpressionAnno(componentAnno)) {
                type.replaceAnnotation(componentAnno);
            }
        }
    }

    /**
     * Returns true if {@code typeVar} is a type variable and {@code componentType} is a use of it
     * without a qualifier in the hierarchy of {@code top}, or is a type variable, such as a
     * captured type variable, with such an upper bound. Then a value of {@code componentType} is a
     * value of the type variable, whereas the effective annotation of {@code componentType} is that
     * of the bound of the type variable.
     *
     * <p>This is not a subtype test, because the bounds of the type of a pattern variable are not
     * annotated yet when this method is called.
     *
     * @param componentType the type of a record component
     * @param typeVar the type of a pattern variable
     * @param top the top qualifier of a hierarchy
     * @return true if {@code componentType} is, or is bounded by, a use of the type variable {@code
     *     typeVar} without a qualifier in the hierarchy of {@code top}
     */
    private boolean isBoundedByUnannotatedUse(
            AnnotatedTypeMirror componentType, AnnotatedTypeMirror typeVar, AnnotationMirror top) {
        if (typeVar.getKind() != TypeKind.TYPEVAR) {
            return false;
        }
        TypeVariable typeVarTM = (TypeVariable) typeVar.getUnderlyingType();
        AnnotatedTypeMirror bound = componentType;
        while (bound.getKind() == TypeKind.TYPEVAR && !bound.hasAnnotationInHierarchy(top)) {
            AnnotatedTypeVariable boundVar = (AnnotatedTypeVariable) bound;
            if (TypesUtils.areSame(boundVar.getUnderlyingType(), typeVarTM)) {
                return true;
            }
            bound = boundVar.getUpperBound();
        }
        return false;
    }

    /**
     * Flow analysis will be performed if all of the following are true.
     *
     * <ul>
     *   <li>{@code tree} is a {@link ClassTree}
     *   <li>Flow analysis has not already been performed on {@code tree}
     * </ul>
     *
     * @param classTree the tree to check and possibly perform flow analysis on
     */
    protected void performFlowAnalysisForClassOnce(ClassTree classTree) {
        // For performance reasons, we require that getAnnotatedType is called
        // on the ClassTree before it's called on any code contained in the class,
        // so that we can perform flow analysis on the class.  Previously we
        // used TreePath.getPath to find enclosing classes, but that call
        // alone consumed more than 10% of execution time.  See
        // BaseTypeVisitor.visitClass for the call to getAnnotatedType that
        // triggers analysis.
        if (!scannedClasses.containsKey(classTree)) {
            performFlowAnalysisForClass(classTree);
        }
    }

    /**
     * Returns the inferred value (by the org.checkerframework.dataflow analysis) for a given tree.
     *
     * @param tree the tree
     * @return the value for the tree, if one has been computed by dataflow. If no value has been
     *     computed, null is returned (this does not mean that no value will ever be computed for
     *     the given tree).
     */
    public @Nullable Value getInferredValueFor(Tree tree) {
        if (tree == null) {
            throw new BugInCF(
                    "GenericAnnotatedTypeFactory.getInferredValueFor called with null tree");
        }
        if (!analysis.isRunning() && flowResult == null) {
            // When parsing stub or ajava files, the analysis is not running (it has not yet
            // started), and flowResult is null (no analysis has occurred). Instead of attempting to
            // find a non-existent inferred type, return null.
            return null;
        }
        Value as = null;
        if (analysis.isRunning()) {
            as = analysis.getValue(tree);
        }
        if (as == null) {
            as = flowResult.getValue(tree);
        }
        return as;
    }

    /**
     * Applies the annotations inferred by the org.checkerframework.dataflow analysis to the type
     * {@code type}.
     *
     * @param type the type to modify
     * @param inferred the inferred annotations to apply
     */
    protected void applyInferredAnnotations(AnnotatedTypeMirror type, Value inferred) {
        inferredTypesApplier.applyInferredType(
                type, inferred.getAnnotations(), inferred.getUnderlyingType());
    }

    /**
     * Applies defaults for types in a class with an qualifier parameter.
     *
     * <p>Within a class with {@code @HasQualifierParameter}, types with that class default to the
     * polymorphic qualifier rather than the typical default. Local variables with a type that has a
     * qualifier parameter are initialized to the type of their initializer, rather than the default
     * for local variables.
     *
     * @param tree a Tree whose type is {@code type}
     * @param type where the defaults are applied
     */
    protected void applyQualifierParameterDefaults(Tree tree, AnnotatedTypeMirror type) {
        applyQualifierParameterDefaults(TreeUtils.elementFromTree(tree), type);
    }

    /**
     * Applies defaults for types in a class with an qualifier parameter.
     *
     * <p>Within a class with {@code @HasQualifierParameter}, types with that class default to the
     * polymorphic qualifier rather than the typical default. Local variables with a type that has a
     * qualifier parameter are initialized to the type of their initializer, rather than the default
     * for local variables.
     *
     * @param elt an Element whose type is {@code type}
     * @param type where the defaults are applied
     */
    protected void applyQualifierParameterDefaults(
            @Nullable Element elt, AnnotatedTypeMirror type) {
        if (elt == null) {
            return;
        }
        switch (elt.getKind()) {
            case CONSTRUCTOR:
            case METHOD:
            case FIELD:
            case RESOURCE_VARIABLE:
            case EXCEPTION_PARAMETER:
            case LOCAL_VARIABLE:
            case PARAMETER:
                break;
            default:
                return;
        }

        applyLocalVariableQualifierParameterDefaults(elt, type);

        TypeElement enclosingClass = ElementUtils.enclosingTypeElement(elt);
        AnnotationMirrorSet tops;
        if (enclosingClass != null) {
            tops = getQualifierParameterHierarchies(enclosingClass);
        } else {
            return;
        }
        if (tops.isEmpty()) {
            return;
        }
        AnnotationMirrorSet polyWithQualParam = new AnnotationMirrorSet();
        for (AnnotationMirror top : tops) {
            AnnotationMirror poly = qualHierarchy.getPolymorphicAnnotation(top);
            if (poly != null) {
                polyWithQualParam.add(poly);
            }
        }
        new TypeAnnotator(this) {
            @Override
            public Void visitDeclared(AnnotatedDeclaredType type, Void aVoid) {
                if (type.getUnderlyingType().asElement().equals(enclosingClass)) {
                    type.addMissingAnnotations(polyWithQualParam);
                }
                return super.visitDeclared(type, aVoid);
            }
        }.visit(type);
    }

    /**
     * Defaults local variables with types that have a qualifier parameter to the type of their
     * initializer, if an initializer is present. Does nothing for local variables with no
     * initializer.
     *
     * @param elt an Element whose type is {@code type}
     * @param type where the defaults are applied
     */
    private void applyLocalVariableQualifierParameterDefaults(
            Element elt, AnnotatedTypeMirror type) {
        if (!ElementUtils.isLocalVariable(elt)
                || getQualifierParameterHierarchies(type).isEmpty()
                || variablesUnderInitialization.contains(elt)) {
            return;
        }

        Tree declTree = declarationFromElement(elt);
        if (!(declTree instanceof VariableTree)) {
            return;
        }

        ExpressionTree initializer = ((VariableTree) declTree).getInitializer();
        if (initializer == null) {
            return;
        }

        VariableElement variableElt = (VariableElement) elt;
        variablesUnderInitialization.add(variableElt);
        AnnotatedTypeMirror initializerType = null;
        if (shouldCache) {
            initializerType = initializerCache.get(initializer);
        }
        if (initializerType == null) {
            // When this method is called by getAnnotatedTypeLhs, flow is turned off.
            // Turn it back on so the type of the initializer is the refined type.
            boolean oldUseFlow = useFlow;
            useFlow = everUseFlow;
            try {
                initializerType = getAnnotatedType(initializer);
            } finally {
                useFlow = oldUseFlow;
            }
        }

        AnnotationMirrorSet qualParamTypes = new AnnotationMirrorSet();
        for (AnnotationMirror initializerAnnotation : initializerType.getAnnotationsField()) {
            if (hasQualifierParameterInHierarchy(
                    type, qualHierarchy.getTopAnnotation(initializerAnnotation))) {
                qualParamTypes.add(initializerAnnotation);
            }
        }

        type.addMissingAnnotations(qualParamTypes);
        variablesUnderInitialization.remove(variableElt);
        if (shouldCache) {
            initializerCache.put(initializer, initializerType);
        }
    }

    /**
     * Cache used exclusively during stub parsing to memoize the primary defaults of parameter-less
     * declared types (like {@code java.lang.Object}). It does not contain the supertypes of a
     * class, which get their defaults in the scope of the class.
     *
     * <p>Standard factory caches are disabled during parsing to prevent caching partially loaded
     * stub annotations. This targeted cache bridges the performance gap by preventing heavy
     * redundant processing, and is explicitly cleared when parsing completes to ensure no
     * incomplete state leaks into the main type-checking phase.
     */
    protected final IdentityHashMap<Element, AnnotationMirrorSet> parsePhasePrimaryDefaultsCache =
            new IdentityHashMap<>();

    @Override
    public void clearParsePhaseCache() {
        parsePhasePrimaryDefaultsCache.clear();
    }

    /**
     * To add annotations to the type of method or constructor parameters, add a {@link
     * TypeAnnotator} using {@link #createTypeAnnotator()} and see the comment in {@link
     * TypeAnnotator#visitExecutable(org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType,
     * Void)}.
     *
     * @param elt an element
     * @param type the type obtained from {@code elt}, or, if {@code elt} is a class, a supertype
     *     that is written in its extends or implements clause; then {@code elt} determines the
     *     defaults, but is not the element of {@code type}
     */
    @Override
    public void addComputedTypeAnnotations(Element elt, AnnotatedTypeMirror type) {
        boolean cacheParsePhasePrimaryDefaults = false;

        if (isParsingAnnotationFile() && elt != null && type.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType adt = (AnnotatedDeclaredType) type;
            // For the supertypes of a class, elt is that class, whose own type can have other
            // defaults.
            boolean isSupertype =
                    ElementUtils.isTypeElement(elt)
                            && !elt.equals(adt.getUnderlyingType().asElement());
            if (!isSupertype && adt.getTypeArguments().isEmpty()) {
                AnnotationMirrorSet cached = parsePhasePrimaryDefaultsCache.get(elt);
                if (cached != null) {
                    type.addMissingAnnotations(cached);
                    return;
                }
                cacheParsePhasePrimaryDefaults = true;
            }
        }

        addAnnotationsFromDefaultForType(elt, type);
        applyQualifierParameterDefaults(elt, type);
        typeAnnotator.visit(type, null);
        defaults.annotate(elt, type);
        dependentTypesHelper.atLocalVariable(type, elt);

        if (cacheParsePhasePrimaryDefaults) {
            parsePhasePrimaryDefaultsCache.put(elt, type.getAnnotations());
        }
    }

    /**
     * While the CFG of a lambda is analyzed, the parameters of that lambda and of the lambdas that
     * enclose it; otherwise empty.
     */
    private Set<Element> analyzedLambdaParameters = Collections.emptySet();

    /**
     * Returns the parameters of {@code lambda} and of the lambdas that enclose it in its method or
     * initializer, if they are implicitly typed. The others are not flow-dependent.
     *
     * @param lambda a lambda expression
     * @return the parameters of {@code lambda} and of the lambdas that enclose it that are
     *     implicitly typed
     */
    private Set<Element> parametersOfEnclosingLambdas(LambdaExpressionTree lambda) {
        Set<Element> result = Collections.emptySet();
        for (TreePath p = getPath(lambda); p != null; p = p.getParentPath()) {
            Tree leaf = p.getLeaf();
            if (leaf instanceof LambdaExpressionTree) {
                LambdaExpressionTree enclosing = (LambdaExpressionTree) leaf;
                if (!enclosing.getParameters().isEmpty()
                        && TreeUtils.isImplicitlyTypedLambda(enclosing)) {
                    if (result.isEmpty()) {
                        result = Collections.newSetFromMap(new IdentityHashMap<>());
                    }
                    for (VariableTree param : enclosing.getParameters()) {
                        result.add(TreeUtils.elementFromDeclaration(param));
                    }
                }
            } else if (leaf instanceof MethodTree || TreeUtils.isClassTree(leaf)) {
                break;
            }
        }
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The declaration type of such a parameter is inferred from the invocation that encloses its
     * lambda, with the stores of the enclosing method and the results of the other lambdas in it.
     * It can change while the enclosing method is analyzed, but not:
     *
     * <ul>
     *   <li>When no dataflow analysis is running: the analyses of the classes that have been
     *       analyzed are complete, and the analysis of a class clears the cached types when it
     *       starts.
     *   <li>While the lambda, or a lambda nested in it, is analyzed: the analysis of the enclosing
     *       method is complete, the results of the other lambdas do not change, and the types of
     *       the parameters of an implicitly typed lambda are determined before its body is
     *       considered (JLS 18.5.2.2). The cached types are cleared when the analysis of the lambda
     *       ends; the enclosing method can be analyzed again with other results of its lambdas.
     * </ul>
     *
     * In both cases, the type must be computed with the same value of {@link #useFlow}.
     */
    @Override
    protected boolean canCacheFlowDependentParameterType(Element param) {
        return useFlow == everUseFlow
                && (flowAnalysisDepth == 0 || analyzedLambdaParameters.contains(param));
    }

    /**
     * A method invocation whose type {@link #methodFromUse(MethodInvocationTree, boolean)} is
     * computing, with the receiver type it computed.
     */
    private static final class ActiveInvocation {
        /** The method invocation. */
        final MethodInvocationTree tree;

        /** The value of {@link #useFlow} when the computation started. */
        final boolean useFlow;

        /** True if {@link #receiver} has been computed. */
        boolean hasReceiver;

        /**
         * The receiver type of {@link #tree}, which is not modified; valid if {@link #hasReceiver}.
         */
        @Nullable AnnotatedTypeMirror receiver;

        /**
         * Creates an ActiveInvocation.
         *
         * @param tree the method invocation
         * @param useFlow the value of {@link #useFlow}
         */
        ActiveInvocation(MethodInvocationTree tree, boolean useFlow) {
            this.tree = tree;
            this.useFlow = useFlow;
        }

        /**
         * Returns true if this is the computation for {@code tree}.
         *
         * @param tree a method invocation
         * @return true if {@code tree} is {@link #tree}
         */
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isFor(MethodInvocationTree tree) {
            return this.tree == tree;
        }
    }

    /**
     * The method invocations whose types {@link #methodFromUse(MethodInvocationTree, boolean)} is
     * computing, innermost first. Empty when no such computation is running.
     */
    private final ArrayDeque<ActiveInvocation> activeInvocations = new ArrayDeque<>();

    @Override
    protected ParameterizedExecutableType methodFromUse(
            MethodInvocationTree tree, boolean inferTypeArg) {
        ParameterizedExecutableType mType;
        if (canNeedTypeOfItself(tree)) {
            activeInvocations.push(new ActiveInvocation(tree, useFlow));
            try {
                mType = super.methodFromUse(tree, inferTypeArg);
            } finally {
                activeInvocations.pop();
            }
        } else {
            mType = super.methodFromUse(tree, inferTypeArg);
        }
        AnnotatedExecutableType method = mType.executableType;
        dependentTypesHelper.atMethodInvocation(method, tree);
        return mType;
    }

    /**
     * Returns true if computing the type of {@code tree} can need the type of {@code tree} again,
     * so that {@link #getMethodReceiverType} may be asked for its receiver again during the
     * computation. That computation needs the types of the arguments only to infer type arguments
     * or to resolve polymorphic qualifiers, and the type of an argument needs the method type of
     * {@code tree} only for an argument whose type depends on its target, such as a lambda. So this
     * returns false for an invocation without arguments and for a method that is neither generic
     * nor declares a polymorphic qualifier; their receivers are computed as usual.
     *
     * @param tree a method invocation
     * @return true if computing the type of {@code tree} can need the type of {@code tree} again
     */
    private boolean canNeedTypeOfItself(MethodInvocationTree tree) {
        if (tree.getArguments().isEmpty()) {
            return false;
        }
        ExecutableElement method = TreeUtils.elementFromUse(tree);
        return !method.getTypeParameters().isEmpty() || methodDeclaresPolymorphicQualifier(method);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Inferring the type arguments of an invocation can need the type of the invocation again:
     * the parameter types of an implicitly typed lambda argument come from the invocation's method
     * type, with the partial result of the running inference. Computing its receiver again would
     * type the receiver expression again, and in a chain {@code s.map(e -> e).map(e -> e)...} each
     * receiver is such an invocation, so the time would double with each link.
     *
     * <p>Within the computation of the type of an invocation, its receiver type does not change.
     * The receiver is not an argument, so it is not part of the inference problem of the invocation
     * or of an enclosing one. What its type depends on does not change during the computation: the
     * dataflow store, and the partial result of any enclosing inference, such as the type of a
     * lambda parameter that is the receiver, because that inference waits for the computation. So
     * this returns a copy of the receiver type that the enclosing computation for the same
     * invocation computed, if {@link #useFlow} is the same. The copy has the same captured type
     * variables, as the receiver expression is evaluated once. Nothing is kept after the
     * computation of the type of the invocation ends.
     */
    @Override
    public @Nullable AnnotatedTypeMirror getMethodReceiverType(MethodInvocationTree tree) {
        // For an invocation for which canNeedTypeOfItself is false, no ActiveInvocation is
        // pushed, so the innermost one, if any, is for another tree.
        ActiveInvocation current = activeInvocations.peek();
        if (current == null || !current.isFor(tree) || current.hasReceiver) {
            return super.getMethodReceiverType(tree);
        }
        Iterator<ActiveInvocation> outer = activeInvocations.iterator();
        outer.next(); // Skip current.
        while (outer.hasNext()) {
            ActiveInvocation active = outer.next();
            if (active.isFor(tree) && active.hasReceiver && active.useFlow == useFlow) {
                current.receiver = active.receiver;
                current.hasReceiver = true;
                return active.receiver == null ? null : active.receiver.deepCopy();
            }
        }
        AnnotatedTypeMirror receiver = super.getMethodReceiverType(tree);
        current.receiver = receiver == null ? null : receiver.deepCopy();
        current.hasReceiver = true;
        return receiver;
    }

    @Override
    protected ParameterizedExecutableType methodFromUse(
            ExpressionTree tree,
            ExecutableElement methodElt,
            AnnotatedTypeMirror receiverType,
            boolean inferTypeArgs) {
        ParameterizedExecutableType mType =
                super.methodFromUse(tree, methodElt, receiverType, inferTypeArgs);
        // The type of a method invocation is viewpoint-adapted by the caller,
        // methodFromUse(MethodInvocationTree, boolean), which has the final parameter types.
        // The return type of the clone method of an array is the type of the array, which has no
        // annotations from the declaration of the method.
        if (tree instanceof MemberReferenceTree
                && !SyntheticArrays.isArrayClone(receiverType, methodElt)) {
            dependentTypesHelper.atMemberReference(
                    mType.executableType, (MemberReferenceTree) tree);
        }
        return mType;
    }

    @Override
    public void standardizeDependentTypes(AnnotatedTypeMirror type, ExpressionTree tree) {
        dependentTypesHelper.atExpression(type, tree);
    }

    @Override
    public void methodFromUsePreSubstitution(
            ExpressionTree tree, AnnotatedExecutableType type, boolean resolvePolyQuals) {
        super.methodFromUsePreSubstitution(tree, type, resolvePolyQuals);
        if (tree instanceof MethodInvocationTree && resolvePolyQuals) {
            poly.resolve((MethodInvocationTree) tree, type);
        }
    }

    @Override
    public List<AnnotatedTypeParameterBounds> typeVariablesFromUse(
            AnnotatedDeclaredType type, TypeElement element) {
        List<AnnotatedTypeParameterBounds> f = super.typeVariablesFromUse(type, element);
        dependentTypesHelper.atParameterizedTypeUse(f, element);
        return f;
    }

    /**
     * Returns the empty store.
     *
     * @return the empty store
     */
    public Store getEmptyStore() {
        return emptyStore;
    }

    /**
     * Returns the type factory used by a subchecker. Throws an exception if no matching subchecker
     * was found or if the type factory is null. The caller must know the exact checker class to
     * request.
     *
     * <p>Because the visitor path is copied, call this method each time a subfactory is needed
     * rather than store the returned subfactory in a field.
     *
     * @param subCheckerClass the exact class of the subchecker
     * @param <T> the type of {@code subCheckerClass}'s {@link AnnotatedTypeFactory}
     * @return the AnnotatedTypeFactory of the subchecker; never null
     * @see #getTypeFactoryOfSubcheckerOrNull
     */
    @SuppressWarnings("TypeParameterUnusedInFormals") // Intentional abuse
    public final <T extends GenericAnnotatedTypeFactory<?, ?, ?, ?>> T getTypeFactoryOfSubchecker(
            Class<? extends SourceChecker> subCheckerClass) {
        T result = getTypeFactoryOfSubcheckerOrNull(subCheckerClass);
        if (result == null) {
            throw new TypeSystemError(
                    "In "
                            + this.getClass().getSimpleName()
                            + ", no type factory found for "
                            + subCheckerClass.getSimpleName()
                            + ".");
        }
        return result;
    }

    /**
     * Returns the type factory used by a subchecker. Returns null if no matching subchecker was
     * found or if the type factory is null. The caller must know the exact checker class to
     * request.
     *
     * <p>Because the visitor path is copied, call this method each time a subfactory is needed
     * rather than store the returned subfactory in a field.
     *
     * @param subCheckerClass the exact class of the subchecker
     * @param <T> the type of {@code subCheckerClass}'s {@link AnnotatedTypeFactory}
     * @return the AnnotatedTypeFactory of the subchecker or null if no subchecker exists
     * @see #getTypeFactoryOfSubchecker
     */
    @SuppressWarnings({
        "TypeParameterUnusedInFormals", // Intentional abuse
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    public <T extends GenericAnnotatedTypeFactory<?, ?, ?, ?>>
            @Nullable T getTypeFactoryOfSubcheckerOrNull(
                    Class<? extends SourceChecker> subCheckerClass) {
        SourceChecker subSourceChecker = checker.getSubchecker(subCheckerClass);
        if (!(subSourceChecker instanceof BaseTypeChecker)) {
            return null;
        }

        BaseTypeChecker subchecker = (BaseTypeChecker) subSourceChecker;

        @SuppressWarnings(
                "unchecked" // This might not be safe, but the caller of the method should use the
        // correct type.
        )
        T subFactory = (T) subchecker.getTypeFactory();
        if (subFactory != null) {
            subFactory.setVisitorTreePath(getVisitorTreePath());
        }
        return subFactory;
    }

    /**
     * Should the local variable default annotation be applied to type variables?
     *
     * <p>It is initialized to true if data flow is used by the checker. It is set to false when
     * getting the assignment context for type argument inference.
     *
     * @see GenericAnnotatedTypeFactory#getAnnotatedTypeLhsNoTypeVarDefault
     * @return shouldDefaultTypeVarLocals
     */
    public boolean getShouldDefaultTypeVarLocals() {
        return shouldDefaultTypeVarLocals;
    }

    /** The CFGVisualizer to be used by all CFAbstractAnalysis instances. */
    protected final CFGVisualizer<Value, Store, TransferFunction> cfgVisualizer;

    /**
     * Create a new CFGVisualizer.
     *
     * @return a new CFGVisualizer, or null if none will be used on this run
     */
    protected @Nullable CFGVisualizer<Value, Store, TransferFunction> createCFGVisualizer() {
        if (checker.hasOption("flowdotdir")) {
            String flowdotdir = checker.getOption("flowdotdir");
            if (flowdotdir == null) {
                throw new UserError("Option -Aflowdotdir requires a value.");
            }
            if (flowdotdir.isEmpty()) {
                throw new UserError("Empty string provided for -Aflowdotdir command-line argument");
            }
            boolean verbose = checker.getBooleanOption("verbosecfg");

            Map<String, Object> args = new HashMap<>(4);
            args.put("outdir", flowdotdir);
            args.put("verbose", verbose);
            args.put("checkerName", getCheckerName());

            CFGVisualizer<Value, Store, TransferFunction> res = new DOTCFGVisualizer<>();
            res.init(args);
            return res;
        } else if (checker.hasOption("cfgviz")) {
            List<String> opts = checker.getStringsOption("cfgviz", ',');
            if (opts.isEmpty()) {
                throw new UserError(
                        "-Acfgviz specified without arguments, should be"
                                + " -Acfgviz=VizClassName[,opts,...]");
            }
            String vizClassName = opts.get(0);
            if (!Signatures.isBinaryName(vizClassName)) {
                throw new UserError(
                        "Bad -Acfgviz class name \"%s\", should be a binary name.", vizClassName);
            }

            Map<String, Object> args = processCFGVisualizerOption(opts);
            if (!args.containsKey("verbose")) {
                boolean verbose = checker.getBooleanOption("verbosecfg");
                args.put("verbose", verbose);
            }
            args.put("checkerName", getCheckerName());

            CFGVisualizer<Value, Store, TransferFunction> res =
                    BaseTypeChecker.invokeConstructorFor(vizClassName, null, null);
            if (res == null) {
                throw new UserError("Can't load " + vizClassName);
            }
            res.init(args);
            return res;
        }
        // Nobody expected to use cfgVisualizer if neither option given.
        return null;
    }

    /**
     * A simple utility method to determine a short checker name to be used by CFG visualizations.
     */
    private String getCheckerName() {
        String checkerName = checker.getClass().getSimpleName();
        if (checkerName.endsWith("Checker")) {
            checkerName = checkerName.substring(0, checkerName.length() - "Checker".length());
        } else if (checkerName.endsWith("Subchecker")) {
            checkerName = checkerName.substring(0, checkerName.length() - "Subchecker".length());
        }
        return checkerName;
    }

    /**
     * Parse keys or key-value pairs into a map from key to value (to true if no value is provided).
     *
     * @param opts the CFG visualization options
     * @return a map that represents the options
     */
    private Map<String, Object> processCFGVisualizerOption(List<String> opts) {
        Map<String, Object> res = new HashMap<>(MapsP.mapCapacity(opts.size() - 1));
        // Index 0 is the visualizer class name and can be ignored.
        for (int i = 1; i < opts.size(); ++i) {
            String opt = opts.get(i);
            // Use limit -1 so a trailing "=" produces an empty-value token, which is
            // rejected below rather than silently treating it as key="".
            String[] split = opt.split("=", -1);
            switch (split.length) {
                case 1:
                    res.put(split[0], true);
                    break;
                case 2:
                    if (split[1].isEmpty()) {
                        throw new UserError("Empty value in cfgviz option: " + opt);
                    }
                    res.put(split[0], split[1]);
                    break;
                default:
                    throw new UserError("Too many '=' in cfgviz option: " + opt);
            }
        }
        return res;
    }

    /** The CFGVisualizer to be used by all CFAbstractAnalysis instances. */
    public CFGVisualizer<Value, Store, TransferFunction> getCFGVisualizer() {
        return cfgVisualizer;
    }

    @Override
    public void postAsMemberOf(
            AnnotatedTypeMirror type, AnnotatedTypeMirror owner, Element element) {
        super.postAsMemberOf(type, owner, element);
        if (element.getKind() == ElementKind.FIELD) {
            poly.resolve(((VariableElement) element), owner, type);
        }
    }

    /**
     * Adds default qualifiers based on the underlying type of {@code type} to {@code type}. If
     * {@code element} is a local variable, or if the type already has an annotation from the
     * relevant type hierarchy, then the defaults are not added.
     *
     * <p>(This uses both the {@link DefaultQualifierForUseTypeAnnotator} and {@link
     * DefaultForTypeAnnotator}.)
     *
     * @param element possibly null element whose type is {@code type}
     * @param type the type to which defaults are added
     */
    protected void addAnnotationsFromDefaultForType(
            @Nullable Element element, AnnotatedTypeMirror type) {
        if (element != null && ElementUtils.isLocalVariable(element)) {
            // It's a local variable.
            if (type.getKind() == TypeKind.DECLARED) {
                // If this is a type for a local variable, don't apply the default to the primary
                // location.
                AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) type;
                if (declaredType.getEnclosingType() != null) {
                    defaultQualifierForUseTypeAnnotator.visit(declaredType.getEnclosingType());
                    defaultForTypeAnnotator.visit(declaredType.getEnclosingType());
                }
                for (AnnotatedTypeMirror typeArg : declaredType.getTypeArguments()) {
                    defaultQualifierForUseTypeAnnotator.visit(typeArg);
                    defaultForTypeAnnotator.visit(typeArg);
                }
            } else if (type.getKind().isPrimitive() || type.getKind() == TypeKind.UNION) {
                // Don't apply the default for local variables with primitive types or, for an
                // exception parameter, union types. (The primary location, which includes the
                // alternatives of a union type, is the only location, so this is a special case of
                // the above.)
            } else {
                defaultQualifierForUseTypeAnnotator.visit(type);
                defaultForTypeAnnotator.visit(type);
            }
        } else {
            // It's not a local variable.
            defaultQualifierForUseTypeAnnotator.visit(type);
            defaultForTypeAnnotator.visit(type);
        }
    }

    /**
     * Output a message, if logging is on.
     *
     * @param format a format string
     * @param args arguments to the format string
     */
    @FormatMethod
    private static void log(String format, Object... args) {
        if (debug) {
            System.out.flush();
            SystemPlume.sleep(1); // logging can interleave with typechecker output
            System.out.printf(format, args);
        }
    }

    /** For each type, whether it is relevant. A cache to avoid repeated re-computation. */
    private final Map<TypeMirror, Boolean> isRelevantCache = MapsP.createLruCache(2000);

    /**
     * Returns true if users can write type annotations from this type system directly on the given
     * Java type.
     *
     * <p>For a compound type, returns true only if a programmer may write a type qualifier on the
     * top level of the compound type. That is, this method may return false, when it is possible to
     * write type qualifiers on elements of the type.
     *
     * <p>Subclasses should override {@code #isRelevantImpl} instead of this method.
     *
     * <p>The relevant qualifiers of {@link FlowRefinementSources} are a different notion: they are
     * the qualifiers from which the dataflow analysis can refine a type.
     *
     * @param tm a type
     * @return true if users can write type annotations from this type system directly on the given
     *     Java type
     */
    public final boolean isRelevant(TypeMirror tm) {
        if (relevantJavaTypes == null) {
            return true;
        }
        if (tm.getKind() == TypeKind.DECLARED) {
            // The cache is keyed by identity, but erasure does not return one canonical instance
            // per class: it returns a String type unchanged (with its constant value and
            // annotations), and javac copies types in other ways. Look up the class's own erased
            // type instead.
            tm = types.erasure(((DeclaredType) tm).asElement().asType());
        } else if (tm.getKind() != TypeKind.PACKAGE && tm.getKind() != TypeKind.MODULE) {
            tm = types.erasure(tm);
        }
        Boolean cachedResult = isRelevantCache.get(tm);
        if (cachedResult != null) {
            return cachedResult;
        }
        boolean result = isRelevantImpl(tm);
        isRelevantCache.put(tm, result);
        return result;
    }

    /**
     * Returns true if users can write type annotations from this type system directly on the given
     * Java type.
     *
     * <p>For a compound type, returns true only if it a programmer may write a type qualifier on
     * the top level of the compound type. That is, this method may return false, when it is
     * possible to write type qualifiers on elements of the type.
     *
     * <p>Subclasses should override {@code #isRelevantImpl} instead of this method.
     *
     * @param tm a type
     * @return true if users can write type annotations from this type system directly on the given
     *     Java type
     */
    public final boolean isRelevant(AnnotatedTypeMirror tm) {
        return isRelevant(tm.getUnderlyingType());
    }

    /**
     * Returns true if users can write type annotations from this type system on the given Java
     * type. Does not use a cache.
     *
     * <p>Clients should never call this. Call {@link #isRelevant} instead. This is a helper method
     * for {@link #isRelevant}.
     *
     * @param tm a type
     * @return true if users can write type annotations from this type system on the given Java type
     */
    protected boolean isRelevantImpl(TypeMirror tm) {
        if (relevantJavaTypes == null) {
            return true;
        }
        if (relevantJavaTypes.contains(tm)) {
            return true;
        }

        switch (tm.getKind()) {

            // Primitives have no subtyping relationships, but the lookup might have failed
            // because tm has metadata such as annotations.
            case BOOLEAN:
            case BYTE:
            case CHAR:
            case DOUBLE:
            case FLOAT:
            case INT:
            case LONG:
            case SHORT:
                for (TypeMirror relevantJavaType : relevantJavaTypes) {
                    if (types.isSameType(tm, relevantJavaType)) {
                        return true;
                    }
                }
                return false;

            // Void is never relevant
            case VOID:
                return false;

            case ARRAY:
                return arraysAreRelevant;

            case DECLARED:
                for (TypeMirror relevantJavaType : relevantJavaTypes) {
                    if (types.isSubtype(relevantJavaType, tm)
                            || types.isSubtype(tm, relevantJavaType)) {
                        return true;
                    }
                }
                return false;

            case TYPEVAR:
                return isRelevant(((TypeVariable) tm).getUpperBound());

            case NULL:
                for (TypeMirror relevantJavaType : relevantJavaTypes) {
                    switch (relevantJavaType.getKind()) {
                        case BOOLEAN:
                        case BYTE:
                        case CHAR:
                        case DOUBLE:
                        case FLOAT:
                        case INT:
                        case LONG:
                        case SHORT:
                            continue;

                        case ERROR:
                        case NONE:
                        case VOID:
                            continue;

                        case MODULE:
                        case PACKAGE:
                            continue;

                        case NULL:
                        default:
                            return true;
                    }
                }
                return false;

            case EXECUTABLE:
            case MODULE:
            case PACKAGE:
                return false;

            default:
                throw new BugInCF("isRelevantHelper(%s): Unexpected TypeKind %s", tm, tm.getKind());
        }
    }

    /** The cached message about relevant types. */
    private @MonotonicNonNull String irrelevantExtraMessage = null;

    /**
     * Returns a string that can be passed to the "anno.on.irrelevant" error, giving information
     * about which types are relevant.
     *
     * @return a string that can be passed to the "anno.on.irrelevant" error, possibly the empty
     *     string
     */
    public String irrelevantExtraMessage() {
        if (irrelevantExtraMessage == null) {
            if (relevantJavaTypes == null) {
                irrelevantExtraMessage = "";
            } else {
                irrelevantExtraMessage = "; only applicable to " + relevantJavaTypes;
                if (arraysAreRelevant) {
                    irrelevantExtraMessage += " and arrays";
                }
            }
        }
        return irrelevantExtraMessage;
    }

    /**
     * Returns the type of the default value of the given type. The default value is 0, false, or
     * null.
     *
     * @param typeMirror a type
     * @return the annotated type of {@code type}'s default value
     */
    // TODO: Cache results to avoid recomputation.
    public AnnotatedTypeMirror getDefaultValueAnnotatedType(TypeMirror typeMirror) {
        Tree defaultValueTree = TreeUtils.getDefaultValueTree(typeMirror, processingEnv);
        TypeMirror defaultValueTM = TreeUtils.typeOf(defaultValueTree);
        AnnotatedTypeMirror defaultValueATM =
                AnnotatedTypeMirror.createType(defaultValueTM, this, false);
        addComputedTypeAnnotationsWithoutFlow(defaultValueTree, defaultValueATM);
        return defaultValueATM;
    }

    /* NO-AFU
     * Return the contract annotations (that is, pre- and post-conditions) for the given AMethod. Does
     * not modify the AMethod.
     *
     * <p>This overload must only be called when using WholeProgramInferenceScenes.
     *
     * @param m the AFU representation of a method
     * @return the contract annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getContractAnnotations(AMethod m) {
      List<AnnotationMirror> preconds = getPreconditionAnnotations(m);
      List<AnnotationMirror> postconds = getPostconditionAnnotations(m, preconds);

      List<AnnotationMirror> result = preconds;
      result.addAll(postconds);
      return result;
    }
    */

    /* NO-AFU
     * Return the precondition annotations for the given AMethod. Does not modify the AMethod.
     *
     * <p>This overload must only be called when using WholeProgramInferenceScenes.
     *
     * @param m the AFU representation of a method
     * @return the precondition annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getPreconditionAnnotations(AMethod m) {
      int size = m.getPreconditions().size();
      List<AnnotationMirror> result = new ArrayList<>(size);
      if (size == 0) {
        return result;
      }

      WholeProgramInferenceImplementation<?> wholeProgramInference =
          (WholeProgramInferenceImplementation<?>) getWholeProgramInference();
      WholeProgramInferenceScenesStorage storage =
          (WholeProgramInferenceScenesStorage) wholeProgramInference.getStorage();

      for (Map.Entry<String, AField> entry : m.getPreconditions().entrySet()) {
        TypeMirror typeMirror = entry.getValue().getTypeMirror();
        if (typeMirror == null) {
          throw new BugInCF(
              "null TypeMirror in AField inferred by WPI precondition inference. AField: "
                  + entry.getValue().toString());
        }
        Collections.sort(result, Ordering.usingToString());
        return result;
    }
    */

    /* NO-AFU
     * Return the postcondition annotations for the given AMethod. Does not modify the AMethod.
     *
     * <p>This overload must only be called when using WholeProgramInferenceScenes.
     *
     * @param m the AFU representation of a method
     * @param preconds the precondition annotations for the method; used to suppress redundant
     *     postconditions
     * @return the postcondition annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getPostconditionAnnotations(
        AMethod m, List<AnnotationMirror> preconds) {
      int size = m.getPostconditions().size();
      List<AnnotationMirror> result = new ArrayList<>(size);
      if (size == 0) {
        return result;
      }

      WholeProgramInferenceImplementation<?> wholeProgramInference =
          (WholeProgramInferenceImplementation<?>) getWholeProgramInference();
      WholeProgramInferenceScenesStorage storage =
          (WholeProgramInferenceScenesStorage) wholeProgramInference.getStorage();

      for (Map.Entry<String, AField> entry : m.getPostconditions().entrySet()) {
        TypeMirror typeMirror = entry.getValue().getTypeMirror();
        if (typeMirror == null) {
          throw new BugInCF(
              "null TypeMirror in AField inferred by WPI postcondition inference. AField: "
                  + entry.getValue().toString());
        }
        Collections.sort(result, Ordering.usingToString());
        return result;
    }
    */

    /* NO-AFU
     * Return the contract annotations (that is, pre- and post-conditions) for the given
     * CallableDeclarationAnnos. Does not modify the CallableDeclarationAnnos.
     *
     * <p>This overload must only be called when using WholeProgramInferenceJavaParserStorage.
     *
     * @param methodAnnos annotation data for a method
     * @return contract annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getContractAnnotations(
        WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos methodAnnos) {
      List<AnnotationMirror> preconds = getPreconditionAnnotations(methodAnnos);
      List<AnnotationMirror> postconds = getPostconditionAnnotations(methodAnnos, preconds);

      List<AnnotationMirror> result = preconds;
      result.addAll(postconds);
      return result;
    }
    */

    /* NO-AFU
     * Return the precondition annotations for the given CallableDeclarationAnnos. Does not modify
     * the CallableDeclarationAnnos.
     *
     * <p>This overload must only be called when using WholeProgramInferenceJavaParserStorage.
     *
     * @param methodAnnos annotation data for a method
     * @return precondition annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getPreconditionAnnotations(
        WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos methodAnnos) {
      List<AnnotationMirror> result = new ArrayList<>();
      for (Map.Entry<String, InferredDeclared> entry : methodAnnos.getPreconditions().entrySet()) {
        result.addAll(
            getPreconditionAnnotations(
                entry.getKey(), entry.getValue().inferred, entry.getValue().declared));
      }
      Collections.sort(result, Ordering.usingToString());
      return result;
    }
    */

    /* NO-AFU
     * Return the postcondition annotations for the given CallableDeclarationAnnos. Does not modify
     * the CallableDeclarationAnnos.
     *
     * <p>This overload must only be called when using WholeProgramInferenceJavaParserStorage.
     *
     * @param methodAnnos annotation data for a method
     * @param preconds the precondition annotations for the method; used to suppress redundant
     *     postconditions
     * @return postcondition annotations for the method
     */
    /* NO-AFU
    public List<AnnotationMirror> getPostconditionAnnotations(
        WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos methodAnnos,
        List<AnnotationMirror> preconds) {
      List<AnnotationMirror> result = new ArrayList<>();
      for (Map.Entry<String, InferredDeclared> entry : methodAnnos.getPostconditions().entrySet()) {
        result.addAll(
            getPostconditionAnnotations(
                entry.getKey(), entry.getValue().inferred, entry.getValue().declared, preconds));
      }
      Collections.sort(result, Ordering.usingToString());
      return result;
    }
    */

    /* NO-AFU
     * Returns a list of inferred {@code @RequiresQualifier} annotations for the given expression.
     * By default this list does not include any qualifier that has elements/arguments, which
     * {@code @RequiresQualifier} does not support. Subclasses may remove this restriction by
     * overriding {@link #createRequiresOrEnsuresQualifier}.
     *
     * <p>Each annotation in the list is of the form
     * {@code @RequiresQualifier(expression="expression", qualifier=MyQual.class)}. {@code
     * expression} must be a valid Java Expression string, in the same format used by {@link
     * RequiresQualifier}.
     *
     * @param expression an expression
     * @param inferredType the type of the expression, on method entry
     * @param declaredType the declared type of the expression
     * @return precondition annotations for the element (possibly an empty list)
     */
    /* NO-AFU
    public final List<AnnotationMirror> getPreconditionAnnotations(
            String expression, AnnotatedTypeMirror inferredType, AnnotatedTypeMirror declaredType) {
        return getPreOrPostconditionAnnotations(
                expression, inferredType, declaredType, BeforeOrAfter.BEFORE, null);
    }
    */

    /* NO-AFU
     * Returns a list of inferred {@code @EnsuresQualifier} annotations for the given expression. By
     * default this list does not include any qualifier that has elements/arguments, which
     * {@code @EnsuresQualifier} does not support; and, preconditions are not used to suppress
     * redundant postconditions. Subclasses may remove these restrictions by overriding {@link
     * #createRequiresOrEnsuresQualifier}.
     *
     * <p>Each annotation in the list is of the form
     * {@code @EnsuresQualifier(expression="expression", qualifier=MyQual.class)}. {@code
     * expression} must be a valid Java Expression string, in the same format used by {@link
     * EnsuresQualifier}.
     *
     * @param expression an expression
     * @param inferredType the type of the expression, on method exit
     * @param declaredType the declared type of the expression
     * @param preconds the precondition annotations for the method; used to suppress redundant
     *     postconditions
     * @return postcondition annotations for the element (possibly an empty list)
     */
    /* NO-AFU
    public final List<AnnotationMirror> getPostconditionAnnotations(
            String expression,
            AnnotatedTypeMirror inferredType,
            AnnotatedTypeMirror declaredType,
            List<AnnotationMirror> preconds) {
        return getPreOrPostconditionAnnotations(
                expression, inferredType, declaredType, BeforeOrAfter.AFTER, preconds);
    }
    */

    /* NO-AFU
     * Creates pre- and postcondition annotations. Helper method for {@link
     * #getPreconditionAnnotations} and {@link #getPostconditionAnnotations}.
     *
     * <p>Returns a {@code @RequiresQualifier} or {@code @EnsuresQualifier} annotation for the given
     * expression. Returns an empty list if none can be created, because the qualifier has
     * elements/arguments, which {@code @RequiresQualifier} and {@code @EnsuresQualifier} do not
     * support.
     *
     * <p>This implementation makes no assumptions about preconditions suppressing postconditions,
     * but subclasses may do so.
     *
     * @param expression an expression whose type annotations to return
     * @param inferredType the type of the expression, on method entry or exit (depending on the
     *     value of {@code preOrPost})
     * @param declaredType the declared type of the expression, which is used to determine if the
     *     inferred type supplies no additional information beyond the declared type
     * @param preOrPost what to return: preconditions or postconditions
     * @param preconds the precondition annotations for the method; used to suppress redundant
     *     postconditions; non-null exactly when {@code preOrPost} is {@code AFTER}
     * @return precondition or postcondition annotations for the element (possibly an empty list)
     */
    /* NO-AFU
    protected List<AnnotationMirror> getPreOrPostconditionAnnotations(
            String expression,
            AnnotatedTypeMirror inferredType,
            AnnotatedTypeMirror declaredType,
            Analysis.BeforeOrAfter preOrPost,
            @Nullable List<AnnotationMirror> preconds) {
        assert (preOrPost == BeforeOrAfter.BEFORE) == (preconds == null);

      if (getWholeProgramInference() == null) {
        return Collections.emptyList();
      }

      // TODO: should this only check the top-level annotations?
      if (declaredType.equals(inferredType)) {
        return Collections.emptyList();
      }

      List<AnnotationMirror> result = new ArrayList<>();
      for (AnnotationMirror inferredAm : inferredType.getAnnotationsField()) {
        AnnotationMirror declaredAm = declaredType.getAnnotationInHierarchy(inferredAm);
        if (declaredAm == null || AnnotationUtils.areSame(inferredAm, declaredAm)) {
          continue;
        }

        // TODO: should this only check the top-level annotations?
        if (declaredType.equals(inferredType)) {
            return Collections.emptyList();
        }

        List<AnnotationMirror> result = new ArrayList<>();
        for (AnnotationMirror inferredAm : inferredType.getAnnotationsField()) {
            AnnotationMirror declaredAm = declaredType.getAnnotationInHierarchy(inferredAm);
            if (declaredAm == null || AnnotationUtils.areSame(inferredAm, declaredAm)) {
                continue;
            }
            AnnotationMirror anno =
                    createRequiresOrEnsuresQualifier(
                            expression, inferredAm, declaredType, preOrPost, preconds);
            if (anno != null) {
                result.add(anno);
            }
        }
        return result;
    }
    */

    /**
     * Matches parameter expressions as they appear in {@link EnsuresQualifier} and {@link
     * RequiresQualifier} annotations, e.g. "#1", "#2", etc.
     */
    protected static final Pattern formalParameterPattern = Pattern.compile("^#[0-9]+$");

    /**
     * Creates a {@code RequiresQualifier("...")} or {@code EnsuresQualifier("...")} annotation for
     * the given expression.
     *
     * <p>This is of the form {@code @RequiresQualifier(expression="expression",
     * qualifier=MyQual.class)} or {@code @EnsuresQualifier(expression="expression",
     * qualifier=MyQual.class)}, where "expression" is exactly the string {@code expression} and
     * MyQual is the annotation represented by {@code qualifier}.
     *
     * <p>Returns null if the expression is invalid when combined with the kind of annotation: for
     * example, precondition annotations on "this" and parameters ("#1", etc.) are not supported,
     * because receiver/parameter annotations should be inferred instead.
     *
     * <p>This implementation returns null if no annotation can be created, because the qualifier
     * has elements/arguments, which {@code @RequiresQualifier} and {@code @EnsuresQualifier} do not
     * support. Subclasses may override this method to return qualifiers that do have arguments
     * instead of returning null.
     *
     * @param expression the expression to which the qualifier applies
     * @param qualifier the qualifier that must be present
     * @param declaredType the declared type of the expression, which is used to avoid inferring
     *     redundant pre- or postcondition annotations
     * @param preOrPost what to return: a precondition or postcondition annotation
     * @param preconds the list of precondition annotations; used to suppress redundant
     *     postconditions; non-null exactly when {@code preOrPost} is {@code BeforeOrAfter.BEFORE}
     * @return a {@code RequiresQualifier("...")} or {@code EnsuresQualifier("...")} annotation for
     *     the given expression, or null
     */
    protected @Nullable AnnotationMirror createRequiresOrEnsuresQualifier(
            String expression,
            AnnotationMirror qualifier,
            AnnotatedTypeMirror declaredType,
            Analysis.BeforeOrAfter preOrPost,
            @Nullable List<AnnotationMirror> preconds) {
        // Do not generate RequiresQualifier annotations for "this" or parameter expressions.
        if (preOrPost == BeforeOrAfter.BEFORE
                && ("this".equals(expression)
                        || formalParameterPattern.matcher(expression).matches())) {
            return null;
        }
        if (!qualifier.getElementValues().isEmpty()) {
            // @RequiresQualifier and @EnsuresQualifier do not yet support annotations with
            // elements/arguments.
            return null;
        }

        AnnotationBuilder builder =
                new AnnotationBuilder(
                        processingEnv,
                        preOrPost == BeforeOrAfter.BEFORE
                                ? RequiresQualifier.class
                                : EnsuresQualifier.class);
        builder.setValue("expression", new String[] {expression});
        builder.setValue("qualifier", AnnotationUtils.annotationMirrorToClass(qualifier));
        return builder.build();
    }

    /**
     * Add a new entry to the shared CFG. If this is a subchecker, this method delegates to the
     * superchecker's GenericAnnotatedTypeFactory, if it exists. Duplicate keys must map to the same
     * CFG.
     *
     * <p>Calls to this method should be guarded by checking {@link #hasOrIsSubchecker}; it is
     * nonsensical to have a shared CFG when a checker is running alone.
     *
     * @param tree the source code corresponding to cfg
     * @param cfg the control flow graph to use for tree
     * @return true if a shared CFG was found to actually add to (duplicate keys also return true)
     */
    public boolean addSharedCFGForTree(Tree tree, ControlFlowGraph cfg) {
        BaseTypeChecker parentChecker = this.checker.getUltimateParentChecker();
        @SuppressWarnings("interning") // Checking reference equality.
        boolean parentIsThisChecker = parentChecker == this.checker;
        if (parentIsThisChecker) {
            // This is the ultimate parent.
            if (this.subcheckerSharedCFG == null) {
                this.subcheckerSharedCFG = new IdentityHashMap<>(getCacheSize());
            }
            if (!this.subcheckerSharedCFG.containsKey(tree)) {
                this.subcheckerSharedCFG.put(tree, cfg);
            } else {
                assert this.subcheckerSharedCFG.get(tree).equals(cfg);
            }
            return true;
        }

        // This is a subchecker.
        if (parentChecker != null) {
            GenericAnnotatedTypeFactory<?, ?, ?, ?> parentAtf = parentChecker.getTypeFactory();
            return parentAtf.addSharedCFGForTree(tree, cfg);
        } else {
            return false;
        }
    }

    /**
     * Returns the shared control flow graph used for {@code tree} by this checker's topmost
     * superchecker. Returns null if no information is available about the given tree, or if this
     * checker has a parent checker that does not have a GenericAnnotatedTypeFactory.
     *
     * <p>Calls to this method should be guarded by checking {@link #hasOrIsSubchecker}; it is
     * nonsensical to have a shared CFG when a checker is running alone.
     *
     * @param tree the tree whose CFG should be looked up
     * @return the CFG stored by this checker's uppermost superchecker for tree, or null if it is
     *     not available
     */
    public @Nullable ControlFlowGraph getSharedCFGForTree(Tree tree) {
        BaseTypeChecker parentChecker = this.checker.getUltimateParentChecker();
        @SuppressWarnings("interning") // Checking reference equality.
        boolean parentIsThisChecker = parentChecker == this.checker;
        if (parentIsThisChecker) {
            // This is the ultimate parent;
            return this.subcheckerSharedCFG == null
                    ? null
                    : this.subcheckerSharedCFG.getOrDefault(tree, null);
        }

        // This is a subchecker.
        if (parentChecker != null) {
            GenericAnnotatedTypeFactory<?, ?, ?, ?> parentAtf = parentChecker.getTypeFactory();
            return parentAtf.getSharedCFGForTree(tree);
        } else {
            return null;
        }
    }

    /**
     * If kind = CONDITIONALPOSTCONDITION, return the result element, e.g. {@link
     * EnsuresQualifierIf#result}. Otherwise, return null.
     *
     * @param kind the kind of {@code contractAnnotation}
     * @param contractAnnotation a {@link RequiresQualifier}, {@link EnsuresQualifier}, or {@link
     *     EnsuresQualifierIf}
     * @return the {@code result} element of {@code contractAnnotation}, or null if it doesn't have
     *     a {@code result} element
     */
    public @Nullable Boolean getEnsuresQualifierIfResult(
            Contract.Kind kind, AnnotationMirror contractAnnotation) {
        if (kind == Contract.Kind.CONDITIONALPOSTCONDITION) {
            if (contractAnnotation instanceof EnsuresQualifierIf) {
                // It's the framework annotation @EnsuresQualifierIf
                return AnnotationUtils.getElementValueBoolean(
                        contractAnnotation,
                        ensuresQualifierIfResultElement, /*default is irrelevant*/
                        false);
            } else {
                // It's a checker-specific annotation such as @EnsuresMinLenIf
                @SuppressWarnings("deprecation") // concrete annotation class is not known
                Boolean result =
                        AnnotationUtils.getElementValue(
                                contractAnnotation, "result", Boolean.class, false);
                return result;
            }
        } else {
            return null;
        }
    }

    /**
     * If {@code contractAnnotation} is a framework annotation, return its {@code expression}
     * element. Otherwise, {@code contractAnnotation} is defined in a checker. If kind =
     * CONDITIONALPOSTCONDITION, return its {@code expression} element, else return its {@code
     * value} element.
     *
     * @param kind the kind of {@code contractAnnotation}
     * @param contractAnnotation a {@link RequiresQualifier}, {@link EnsuresQualifier}, or {@link
     *     EnsuresQualifierIf}
     * @return the {@code result} element of {@code contractAnnotation}, or null if it doesn't have
     *     a {@code result} element
     */
    public @Nullable List<String> getContractExpressions(
            Contract.Kind kind, AnnotationMirror contractAnnotation) {
        // First, handle framework annotations.
        if (contractAnnotation instanceof RequiresQualifier) {
            return AnnotationUtils.getElementValueArray(
                    contractAnnotation, requiresQualifierExpressionElement, String.class);
        } else if (contractAnnotation instanceof EnsuresQualifier) {
            return AnnotationUtils.getElementValueArray(
                    contractAnnotation, ensuresQualifierExpressionElement, String.class);
        } else if (contractAnnotation instanceof EnsuresQualifierIf) {
            return AnnotationUtils.getElementValueArray(
                    contractAnnotation, ensuresQualifierIfExpressionElement, String.class);
        }
        // `contractAnnotation` is defined in a checker.
        String elementName =
                kind == Contract.Kind.CONDITIONALPOSTCONDITION ? "expression" : "value";
        @SuppressWarnings("deprecation") // concrete annotation class is not known
        List<String> result =
                AnnotationUtils.getElementValueArray(
                        contractAnnotation, elementName, String.class, true);
        return result;
    }
}
