package org.checkerframework.common.basetype;

import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.printer.DefaultPrettyPrinter;
import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.IntersectionTypeTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.LineMap;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.PackageTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.tree.JCTree;
import com.sun.tools.javac.tree.JCTree.JCFieldAccess;
import com.sun.tools.javac.tree.JCTree.JCIdent;
import com.sun.tools.javac.tree.TreeInfo;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.TransferResult;
import org.checkerframework.dataflow.cfg.ControlFlowGraph;
import org.checkerframework.dataflow.cfg.node.BooleanLiteralNode;
import org.checkerframework.dataflow.cfg.node.MethodInvocationNode;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.ReturnNode;
import org.checkerframework.dataflow.cfg.node.TypeCastNode;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.JavaExpressionScanner;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.expression.ThisReference;
import org.checkerframework.dataflow.expression.ViewpointAdaptJavaExpression;
import org.checkerframework.dataflow.qual.Deterministic;
import org.checkerframework.dataflow.qual.Impure;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.dataflow.util.PurityChecker;
import org.checkerframework.dataflow.util.PurityChecker.PurityResult;
import org.checkerframework.dataflow.util.PurityUtils;
import org.checkerframework.framework.ajava.AnnotationEqualityVisitor;
import org.checkerframework.framework.ajava.ExpectedTreesVisitor;
import org.checkerframework.framework.ajava.InsertAjavaAnnotations;
import org.checkerframework.framework.ajava.JointVisitorWithDefaultAction;
import org.checkerframework.framework.flow.CFAbstractStore;
import org.checkerframework.framework.flow.CFAbstractValue;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.HasQualifierParameter;
import org.checkerframework.framework.qual.TypeUseLocation;
import org.checkerframework.framework.qual.Unused;
import org.checkerframework.framework.source.DiagMessage;
import org.checkerframework.framework.source.SourceVisitor;
import org.checkerframework.framework.source.SuggestedFixData;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeFactory.ParameterizedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.TypeHierarchy;
import org.checkerframework.framework.type.TypeVariableSubstitutor;
import org.checkerframework.framework.type.poly.QualifierPolymorphism;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.Contract;
import org.checkerframework.framework.util.Contract.ConditionalPostcondition;
import org.checkerframework.framework.util.Contract.Postcondition;
import org.checkerframework.framework.util.Contract.Precondition;
import org.checkerframework.framework.util.ContractsFromMethod;
import org.checkerframework.framework.util.FieldInvariants;
import org.checkerframework.framework.util.JavaParserUtil;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.framework.util.dependenttypes.DependentTypesHelper;
import org.checkerframework.framework.util.typeinference8.InferenceResult;
import org.checkerframework.framework.util.typeinference8.types.ContainsInferenceVariable;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.SystemUtil;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TreeUtils.MemberReferenceKind;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.BindingPatternUtils;
import org.checkerframework.javacutil.TreeUtilsAfterJava11.InstanceOfUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.ArrayMap;
import org.plumelib.util.ArraySet;
import org.plumelib.util.ArraysPlume;
import org.plumelib.util.CollectionsPlume;

import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.Vector;
import java.util.function.BooleanSupplier;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.ElementFilter;

/* NO-AFU
   import org.checkerframework.common.wholeprograminference.WholeProgramInference;
*/

/**
 * A {@link SourceVisitor} that performs assignment and pseudo-assignment checking, method
 * invocation checking, and assignability checking. The visitor visits every construct in a program,
 * not just types.
 *
 * <p>This implementation uses the {@link AnnotatedTypeFactory} implementation provided by an
 * associated {@link BaseTypeChecker}; its visitor methods will invoke this factory on parts of the
 * AST to determine the "annotated type" of an expression. Then, the visitor methods will check the
 * types in assignments and pseudo-assignments using {@link #commonAssignmentCheck}, which
 * ultimately calls the {@link TypeHierarchy#isSubtype} method and reports errors that violate
 * Java's rules of assignment.
 *
 * <p>Note that since this implementation only performs assignment and pseudo-assignment checking,
 * other rules for custom type systems must be added in subclasses (e.g., dereference checking in
 * the {@link org.checkerframework.checker.nullness.NullnessChecker} is implemented in the {@link
 * org.checkerframework.checker.nullness.NullnessChecker}'s {@link TreeScanner#visitMemberSelect}
 * method).
 *
 * <p>This implementation does the following checks:
 *
 * <ol>
 *   <li><b>Assignment and Pseudo-Assignment Check</b>: It verifies that any assignment type-checks,
 *       using the {@link TypeHierarchy#isSubtype} method. This includes method invocation and
 *       method overriding checks.
 *   <li><b>Type Validity Check</b>: It verifies that any user-supplied type is a valid type, using
 *       one of the {@code isValidUse} methods.
 *   <li><b>(Re-)Assignability Check</b>: It verifies that any assignment is valid, using {@code
 *       Checker.isAssignable} method.
 * </ol>
 *
 * @see "JLS $4"
 * @see TypeHierarchy#isSubtype
 * @see AnnotatedTypeFactory
 */
public class BaseTypeVisitor<Factory extends GenericAnnotatedTypeFactory<?, ?, ?, ?>>
        extends SourceVisitor<Void, Void> {

    /** The {@link BaseTypeChecker} for error reporting. */
    protected final BaseTypeChecker checker;

    /** The factory to use for obtaining "parsed" version of annotations. */
    protected final Factory atypeFactory;

    /** The qualifier hierarchy. */
    protected final QualifierHierarchy qualHierarchy;

    /** The Annotated Type Hierarchy. */
    protected final TypeHierarchy typeHierarchy;

    /** The element for java.util.Vector#copyInto. */
    private final ExecutableElement vectorCopyInto;

    /** The type of java.util.Vector. */
    private final AnnotatedDeclaredType vectorType;

    /** The @java.lang.annotation.Target annotation. */
    protected final AnnotationMirror TARGET =
            AnnotationBuilder.fromClass(
                    elements,
                    java.lang.annotation.Target.class,
                    AnnotationBuilder.elementNamesValues("value", new ElementType[0]));

    /** The @{@link Deterministic} annotation. */
    protected final AnnotationMirror DETERMINISTIC =
            AnnotationBuilder.fromClass(elements, Deterministic.class);

    /** The @{@link SideEffectFree} annotation. */
    protected final AnnotationMirror SIDE_EFFECT_FREE =
            AnnotationBuilder.fromClass(elements, SideEffectFree.class);

    /** The @{@link Pure} annotation. */
    protected final AnnotationMirror PURE = AnnotationBuilder.fromClass(elements, Pure.class);

    /** The @{@link Impure} annotation. */
    protected final AnnotationMirror IMPURE = AnnotationBuilder.fromClass(elements, Impure.class);

    /** The {@code value} element/field of the @java.lang.annotation.Target annotation. */
    protected final ExecutableElement targetValueElement;

    /** The {@code when} element/field of the @Unused annotation. */
    protected final ExecutableElement unusedWhenElement;

    /** True if "-Ashowchecks" is enabled. */
    protected final boolean showchecks;

    /* NO-AFU True if "-Ainfer" was passed on the command line. */
    /* NO-AFU
    private final boolean infer;
    */

    /** True if "-AsuggestPureMethods" is enabled or "-Ainfer" was passed. */
    private final boolean suggestPureMethods;

    /**
     * True if "-AcheckPurityAnnotations" or "-AsuggestPureMethods" is enabled or "-Ainfer" was
     * passed.
     */
    private final boolean checkPurityAnnotations;

    /** True if "-AajavaChecks" is enabled. */
    private final boolean ajavaChecks;

    /** True if "-AassumeSideEffectFree" or "-AassumePure" is enabled. */
    private final boolean assumeSideEffectFree;

    /** True if "-AassumeDeterministic" or "-AassumePure" is enabled. */
    private final boolean assumeDeterministic;

    /** True if "-AassumePureGetters" is enabled. */
    public final boolean assumePureGetters;

    /** True if "-AcheckCastElementType" is enabled. */
    private final boolean checkCastElementType;

    /** True if "-AwarnRedundantAnnotations" is enabled. */
    protected final boolean warnRedundantAnnotations;

    /** True if "-AcheckEnclosingExpr" is enabled. */
    private final boolean checkEnclosingExpr;

    /** True if "-AignoreDeadCode" is enabled. */
    private final boolean ignoreDeadCode;

    /** True if "-Alint=cast:redundant" was passed on the command line. */
    private final boolean lintCastRedundantEnabled;

    /** True unless "-Alint=-cast:unsafe" was passed on the command line. */
    private final boolean lintCastUnsafeEnabled;

    /** True unless "-Alint=-instanceof:unsafe" was passed on the command line. */
    private final boolean lintInstanceofUnsafeEnabled;

    /** The tree of the enclosing method that is currently being visited, if any. */
    protected @Nullable MethodTree methodTree = null;

    /**
     * The number of seconds that typechecking must take for a single tree, to issue a "slow
     * typechecking" warning; default 45.
     */
    protected final long slowTypecheckingSeconds;

    /**
     * The tree of the most recent "slow typechecking" warning. This is used to avoid warning about
     * both a subtree and a supertree.
     */
    protected @Nullable Tree slowTypecheckingTree = null;

    /**
     * Create a new BaseTypeChecker.
     *
     * @param checker the type-checker associated with this visitor (for callbacks to {@link
     *     TypeHierarchy#isSubtype})
     */
    public BaseTypeVisitor(BaseTypeChecker checker) {
        this(checker, null);
    }

    /**
     * Constructor for creating a BaseTypeVisitor.
     *
     * @param checker the type-checker associated with this visitor
     * @param typeFactory the type factory, or null. If null, this calls {@link #createTypeFactory}.
     */
    @SuppressWarnings("this-escape")
    protected BaseTypeVisitor(BaseTypeChecker checker, @Nullable Factory typeFactory) {
        super(checker);

        this.checker = checker;
        this.atypeFactory = typeFactory == null ? createTypeFactory() : typeFactory;
        this.qualHierarchy = atypeFactory.getQualifierHierarchy();
        this.typeHierarchy = atypeFactory.getTypeHierarchy();
        this.typeValidator = createTypeValidator();
        ProcessingEnvironment env = checker.getProcessingEnvironment();
        this.vectorCopyInto = TreeUtils.getMethod("java.util.Vector", "copyInto", 1, env);
        this.vectorType =
                atypeFactory.fromElement(elements.getTypeElement(Vector.class.getCanonicalName()));
        targetValueElement = TreeUtils.getMethod(Target.class, "value", 0, env);
        unusedWhenElement = TreeUtils.getMethod(Unused.class, "when", 0, env);
        showchecks = checker.getBooleanOption("showchecks");
        /* NO-AFU
               infer = checker.hasOption("infer");
        */
        suggestPureMethods = checker.getBooleanOption("suggestPureMethods"); // NO-AFU || infer;
        checkPurityAnnotations =
                checker.getBooleanOption("checkPurityAnnotations") || suggestPureMethods;
        warnRedundantAnnotations = checker.getBooleanOption("warnRedundantAnnotations");
        checkEnclosingExpr = checker.getBooleanOption("checkEnclosingExpr");
        ignoreDeadCode = checker.getBooleanOption("ignoreDeadCode");

        boolean ajavaChecksOptions = checker.getBooleanOption("ajavaChecks");
        if (ajavaChecksOptions) {
            // TODO: Make annotation insertion work for Java 21.
            String release = SystemUtil.getReleaseValue(env);
            release = release != null ? release : String.valueOf(SystemUtil.jreVersion);
            ajavaChecks = Integer.valueOf(release) < 21;
        } else {
            ajavaChecks = false;
        }

        assumeSideEffectFree =
                checker.getBooleanOption("assumeSideEffectFree")
                        || checker.getBooleanOption("assumePure");
        assumeDeterministic =
                checker.getBooleanOption("assumeDeterministic")
                        || checker.getBooleanOption("assumePure");
        assumePureGetters = checker.getBooleanOption("assumePureGetters");
        checkCastElementType = checker.getBooleanOption("checkCastElementType");
        lintCastRedundantEnabled = checker.getLintOption("cast:redundant", false);
        lintCastUnsafeEnabled = checker.getLintOption("cast:unsafe", true);
        lintInstanceofUnsafeEnabled = checker.getLintOption("instanceof:unsafe", true);

        // This construct is because `slowTypecheckingSeconds` is a final variable.
        long slowTypecheckingSecondsOption;
        try {
            slowTypecheckingSecondsOption =
                    Integer.parseInt(checker.getOption("slowTypecheckingSeconds", "45"));
        } catch (NumberFormatException e) {
            slowTypecheckingSecondsOption = 45;
        }
        slowTypecheckingSeconds = slowTypecheckingSecondsOption;
    }

    /** An array containing just {@code BaseTypeChecker.class}. */
    private static final Class<?>[] baseTypeCheckerClassArray =
            new Class<?>[] {BaseTypeChecker.class};

    /**
     * Constructs an instance of the appropriate type factory for the implemented type system.
     *
     * <p>The default implementation uses the checker naming convention to create the appropriate
     * type factory. If no factory is found, it returns {@link BaseAnnotatedTypeFactory}. It
     * reflectively invokes the constructor that accepts this checker and compilation unit tree (in
     * that order) as arguments.
     *
     * <p>Subclasses have to override this method to create the appropriate visitor if they do not
     * follow the checker naming convention.
     *
     * @return the appropriate type factory
     */
    @SuppressWarnings({
        "unchecked", // unchecked cast to type variable
        // The cast type has the qualifiers of the operand, which Factory need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    protected Factory createTypeFactory() {
        // Try to reflectively load the type factory.
        Class<?> checkerClass = checker.getClass();
        Object[] checkerArray = new Object[] {checker};
        while (checkerClass != BaseTypeChecker.class) {
            AnnotatedTypeFactory result =
                    BaseTypeChecker.invokeConstructorFor(
                            BaseTypeChecker.getRelatedClassName(
                                    checkerClass, "AnnotatedTypeFactory"),
                            baseTypeCheckerClassArray,
                            checkerArray);
            if (result != null) {
                return (Factory) result;
            }
            checkerClass = checkerClass.getSuperclass();
        }
        try {
            return (Factory) new BaseAnnotatedTypeFactory(checker);
        } catch (Exception e) {
            throw new BugInCF(
                    "Unexpected "
                            + e.getClass().getSimpleName()
                            + " when invoking BaseAnnotatedTypeFactory for checker "
                            + checker.getClass().getSimpleName(),
                    e);
        }
    }

    public final Factory getTypeFactory() {
        return atypeFactory;
    }

    /**
     * A public variant of {@link #createTypeFactory}. Only use this if you know what you are doing.
     *
     * @return the appropriate type factory
     */
    public Factory createTypeFactoryPublic() {
        return createTypeFactory();
    }

    // **********************************************************************
    // Responsible for updating the factory for the location (for performance)
    // **********************************************************************

    @Override
    public void setRoot(CompilationUnitTree newRoot) {
        atypeFactory.setRoot(newRoot);
        super.setRoot(newRoot);
        validatedTypes.clear();
        testJointJavacJavaParserVisitor();
        testAnnotationInsertion();
    }

    /**
     * The {@code Tree.Kind.SWITCH_EXPRESSION} constant if it exists at runtime (JDK 14+), otherwise
     * {@code null}.
     */
    private static final Tree.@Nullable Kind SWITCH_EXPRESSION_KIND;

    static {
        Tree.Kind k;
        try {
            k = Tree.Kind.valueOf("SWITCH_EXPRESSION");
        } catch (IllegalArgumentException e) {
            // Running on a JDK that does not have switch expressions.
            k = null;
        }
        SWITCH_EXPRESSION_KIND = k;
    }

    @Override
    public Void scan(@Nullable Tree tree, Void p) {
        if (tree == null) {
            return null;
        }
        if (ignoreDeadCode
                && tree instanceof ExpressionTree
                && atypeFactory.isUnreachable((ExpressionTree) tree)) {
            // Do not descend into, or check, dead code.
            return null;
        }
        if (tree instanceof VariableTree && checker.shouldSkipDefs((VariableTree) tree)) {
            // Do not check the declaration or descend into its initializer. Checking here rather
            // than in visitVariable also skips the checks of overrides of visitVariable.
            return null;
        }
        if (getCurrentPath() != null) {
            this.atypeFactory.setVisitorTreePath(new TreePath(getCurrentPath(), tree));
        }
        if (SWITCH_EXPRESSION_KIND != null && tree.getKind() == SWITCH_EXPRESSION_KIND) {
            visitSwitchExpression17(tree);
            return null;
        }
        return super.scan(tree, p);
    }

    /**
     * Test {@link org.checkerframework.framework.ajava.JointJavacJavaParserVisitor} if the checker
     * has the "ajavaChecks" option.
     *
     * <p>Parse the current source file with JavaParser and check that the AST can be matched with
     * the Tree produced by javac. Crash if not.
     *
     * <p>Subclasses may override this method to disable the test even if the "ajavaChecks" option
     * is provided.
     */
    protected void testJointJavacJavaParserVisitor() {
        if (root == null || !ajavaChecks) {
            return;
        }

        Map<Tree, com.github.javaparser.ast.Node> treePairs = new HashMap<>();
        try (InputStream reader = root.getSourceFile().openInputStream()) {
            CompilationUnit javaParserRoot = JavaParserUtil.parseCompilationUnit(reader);
            JavaParserUtil.concatenateAddedStringLiterals(javaParserRoot);
            new JointVisitorWithDefaultAction() {
                @Override
                public void defaultJointAction(
                        Tree javacTree, com.github.javaparser.ast.Node javaParserNode) {
                    treePairs.put(javacTree, javaParserNode);
                }
            }.visitCompilationUnit(root, javaParserRoot);
            ExpectedTreesVisitor expectedTreesVisitor = new ExpectedTreesVisitor();
            expectedTreesVisitor.visitCompilationUnit(root, null);
            for (Tree expected : expectedTreesVisitor.getTrees()) {
                if (!treePairs.containsKey(expected)) {
                    long startpos = TreeUtils.getStartPosition(expected);
                    throw new BugInCF(
                            "Javac tree not matched to JavaParser node: %s [%s @ %d], in file: %s",
                            expected,
                            expected.getClass(),
                            startpos,
                            root.getSourceFile().getName());
                }
            }
        } catch (IOException e) {
            throw new BugInCF("Error reading Java source file", e);
        }
    }

    /**
     * Tests {@link org.checkerframework.framework.ajava.InsertAjavaAnnotations} if the checker has
     * the "ajavaChecks" option.
     *
     * <ol>
     *   <li>Parses the current file with JavaParser.
     *   <li>Removes all annotations.
     *   <li>Reinserts the annotations.
     *   <li>Throws an exception if the ASTs are not the same.
     * </ol>
     *
     * <p>Subclasses may override this method to disable the test even if the option is provided.
     */
    protected void testAnnotationInsertion() {
        if (root == null || !ajavaChecks) {
            return;
        }

        CompilationUnit originalAst;
        try (InputStream originalInputStream = root.getSourceFile().openInputStream()) {
            originalAst = JavaParserUtil.parseCompilationUnit(originalInputStream);
        } catch (IOException e) {
            throw new BugInCF("Error while reading Java file: " + root.getSourceFile().toUri(), e);
        }

        CompilationUnit astWithoutAnnotations = originalAst.clone();
        JavaParserUtil.clearAnnotations(astWithoutAnnotations);
        String withoutAnnotations = new DefaultPrettyPrinter().print(astWithoutAnnotations);

        String withAnnotations;
        try (InputStream annotationInputStream = root.getSourceFile().openInputStream()) {
            withAnnotations =
                    new InsertAjavaAnnotations(elements)
                            .insertAnnotations(
                                    annotationInputStream,
                                    withoutAnnotations,
                                    System.lineSeparator());
        } catch (IOException e) {
            throw new BugInCF("Error while reading Java file: " + root.getSourceFile().toUri(), e);
        }

        CompilationUnit modifiedAst = null;
        try {
            modifiedAst = JavaParserUtil.parseCompilationUnit(withAnnotations);
        } catch (ParseProblemException e) {
            throw new BugInCF(
                    "Failed to parse code after annotation insertion: " + withAnnotations, e);
        }

        AnnotationEqualityVisitor visitor = new AnnotationEqualityVisitor();
        originalAst.accept(visitor, modifiedAst);
        if (!visitor.getAnnotationsMatch()) {
            throw new BugInCF(
                    String.join(
                            System.lineSeparator(),
                            "Sanity check of erasing then reinserting annotations produced a"
                                    + " different AST.",
                            "File: " + root.getSourceFile(),
                            "Node class: "
                                    + visitor.getMismatchedNode1().getClass().getSimpleName(),
                            "Original node: " + oneLine(visitor.getMismatchedNode1()),
                            "Node with annotations re-inserted: "
                                    + oneLine(visitor.getMismatchedNode2()),
                            "Original annotations: "
                                    + visitor.getMismatchedNode1().getAnnotations(),
                            "Re-inserted annotations: "
                                    + visitor.getMismatchedNode2().getAnnotations(),
                            "Original AST:",
                            originalAst.toString(),
                            "Ast with annotations re-inserted: " + modifiedAst));
        }
    }

    /**
     * Replace newlines in the printed representation by spaces.
     *
     * @param arg an object to format
     * @return the object's toString representation, on one line
     */
    private String oneLine(Object arg) {
        return arg.toString().replace(System.lineSeparator(), " ");
    }

    /**
     * Type-check tree and skips classes specified by the skipDef option. Subclasses should override
     * {@link #processClassTree(ClassTree)} instead of this method.
     *
     * @param tree class to check
     * @param p null
     * @return null
     */
    @Override
    public final Void visitClass(ClassTree tree, Void p) {
        if (checker.shouldSkipDefs(tree) || checker.shouldSkipFiles(tree)) {
            // Not "return super.visitClass(tree, p);" because that would recursively call
            // visitors on subtrees; we want to skip the class entirely.
            return null;
        }

        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        // The scanner's current path is the path to this class. Record it in the shared
        // TreePathCacher before the flow analysis below looks the class path up, and use it as the
        // visitor path, instead of searching the compilation unit for it: that search costs
        // O(file) per class, which is quadratic over a file with many anonymous or local classes.
        TreePath classPath = getCurrentPath();
        @SuppressWarnings("interning:not.interned") // reference equality of trees
        boolean currentPathIsClassPath = classPath != null && classPath.getLeaf() == tree;
        if (currentPathIsClassPath) {
            checker.getTreePathCacher().addPath(tree, classPath);
        } else {
            classPath = checker.getTreePathCacher().getPath(root, tree);
        }

        atypeFactory.preProcessClassTree(tree);

        TreePath preTreePath = atypeFactory.getVisitorTreePath();
        MethodTree preMT = methodTree;

        atypeFactory.setVisitorTreePath(classPath);
        methodTree = null;

        try {
            processClassTree(tree);
            atypeFactory.postProcessClassTree(tree);
        } finally {
            atypeFactory.setVisitorTreePath(preTreePath);
            methodTree = preMT;
        }

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return null;
    }

    /**
     * Issue a warning if type-checking took too long.
     *
     * @param tree the tree being type-checked
     * @param startSlowTypeCheckingTree the value of {@link #slowTypecheckingTree}, when
     *     type-checking of {@code tree} began
     * @param startMillis the time when type-checking of {@code tree} began
     */
    private final void checkSlowTypechecking(
            Tree tree, @FindDistinct Tree startSlowTypeCheckingTree, long startMillis) {
        if (startSlowTypeCheckingTree == slowTypecheckingTree) {
            long timeMillis = System.currentTimeMillis() - startMillis;
            if (timeMillis > slowTypecheckingSeconds * 1000) {
                // No warning for extremely long source code.
                // Use end-position - start-position as a cheap proxy for tree size, instead
                // of materializing tree.toString().
                long startPos = TreeUtils.getStartPosition(tree);
                long endPos = TreeUtils.getEndPosition(root, tree);
                if (startPos != javax.tools.Diagnostic.NOPOS
                        && endPos != javax.tools.Diagnostic.NOPOS
                        && (endPos - startPos) < 200000) {
                    checker.reportWarning(tree, "slow.typechecking", timeMillis / 1000);
                }
                slowTypecheckingTree = tree;
            }
        }
    }

    @Override
    public Void visitPackage(PackageTree tree, Void p) {
        PackageElement elt = TreeUtils.elementFromDeclaration(tree);
        if (elt != null) {
            processPackageTree(tree, elt);
        }
        // Scan the annotations, which are declaration annotations to be checked like those on any
        // other declaration, but not the package name.  The name is this declaration's own, not a
        // use of the package, and scanning it as an expression makes a checker that reports on
        // uses -- the Report Checker, for one -- report the package as using itself.
        return scan(tree.getAnnotations(), p);
    }

    /**
     * Type-checks a package declaration, that is, the {@code package} clause of a {@code
     * package-info.java}.
     *
     * <p>A package declaration contains no code, so unlike {@link #processClassTree} this sees only
     * the declaration annotations written on the package. It is the hook for checking those: an
     * annotation whose {@code @Target} includes {@code PACKAGE} can be written on a package and can
     * contradict another one there exactly as it can on a class.
     *
     * @param tree the package declaration
     * @param elt the package declared by {@code tree}
     */
    public void processPackageTree(PackageTree tree, PackageElement elt) {
        checkConflictingAnnotatedFor(tree, elt);
        atypeFactory.getQualifierDefaults().checkDefaultQualifiers(elt, tree);
        checkQualifierParameterOnDeclaration(tree, elt);
    }

    /**
     * Checks the {@code @HasQualifierParameter} and {@code @NoQualifierParameter} annotations
     * written on {@code elt}, which may be a class or a package.
     *
     * <p>Both annotations' {@code @Target} includes {@code PACKAGE}, and
     * {@code @HasQualifierParameter} has an {@code applyToSubpackages} element, so both are
     * meaningful on a package; only the two checks that do not involve supertypes apply there.
     * {@code missing.has.qual.param} is not among them: it asks whether a declaration inherits a
     * qualifier parameter it does not itself declare, and a package extends nothing.
     *
     * @param tree the declaration to report on
     * @param elt the declaration's element
     */
    private void checkQualifierParameterOnDeclaration(Tree tree, Element elt) {
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            if (!atypeFactory.hasExplicitQualifierParameterInHierarchy(elt, top)
                    && atypeFactory.getDeclAnnotation(elt, HasQualifierParameter.class) != null) {
                // The argument to a @HasQualifierParameter annotation must be the top type in the
                // type system.
                checker.reportError(tree, "invalid.qual.param", top);
                break;
            }
            if (atypeFactory.hasExplicitQualifierParameterInHierarchy(elt, top)
                    && atypeFactory.hasExplicitNoQualifierParameterInHierarchy(elt, top)) {
                checker.reportError(tree, "conflicting.qual.param", top);
            }
        }
    }

    /**
     * Type-check classTree. Subclasses should override this method instead of {@link
     * #visitClass(ClassTree, Void)}.
     *
     * @param classTree class to check
     */
    public void processClassTree(ClassTree classTree) {
        TypeElement classElt = TreeUtils.elementFromDeclaration(classTree);
        checkConflictingAnnotatedFor(classTree, classElt);
        if (classElt != null) {
            atypeFactory.getQualifierDefaults().checkDefaultQualifiers(classElt, classTree);
        }
        checkFieldInvariantDeclarations(classTree);
        if (!TreeUtils.hasExplicitConstructor(classTree)) {
            checkDefaultConstructor(classTree);
        }

        AnnotatedDeclaredType classType = atypeFactory.getAnnotatedType(classTree);
        atypeFactory.getDependentTypesHelper().checkClassForErrorExpressions(classTree, classType);
        // The type of an anonymous class gets the annotations written in its class instance
        // creation expression, whose type visitNewClass validates.
        if (!TreeUtils.isAnonymousClass(classTree)) {
            validateType(classTree, classType);
        }

        Tree ext = classTree.getExtendsClause();
        if (ext != null) {
            AnnotatedTypeMirror superClass = atypeFactory.getTypeOfExtendsImplements(ext);
            validateType(ext, superClass);
        }

        List<? extends Tree> impls = classTree.getImplementsClause();
        if (impls != null) {
            for (Tree im : impls) {
                AnnotatedTypeMirror superInterface = atypeFactory.getTypeOfExtendsImplements(im);
                validateType(im, superInterface);
            }
        }

        warnInvalidPolymorphicQualifier(classTree);

        checkExtendsAndImplements(classTree);

        checkInheritedTypeArguments(classTree);

        checkQualifierParameter(classTree);

        super.visitClass(classTree, null);
    }

    /**
     * A TreeScanner that issues an "invalid.polymorphic.qualifier" error for each {@link
     * AnnotationTree} that is a polymorphic qualifier. The second parameter is added to the error
     * message and should explain the location.
     */
    private final TreeScanner<Void, String> polyTreeScanner =
            new TreeScanner<Void, String>() {
                @Override
                public Void visitAnnotation(AnnotationTree annoTree, String location) {
                    AnnotationMirror written = TreeUtils.annotationFromAnnotationTree(annoTree);
                    AnnotationMirror anno = atypeFactory.asSupportedQualifier(written);
                    if (anno != null && qualHierarchy.isPolymorphicQualifier(anno)) {
                        checker.reportError(
                                annoTree, "invalid.polymorphic.qualifier", written, location);
                    }
                    return super.visitAnnotation(annoTree, location);
                }
            };

    /**
     * Issues an "invalid.polymorphic.qualifier" error for all polymorphic annotations written on
     * the class declaration.
     *
     * @param classTree the class to check
     */
    protected void warnInvalidPolymorphicQualifier(ClassTree classTree) {
        if (TreeUtils.isAnonymousClass(classTree)) {
            // Anonymous class can have polymorphic annotations, so don't check them.
            return;
        }
        classTree.getModifiers().accept(polyTreeScanner, "in a class declaration");
        if (classTree.getExtendsClause() != null) {
            classTree.getExtendsClause().accept(polyTreeScanner, "in a class declaration");
        }
        for (Tree tree : classTree.getImplementsClause()) {
            tree.accept(polyTreeScanner, "in a class declaration");
        }
        for (Tree tree : classTree.getTypeParameters()) {
            tree.accept(polyTreeScanner, "in a class declaration");
        }
    }

    /**
     * Issues an "invalid.polymorphic.qualifier" error for all polymorphic annotations written on
     * the type parameters declaration.
     *
     * @param typeParameterTrees the type parameters to check
     */
    protected void warnInvalidPolymorphicQualifier(
            List<? extends TypeParameterTree> typeParameterTrees) {
        for (Tree tree : typeParameterTrees) {
            tree.accept(polyTreeScanner, "in a type parameter");
        }
    }

    /**
     * Issues an error if {@code classTree} has polymorphic fields but is not annotated with
     * {@code @HasQualifierParameter}. Always issue a warning if the type of a static field is
     * annotated with a polymorphic qualifier.
     *
     * <p>Issues an error if {@code classTree} extends or implements a class/interface that has a
     * qualifier parameter, but this class does not.
     *
     * @param classTree the ClassTree to check for polymorphic fields
     */
    protected void checkQualifierParameter(ClassTree classTree) {
        // Set of polymorphic qualifiers for hierarchies that do not have a qualifier parameter and
        // therefore cannot appear on a field.
        AnnotationMirrorSet illegalOnFieldsPolyQual = new AnnotationMirrorSet();
        TypeElement classElement = TreeUtils.elementFromDeclaration(classTree);
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror poly = qualHierarchy.getPolymorphicAnnotation(top);
            // else {
            // If there is no polymorphic qualifier in the hierarchy, it could still have a
            // @HasQualifierParameter that must be checked.
            // }

            if (!atypeFactory.hasExplicitQualifierParameterInHierarchy(classElement, top)
                    && atypeFactory.getDeclAnnotation(classElement, HasQualifierParameter.class)
                            != null) {
                // The argument to a @HasQualifierParameter annotation must be the top type in the
                // type system.
                checker.reportError(classTree, "invalid.qual.param", top);
                break;
            }

            if (atypeFactory.hasExplicitQualifierParameterInHierarchy(classElement, top)
                    && atypeFactory.hasExplicitNoQualifierParameterInHierarchy(classElement, top)) {
                checker.reportError(classTree, "conflicting.qual.param", top);
            }

            if (atypeFactory.hasQualifierParameterInHierarchy(classElement, top)) {
                continue;
            }

            if (poly != null) {
                illegalOnFieldsPolyQual.add(poly);
            }
            Element extendsEle = TypesUtils.getTypeElement(classElement.getSuperclass());
            if (extendsEle != null
                    && atypeFactory.hasQualifierParameterInHierarchy(extendsEle, top)) {
                checker.reportError(classTree, "missing.has.qual.param", top);
            } else {
                for (TypeMirror interfaceType : classElement.getInterfaces()) {
                    Element interfaceEle = TypesUtils.getTypeElement(interfaceType);
                    if (atypeFactory.hasQualifierParameterInHierarchy(interfaceEle, top)) {
                        checker.reportError(classTree, "missing.has.qual.param", top);
                        break; // only issue error once
                    }
                }
            }
        }

        for (Tree mem : classTree.getMembers()) {
            if (mem instanceof VariableTree) {
                AnnotatedTypeMirror fieldType = atypeFactory.getAnnotatedType(mem);
                List<DiagMessage> hasInvalidPoly;
                if (ElementUtils.isStatic(TreeUtils.elementFromDeclaration((VariableTree) mem))) {
                    // A polymorphic qualifier is not allowed on a static field even if the class
                    // has a qualifier parameter.
                    hasInvalidPoly =
                            hasInvalidPolyScanner.visit(
                                    fieldType, qualHierarchy.getPolymorphicAnnotations());
                } else {
                    hasInvalidPoly =
                            hasInvalidPolyScanner.visit(fieldType, illegalOnFieldsPolyQual);
                }
                for (DiagMessage dm : hasInvalidPoly) {
                    checker.report(mem, dm);
                }
            }
        }
    }

    /**
     * A scanner that given a set of polymorphic qualifiers, returns a list of errors reporting a
     * use of one of the polymorphic qualifiers.
     */
    private final HasInvalidPolyScanner hasInvalidPolyScanner = new HasInvalidPolyScanner();

    /**
     * A scanner that given a set of polymorphic qualifiers, returns a list of errors reporting a
     * use of one of the polymorphic qualifiers.
     */
    static class HasInvalidPolyScanner
            extends SimpleAnnotatedTypeScanner<List<DiagMessage>, AnnotationMirrorSet> {

        /** Create HasInvalidPolyScanner. */
        private HasInvalidPolyScanner() {
            super(DiagMessage::mergeLists, Collections.emptyList());
        }

        @Override
        protected List<DiagMessage> defaultAction(
                AnnotatedTypeMirror type, AnnotationMirrorSet polys) {
            if (type == null) {
                return Collections.emptyList();
            }

            for (AnnotationMirror poly : polys) {
                if (type.hasAnnotation(poly)) {
                    return Collections.singletonList(
                            DiagMessage.error("invalid.polymorphic.qualifier.use", poly));
                }
            }
            return Collections.emptyList();
        }
    }

    /**
     * In {@code @A class X extends @B Y implements @C Z {}}, enforce that {@code @A} must be a
     * subtype of {@code @B} and {@code @C}.
     *
     * <p>Also validate the types of the extends and implements clauses.
     *
     * @param classTree class tree to check
     */
    protected void checkExtendsAndImplements(ClassTree classTree) {
        if (TreeUtils.isAnonymousClass(classTree)) {
            // Don't check extends clause on anonymous classes.
            return;
        }
        if (classTree.getExtendsClause() == null && classTree.getImplementsClause().isEmpty()) {
            // Nothing to do
            return;
        }

        TypeMirror classType = TreeUtils.typeOf(classTree);
        AnnotationMirrorSet classBounds = atypeFactory.getTypeDeclarationBounds(classType);
        // If "@B class Y extends @A X {}", then enforce that @B must be a subtype of @A.
        // classTree.getExtendsClause() is null when there is no explicitly-written extends clause,
        // as in "class X {}". This is equivalent to writing "class X extends @Top Object {}", so
        // there is no need to do any subtype checking.
        if (classTree.getExtendsClause() != null) {
            Tree boundClause = classTree.getExtendsClause();
            checkExtendsOrImplements(boundClause, classBounds, classType, true);
        }
        // Do the same check as above for implements clauses.
        for (Tree boundClause : classTree.getImplementsClause()) {
            checkExtendsOrImplements(boundClause, classBounds, classType, false);
        }
    }

    /**
     * Reports an error if the class inherits a generic class or interface through several of its
     * direct supertypes, with type arguments that differ in their qualifiers. Java requires only
     * that the Java types of the type arguments are the same (JLS 8.1.5). With different
     * qualifiers, the type of the class would depend on the path along which it is viewed as the
     * supertype.
     *
     * <p>Any two types of the same class or interface must be comparable; see {@link
     * #findIncomparable}. Does not report a conflict in a class or interface for which a direct
     * supertype already has one, because that is reported at the declaration of that supertype.
     *
     * @param classTree a class declaration
     */
    private void checkInheritedTypeArguments(ClassTree classTree) {
        // Enum<E>, the superclass of an enum E, is not written, but is a Comparable<E>. The other
        // supertypes that are not written, such as Object and Record, have no generic supertypes.
        boolean hasSuperclass =
                classTree.getExtendsClause() != null || classTree.getKind() == Tree.Kind.ENUM;
        if (classTree.getImplementsClause().size() + (hasSuperclass ? 1 : 0) < 2) {
            return;
        }
        AnnotatedDeclaredType classType =
                atypeFactory.getAnnotatedType(TreeUtils.elementFromDeclaration(classTree));
        // The types of each generic class or interface that the class inherits.
        Map<Element, List<AnnotatedDeclaredType>> inherited = new HashMap<>();
        // Two incomparable types of a class or interface.
        Map<Element, Pair<AnnotatedDeclaredType, AnnotatedDeclaredType>> conflicts =
                new LinkedHashMap<>();
        Set<Element> conflictsInSupertype = new HashSet<>();
        for (AnnotatedDeclaredType directSupertype : classType.directSupertypes()) {
            Map<Element, List<AnnotatedDeclaredType>> inheritedHere = new LinkedHashMap<>();
            addGenericType(directSupertype, inheritedHere);
            for (AnnotatedDeclaredType supertype : AnnotatedTypes.getSuperTypes(directSupertype)) {
                addGenericType(supertype, inheritedHere);
            }
            inheritedHere.forEach((element, typesHere) -> {
                if (findIncomparable(typesHere, typesHere) != null) {
                    conflictsInSupertype.add(element);
                    return;
                }
                List<AnnotatedDeclaredType> others = inherited.putIfAbsent(element, typesHere);
                if (others != null && !conflicts.containsKey(element)) {
                    Pair<AnnotatedDeclaredType, AnnotatedDeclaredType> conflict =
                            findIncomparable(others, typesHere);
                    if (conflict != null) {
                        conflicts.put(element, conflict);
                    }
                    others.addAll(typesHere);
                }
            });
        }
        conflicts.keySet().removeAll(conflictsInSupertype);

        conflicts.forEach((element, conflict) -> {
            // A conflict for List<E> implies one for Collection<E>; report only the former.
            for (Element other : conflicts.keySet()) {
                if (!other.equals(element)
                        && TypesUtils.isErasedSubtype(other.asType(), element.asType(), types)) {
                    return;
                }
            }
            checker.reportError(
                    classTree,
                    "declaration.inconsistent.supertype.arguments",
                    conflict.first,
                    conflict.second);
        });
    }

    /**
     * Adds {@code type} to the list for its class or interface, if it has type arguments.
     *
     * @param type a type
     * @param genericTypes a map from a generic class or interface to types of it; side-effected
     */
    private static void addGenericType(
            AnnotatedDeclaredType type, Map<Element, List<AnnotatedDeclaredType>> genericTypes) {
        if (!type.getTypeArguments().isEmpty()) {
            genericTypes
                    .computeIfAbsent(type.getUnderlyingType().asElement(), e -> new ArrayList<>(1))
                    .add(type);
        }
    }

    /**
     * Returns a type in {@code types1} and one in {@code types2} neither of which is a subtype of
     * the other. All types are of the same class or interface, so without a type parameter that is
     * {@code @Covariant}, these are two types with different qualifiers on their type arguments.
     *
     * <p>Every pair must be compared: for a {@code Pair} with covariant type parameters, {@code
     * Pair<@Nullable A, @Nullable B>} is comparable with both {@code Pair<A, @Nullable B>} and
     * {@code Pair<@Nullable A, B>}, but those two are incomparable.
     *
     * @param types1 types of a class or interface
     * @param types2 types of the same class or interface; may be {@code types1}
     * @return two incomparable types, or null if there are none
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    private @Nullable Pair<AnnotatedDeclaredType, AnnotatedDeclaredType> findIncomparable(
            List<AnnotatedDeclaredType> types1, List<AnnotatedDeclaredType> types2) {
        for (int i = 0; i < types1.size(); i++) {
            AnnotatedDeclaredType type1 = types1.get(i);
            // Within one list, compare each pair only once.
            for (int j = types1 == types2 ? i + 1 : 0; j < types2.size(); j++) {
                AnnotatedDeclaredType type2 = types2.get(j);
                if (!type1.equals(type2)
                        && !typeHierarchy.isSubtype(type1, type2)
                        && !typeHierarchy.isSubtype(type2, type1)) {
                    return Pair.of(type1, type2);
                }
            }
        }
        return null;
    }

    /**
     * Helper for {@link #checkExtendsAndImplements} that checks one extends or implements clause.
     *
     * <p>This method performs two checks for the given extends or implements clause.
     *
     * <p>First, it invokes {@link #checkAnnotationOnSupertype}. Its default implementation reports
     * an error for an explicitly written main annotation on the supertype. A checker that permits
     * such annotations, such as the {@link org.checkerframework.checker.tainting.TaintingVisitor
     * Tainting Checker}, may override that method to suppress the error.
     *
     * <p>Second, it checks that the type-declaration bounds of the class being declared are
     * subtypes of the bounds specified by this extends or implements clause. For each qualifier
     * hierarchy without an explicitly written annotation, {@link
     * AnnotatedTypeFactory#getTypeOfExtendsImplements} uses the type-declaration bound of the class
     * or interface named by the clause. Those bounds are first viewpoint-adapted to the bounds of
     * the class being declared, so that a supertype declared with a receiver-dependent bound can be
     * extended or implemented. This check is necessary even if {@link #checkAnnotationOnSupertype}
     * rejects explicitly written annotations, and it is performed for every clause because each
     * clause can have different annotations.
     *
     * @param boundClause an extends or implements clause
     * @param classBounds the type declarations bounds to check for consistency with {@code
     *     boundClause}
     * @param classType the type being declared
     * @param isExtends true for an extends clause, false for an implements clause
     */
    protected void checkExtendsOrImplements(
            Tree boundClause,
            AnnotationMirrorSet classBounds,
            TypeMirror classType,
            boolean isExtends) {
        checkAnnotationOnSupertype(boundClause);
        AnnotatedTypeMirror boundType = atypeFactory.getTypeOfExtendsImplements(boundClause);
        // Adapt the supertype's bounds to the subclass's, so that "@A class Y extends X {}" is
        // allowed when X is declared with a receiver-dependent bound.  Without an adapter this is
        // just boundType's own qualifiers.
        AnnotationMirrorSet adaptedSuperBounds =
                atypeFactory.getViewpointAdaptedTypeDeclarationBounds(classBounds, boundType);
        TypeMirror boundTM = boundType.getUnderlyingType();
        for (AnnotationMirror classAnno : classBounds) {
            AnnotationMirror boundAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(adaptedSuperBounds, classAnno);
            checkExtendsOrImplementsStartDiagnostic(
                    boundClause, classAnno, classType, boundAnno, boundTM, isExtends);
            boolean success =
                    qualHierarchy.isSubtypeShallow(classAnno, classType, boundAnno, boundTM);
            if (!success) {
                checker.reportError(
                        boundClause,
                        (isExtends
                                ? "declaration.inconsistent.with.extends.clause"
                                : "declaration.inconsistent.with.implements.clause"),
                        classAnno,
                        boundAnno);
            }
            checkExtendsOrImplementsEndDiagnostic(
                    success, boundClause, classAnno, classType, boundAnno, boundTM, isExtends);
        }
    }

    /**
     * Prints a diagnostic before checking an extends or implements clause, if the {@code
     * -Ashowchecks} command-line option is provided.
     *
     * @param boundClause an extends or implements clause
     * @param classAnno the annotation on the class declaration
     * @param classType the type being declared
     * @param boundAnno the annotation on the extends or implements clause
     * @param boundTM the type of the extends or implements clause
     * @param isExtends true for an extends clause, false for an implements clause
     */
    protected final void checkExtendsOrImplementsStartDiagnostic(
            Tree boundClause,
            AnnotationMirror classAnno,
            TypeMirror classType,
            AnnotationMirror boundAnno,
            TypeMirror boundTM,
            boolean isExtends) {
        if (showchecks) {
            String clause = isExtends ? "extends" : "implements";
            System.out.printf(
                    "%s about to test whether the class declaration annotation is a subtype of the %s clause annotation (at %s): %s tree = %s %s%n     actual: %s %s%n   expected: %s %s%n",
                    this.getClass().getSimpleName(),
                    clause,
                    fileAndLineNumber(boundClause),
                    clause,
                    boundClause.getKind(),
                    boundClause,
                    classAnno,
                    classType,
                    boundAnno,
                    boundTM);
        }
    }

    /**
     * Prints a diagnostic after checking an extends or implements clause, if the {@code
     * -Ashowchecks} command-line option is provided.
     *
     * @param success whether the check succeeded or failed
     * @param boundClause an extends or implements clause
     * @param classAnno the annotation on the class declaration
     * @param classType the type being declared
     * @param boundAnno the annotation on the extends or implements clause
     * @param boundTM the type of the extends or implements clause
     * @param isExtends true for an extends clause, false for an implements clause
     */
    protected final void checkExtendsOrImplementsEndDiagnostic(
            boolean success,
            Tree boundClause,
            AnnotationMirror classAnno,
            TypeMirror classType,
            AnnotationMirror boundAnno,
            TypeMirror boundTM,
            boolean isExtends) {
        if (showchecks) {
            String clause = isExtends ? "extends" : "implements";
            System.out.printf(
                    " %s: class declaration annotation %s subtype of %s clause annotation  (at %s): %s tree = %s %s%n     actual: %s %s%n   expected: %s %s%n",
                    success ? "success" : "FAILURE",
                    success ? "is" : "is not",
                    clause,
                    fileAndLineNumber(boundClause),
                    clause,
                    boundClause.getKind(),
                    boundClause,
                    classAnno,
                    classType,
                    boundAnno,
                    boundTM);
        }
    }

    /**
     * Reports an {@code annotation.on.supertype} error if {@code boundClause} carries a type
     * qualifier in this checker's hierarchy, or an alias for one, directly on the supertype. A
     * checker that allows annotations directly on supertypes (e.g., {@link
     * org.checkerframework.checker.tainting.TaintingVisitor}) should override this method to do
     * nothing.
     *
     * <p>This method is called from {@link #checkExtendsOrImplements(Tree, AnnotationMirrorSet,
     * TypeMirror, boolean)} for each extends and implements clause in a class declaration.
     *
     * @param boundClause an extends or implements clause
     * @see #checkExtendsOrImplements(Tree, AnnotationMirrorSet, TypeMirror, boolean)
     */
    protected void checkAnnotationOnSupertype(Tree boundClause) {
        AnnotatedTypeTree supertype = TreeUtils.getOutermostAnnotatedTypeTree(boundClause);
        if (supertype == null) {
            return;
        }
        List<? extends AnnotationTree> annoTrees = supertype.getAnnotations();
        for (AnnotationTree annoTree : annoTrees) {
            // The annotation is as written, so it may need alias resolution before this checker
            // recognizes it as supported.
            AnnotationMirror am = TreeUtils.annotationFromAnnotationTree(annoTree);
            if (atypeFactory.isSupportedQualifierOrAlias(am)) {
                checker.reportError(boundClause, "annotation.on.supertype");
                break;
            }
        }
    }

    /**
     * Check that the field invariant declaration annotations meet the following requirements:
     *
     * <ol>
     *   <!-- The item numbering is referred to in the body of the method.-->
     *   <li value="1">If the superclass of {@code classTree} has a field invariant, then the field
     *                 invariant for {@code classTree} must include all the fields in the superclass
     *                 invariant and those fields' annotations must be a subtype (or equal) to the
     *                 annotations for those fields in the superclass.
     *   <li value="2">The fields in the invariant must be a.) final and b.) declared in a
     *                 superclass of {@code classTree}.
     *   <li value="3">The qualifier for each field must be a subtype of the annotation on the
     *                 declaration of that field.
     *   <li value="4">The field invariant has an equal number of fields and qualifiers, or it has
     *                 one qualifier and at least one field.
     * </ol>
     *
     * @param classTree class that might have a field invariant
     * @checker_framework.manual #field-invariants Field invariants
     */
    protected void checkFieldInvariantDeclarations(ClassTree classTree) {
        TypeElement elt = TreeUtils.elementFromDeclaration(classTree);
        FieldInvariants invariants = atypeFactory.getFieldInvariants(elt);
        if (invariants == null) {
            // No invariants to check
            return;
        }

        // Where to issue an error, if any.
        Tree errorTree =
                atypeFactory.getFieldInvariantAnnotationTree(
                        classTree.getModifiers().getAnnotations());
        if (errorTree == null) {
            // If the annotation was inherited, then there is no annotation tree, so issue the
            // error on the class.
            errorTree = classTree;
        }

        // Checks #4 (see method Javadoc)
        if (!invariants.isWellFormed()) {
            checker.reportError(errorTree, "field.invariant.not.wellformed");
            return;
        }

        TypeMirror superClass = elt.getSuperclass();
        List<String> fieldsNotFound = new ArrayList<>(invariants.getFields());
        Set<VariableElement> fieldElts =
                ElementUtils.findFieldsInTypeOrSuperType(superClass, fieldsNotFound);

        // Checks that fields are declared in super class. (#2b)
        if (!fieldsNotFound.isEmpty()) {
            String notFoundString = String.join(", ", fieldsNotFound);
            checker.reportError(errorTree, "field.invariant.not.found", notFoundString);
        }

        FieldInvariants superInvar =
                atypeFactory.getFieldInvariants(TypesUtils.getTypeElement(superClass));
        if (superInvar != null) {
            // Checks #3 (see method Javadoc)
            DiagMessage superError = invariants.isStrongerThan(superInvar);
            if (superError != null) {
                checker.report(errorTree, superError);
            }
        }

        List<String> notFinal = new ArrayList<>(fieldElts.size());
        for (VariableElement field : fieldElts) {
            String fieldName = field.getSimpleName().toString();
            if (!ElementUtils.isFinal(field)) {
                notFinal.add(fieldName);
            }
            AnnotatedTypeMirror fieldType = atypeFactory.getAnnotatedType(field);

            List<AnnotationMirror> annos = invariants.getQualifiersFor(field.getSimpleName());
            for (AnnotationMirror invariantAnno : annos) {
                AnnotationMirror declaredAnno =
                        fieldType.getEffectiveAnnotationInHierarchy(invariantAnno);
                if (declaredAnno == null) {
                    // invariant anno isn't in this hierarchy
                    continue;
                }

                if (!typeHierarchy.isSubtypeShallowEffective(invariantAnno, fieldType)) {
                    // Checks #3
                    checker.reportError(
                            errorTree,
                            "field.invariant.not.subtype",
                            fieldName,
                            invariantAnno,
                            declaredAnno);
                }
            }
        }

        // Checks #2a
        if (!notFinal.isEmpty()) {
            String notFinalString = String.join(", ", notFinal);
            checker.reportError(errorTree, "field.invariant.not.final", notFinalString);
        }
    }

    /**
     * Check the default constructor.
     *
     * @param tree a class declaration
     */
    protected void checkDefaultConstructor(ClassTree tree) {}

    /**
     * Checks that the method obeys override and subtype rules to all overridden methods. (Uses the
     * pseudo-assignment logic to do so.)
     *
     * <p>The override rule specifies that a method, m1, may override a method m2 only if:
     *
     * <ul>
     *   <li>m1 return type is a subtype of m2
     *   <li>m1 receiver type is a supertype of m2
     *   <li>m1 parameters are supertypes of corresponding m2 parameters
     * </ul>
     *
     * Also, it issues a "missing.this" error for static method annotated receivers.
     */
    @Override
    public final Void visitMethod(MethodTree tree, Void p) {
        ClassTree enclosingClass = TreePathUtil.enclosingClass(getCurrentPath());
        if (checker.shouldSkipDefs(enclosingClass, tree)) {
            return null;
        }
        // TODO: should we pass along the `enclosingClass`, to avoid re-computation?
        processMethodTree(enclosingClass.getSimpleName().toString(), tree);
        return null;
    }

    /**
     * Type-check {@literal methodTree}. Subclasses should override this method instead of {@link
     * #visitMethod(MethodTree, Void)}.
     *
     * @param className the class that contains the method, for diagnostics only
     * @param tree the method to type-check
     */
    public void processMethodTree(String className, MethodTree tree) {
        ExecutableElement methodElt = TreeUtils.elementFromDeclaration(tree);
        checkConflictingAnnotatedFor(tree, methodElt);
        if (methodElt != null) {
            atypeFactory.getQualifierDefaults().checkDefaultQualifiers(methodElt, tree);
        }
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        // We copy the result from getAnnotatedType to ensure that circular types (e.g. K extends
        // Comparable<K>) are represented by circular AnnotatedTypeMirrors, which avoids problems
        // with later checks.
        // TODO: Find a cleaner way to ensure circular AnnotatedTypeMirrors.
        AnnotatedExecutableType methodType = atypeFactory.getAnnotatedType(tree).deepCopy();
        MethodTree preMT = methodTree;
        methodTree = tree;
        ExecutableElement methodElement = TreeUtils.elementFromDeclaration(tree);

        warnAboutTypeAnnotationsTooEarly(tree, tree.getModifiers());

        if (tree.getReturnType() != null) {
            visitAnnotatedType(tree.getModifiers().getAnnotations(), tree.getReturnType());
            warnRedundantAnnotations(tree.getReturnType(), methodType.getReturnType());
        } else if (TreeUtils.isConstructor(tree)) {
            maybeReportAnnoOnIrrelevant(
                    tree.getModifiers(),
                    methodType.getReturnType().getUnderlyingType(),
                    tree.getModifiers().getAnnotations());
        }

        try {
            if (TreeUtils.isAnonymousConstructor(tree)) {
                // We shouldn't dig deeper
                return;
            }

            if (TreeUtils.isConstructor(tree)) {
                checkConstructorResult(methodType, tree);
            }

            checkPurityAnnotations(tree);

            // Passing the whole method/constructor validates the return type
            validateTypeOf(tree);

            // Validate types in throws clauses
            for (ExpressionTree thr : tree.getThrows()) {
                validateTypeOf(thr);
            }

            atypeFactory.getDependentTypesHelper().checkMethodForErrorExpressions(tree, methodType);

            // Check method overrides
            AnnotatedDeclaredType enclosingType =
                    (AnnotatedDeclaredType)
                            atypeFactory.getAnnotatedType(methodElement.getEnclosingElement());

            // Find which methods this method overrides
            Map<AnnotatedDeclaredType, ExecutableElement> overriddenMethods =
                    AnnotatedTypes.overriddenMethods(elements, atypeFactory, methodElement);
            for (Map.Entry<AnnotatedDeclaredType, ExecutableElement> pair :
                    overriddenMethods.entrySet()) {
                AnnotatedDeclaredType overriddenType = pair.getKey();
                ExecutableElement overriddenMethodElt = pair.getValue();
                AnnotatedExecutableType overriddenMethodType =
                        atypeFactory.overriddenMethodType(
                                overriddenType, overriddenMethodElt, enclosingType);
                if (!checkOverride(tree, enclosingType, overriddenMethodType, overriddenType)) {
                    // Stop at the first mismatch; this makes a difference only if
                    // -Awarns is passed, in which case multiple warnings might be raised on
                    // the same method, not adding any value. See Issue 373.
                    break;
                }
            }

            // Check well-formedness of pre/postcondition
            boolean abstractMethod =
                    methodElement.getModifiers().contains(Modifier.ABSTRACT)
                            || methodElement.getModifiers().contains(Modifier.NATIVE);

            List<String> formalParamNames =
                    CollectionsPlume.mapList(
                            (VariableTree param) -> param.getName().toString(),
                            tree.getParameters());
            checkContractsAtMethodDeclaration(
                    tree, methodElement, formalParamNames, abstractMethod);
            /* NO-AFU
            // Infer postconditions
            if (shouldPerformContractInference()) {
              assert ElementUtils.isElementFromSourceCode(methodElement);

              // TODO: Infer conditional postconditions too.
              CFAbstractStore<?, ?> store = atypeFactory.getRegularExitStore(tree);
              // The store is null if the method has no normal exit, for example if its body is a
              // throw statement.
              if (store != null) {
                atypeFactory
                    .getWholeProgramInference()
                    .updateContracts(className, Analysis.BeforeOrAfter.AFTER, methodElement, store);
              }
            }
            */

            warnInvalidPolymorphicQualifier(tree.getTypeParameters());

            super.visitMethod(tree, null);
        } finally {
            methodTree = preMT;
        }

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);
    }

    /* NO-AFU
     * Should Whole Program Inference attempt to infer contract annotations? Typically, the answer is
     * "yes" whenever WPI is enabled, but this method exists to allow subclasses to customize that
     * behavior.
     *
     * @return true if contract inference should be performed, false if it should be disabled (even
     *     when WPI is enabled)
     */
    /* NO-AFU
    protected boolean shouldPerformContractInference() {
      return atypeFactory.getWholeProgramInference() != null;
    }
    */

    /**
     * Check method purity if needed. Note that overriding rules are checked as part of {@link
     * #checkOverride(MethodTree, AnnotatedTypeMirror.AnnotatedExecutableType,
     * AnnotatedTypeMirror.AnnotatedDeclaredType, AnnotatedTypeMirror.AnnotatedExecutableType,
     * AnnotatedTypeMirror.AnnotatedDeclaredType)}.
     *
     * @param tree the method tree to check
     */
    protected void checkPurityAnnotations(MethodTree tree) {
        if (!checkPurityAnnotations) {
            return;
        }

        boolean hasPurityAnno = PurityUtils.hasPurityAnnotation(atypeFactory, tree);
        if (!suggestPureMethods && !hasPurityAnno) {
            // There is nothing to check.
            return;
        }

        if (isExplicitlySideEffectFreeAndDeterministic(tree)) {
            checker.report(
                    tree,
                    DiagMessage.warning("purity.effectively.pure", tree.getName())
                            .withFix(replaceWithPureFix(tree)));
        }

        if (suggestPureMethods || hasPurityAnno) {
            // check "no" purity
            EnumSet<Pure.Kind> kinds = PurityUtils.getPurityKinds(atypeFactory, tree);
            // @Deterministic makes no sense for a void method or constructor
            boolean isDeterministic = kinds.contains(Pure.Kind.DETERMINISTIC);
            if (isDeterministic) {
                if (TreeUtils.isConstructor(tree)) {
                    checker.reportWarning(tree, "purity.deterministic.constructor");
                } else if (TreeUtils.isVoidReturn(tree)) {
                    checker.reportWarning(tree, "purity.deterministic.void.method");
                }
            }

            TreePath body = atypeFactory.getPath(tree.getBody());
            PurityResult r;
            if (body == null) {
                r = new PurityResult();
            } else {
                r =
                        PurityChecker.checkPurity(
                                body,
                                atypeFactory,
                                assumeSideEffectFree,
                                assumeDeterministic,
                                assumePureGetters);
            }
            if (!r.isPure(kinds)) {
                reportPurityErrors(r, tree, kinds);
            }

            if (suggestPureMethods && !TreeUtils.isSynthetic(tree)) {
                // Issue a warning if the method is pure, but not annotated as such.
                EnumSet<Pure.Kind> additionalKinds = r.getKinds().clone();
                /* NO-AFU
                if (!infer) {*/
                // During WPI, propagate all purity kinds, even those that are already
                // present (because they were inferred in a previous WPI round).
                additionalKinds.removeAll(kinds);
                // NO-AFU }
                if (TreeUtils.isConstructor(tree) || TreeUtils.isVoidReturn(tree)) {
                    additionalKinds.remove(Pure.Kind.DETERMINISTIC);
                }
                /* NO-AFU
                if (infer) {
                  WholeProgramInference wpi = atypeFactory.getWholeProgramInference();
                  ExecutableElement methodElt = TreeUtils.elementFromDeclaration(tree);
                  inferPurityAnno(additionalKinds, wpi, methodElt);
                  // The purity of overridden methods is impacted by the purity of this method. If
                  // a superclass method is pure, but an implementation in a subclass is not, WPI
                  // ought to treat **neither** as pure. The purity kind of the superclass method
                  // is the LUB of its own purity and the purity of all the methods that override
                  // it. Logically, this rule is the same as the WPI rule for overrides, but
                  // purity isn't a type system and therefore must be special-cased.
                  Set<? extends ExecutableElement> overriddenMethods =
                      ElementUtils.getOverriddenMethods(methodElt, types);
                  for (ExecutableElement overriddenElt : overriddenMethods) {
                    inferPurityAnno(additionalKinds, wpi, overriddenElt);
                  }
                } else */
                if (additionalKinds.isEmpty()) {
                    // No need to suggest @Impure, since it is equivalent to no annotation.
                } else if (additionalKinds.size() == 2) {
                    checker.reportWarning(tree, "purity.more.pure", tree.getName());
                } else if (additionalKinds.contains(Pure.Kind.SIDE_EFFECT_FREE)) {
                    checker.reportWarning(tree, "purity.more.sideeffectfree", tree.getName());
                } else if (additionalKinds.contains(Pure.Kind.DETERMINISTIC)) {
                    checker.reportWarning(tree, "purity.more.deterministic", tree.getName());
                } else {
                    throw new BugInCF("Unexpected purity kind in " + additionalKinds);
                }
            }
        }
    }

    /**
     * Returns true if the given method is explicitly annotated with both @{@link SideEffectFree}
     * and @{@link Deterministic}. Those annotations can be replaced by @{@link Pure}.
     *
     * @param tree a method
     * @return true if a method is explicitly annotated with both @{@link SideEffectFree}
     *     and @{@link Deterministic}
     */
    private boolean isExplicitlySideEffectFreeAndDeterministic(MethodTree tree) {
        List<AnnotationMirror> annotationMirrors =
                TreeUtils.annotationsFromTypeAnnotationTrees(tree.getModifiers().getAnnotations());
        return AnnotationUtils.containsSame(annotationMirrors, SIDE_EFFECT_FREE)
                && AnnotationUtils.containsSame(annotationMirrors, DETERMINISTIC);
    }

    /**
     * Builds the suggested fix for a {@code purity.effectively.pure} finding on {@code tree}, a
     * method explicitly annotated with both @{@link SideEffectFree} and @{@link Deterministic}:
     * replace whichever of the two annotations comes first in the source with @{@link Pure} and
     * delete the other. The two annotations together mean exactly @{@link Pure}, so the fix
     * preserves the method's declared contract. The fix is expressed in the framework-agnostic
     * {@link SuggestedFixData} representation, so a host such as the Error Prone plugin can offer
     * it; standalone javac ignores it.
     *
     * <p>{@code Pure} is written by its simple name if the compilation unit imports {@code
     * org.checkerframework.dataflow.qual.Pure} by a single-type import, and by its fully-qualified
     * name otherwise, so the result compiles either way.
     *
     * @param tree a method explicitly annotated with both @{@link SideEffectFree} and @{@link
     *     Deterministic}
     * @return the fix, or null if a needed source position is unavailable
     */
    private @Nullable SuggestedFixData replaceWithPureFix(MethodTree tree) {
        AnnotationTree sideEffectFreeTree = null;
        AnnotationTree deterministicTree = null;
        for (AnnotationTree annoTree : tree.getModifiers().getAnnotations()) {
            AnnotationMirror am = TreeUtils.annotationFromAnnotationTree(annoTree);
            if (AnnotationUtils.areSame(am, SIDE_EFFECT_FREE)) {
                sideEffectFreeTree = annoTree;
            } else if (AnnotationUtils.areSame(am, DETERMINISTIC)) {
                deterministicTree = annoTree;
            }
        }
        if (sideEffectFreeTree == null || deterministicTree == null) {
            return null;
        }
        AnnotationTree first = sideEffectFreeTree;
        AnnotationTree second = deterministicTree;
        if (TreeUtils.getStartPosition(second) < TreeUtils.getStartPosition(first)) {
            first = deterministicTree;
            second = sideEffectFreeTree;
        }
        String pureName = Pure.class.getCanonicalName();
        for (ImportTree imp : root.getImports()) {
            if (!imp.isStatic() && imp.getQualifiedIdentifier().toString().equals(pureName)) {
                pureName = Pure.class.getSimpleName();
                break;
            }
        }
        return SuggestedFixData.merge(
                Arrays.asList(
                        SuggestedFixData.replaceTree(root, first, "@" + pureName),
                        SuggestedFixData.deleteTree(root, second)));
    }

    /* NO-AFU
     * Infer a purity annotation for {@code elt} by converting {@code kinds} into a method annotation.
     *
     * <p>This method delegates to {@code WholeProgramInference.addMethodDeclarationAnnotation}, which
     * special-cases purity annotations: that method lubs a purity argument with whatever purity
     * annotation is already present on {@code elt}.
     *
     * @param kinds the set of purity kinds to use to infer the annotation
     * @param wpi the whole program inference instance to use to do the inferring
     * @param elt the element whose purity is being inferred
     *
    private void inferPurityAnno(
        EnumSet<Pure.Kind> kinds, WholeProgramInference wpi, ExecutableElement elt) {
      if (kinds.size() == 2) {
        wpi.addMethodDeclarationAnnotation(elt, PURE, true);
      } else if (kinds.contains(Pure.Kind.SIDE_EFFECT_FREE)) {
        wpi.addMethodDeclarationAnnotation(elt, SIDE_EFFECT_FREE, true);
      } else if (kinds.contains(Pure.Kind.DETERMINISTIC)) {
        wpi.addMethodDeclarationAnnotation(elt, DETERMINISTIC, true);
      } else {
        assert kinds.isEmpty();
        wpi.addMethodDeclarationAnnotation(elt, IMPURE, true);
      }
    }
    */

    /**
     * Issue a warning if the result type of the constructor declaration is not top. If it is a
     * supertype of the class, then a type.invalid.conflicting.annos error will also be issued by
     * {@link
     * #isValidUse(AnnotatedTypeMirror.AnnotatedDeclaredType,AnnotatedTypeMirror.AnnotatedDeclaredType,Tree)}.
     *
     * @param constructorType the AnnotatedExecutableType for the constructor
     * @param constructorTree the declaration of the constructor
     */
    protected void checkConstructorResult(
            AnnotatedExecutableType constructorType, MethodTree constructorTree) {
        AnnotatedTypeMirror returnType = constructorType.getReturnType();
        AnnotationMirrorSet constructorAnnotations = returnType.getAnnotations();
        AnnotationMirrorSet tops = qualHierarchy.getTopAnnotations();

        for (AnnotationMirror top : tops) {
            AnnotationMirror constructorAnno =
                    qualHierarchy.findAnnotationInHierarchy(constructorAnnotations, top);
            if (!AnnotationUtils.areSame(top, constructorAnno)) {
                checker.reportWarning(
                        constructorTree, "inconsistent.constructor.type", constructorAnno, top);
            }
        }
    }

    /**
     * Reports errors found during purity checking.
     *
     * @param result true if the method is deterministic and/or side-effect-free
     * @param tree the method
     * @param expectedKinds the expected purity for the method
     */
    protected void reportPurityErrors(
            PurityResult result, MethodTree tree, EnumSet<Pure.Kind> expectedKinds) {
        assert !result.isPure(expectedKinds);
        EnumSet<Pure.Kind> violations = EnumSet.copyOf(expectedKinds);
        violations.removeAll(result.getKinds());
        if (violations.contains(Pure.Kind.DETERMINISTIC)
                || violations.contains(Pure.Kind.SIDE_EFFECT_FREE)) {
            String msgKeyPrefix;
            if (!violations.contains(Pure.Kind.SIDE_EFFECT_FREE)) {
                msgKeyPrefix = "purity.not.deterministic.";
            } else if (!violations.contains(Pure.Kind.DETERMINISTIC)) {
                msgKeyPrefix = "purity.not.sideeffectfree.";
            } else {
                msgKeyPrefix = "purity.not.deterministic.not.sideeffectfree.";
            }
            for (Pair<Tree, String> r : result.getNotBothReasons()) {
                reportPurityError(msgKeyPrefix, r);
            }
            if (violations.contains(Pure.Kind.SIDE_EFFECT_FREE)) {
                for (Pair<Tree, String> r : result.getNotSEFreeReasons()) {
                    reportPurityError("purity.not.sideeffectfree.", r);
                }
            }
            if (violations.contains(Pure.Kind.DETERMINISTIC)) {
                for (Pair<Tree, String> r : result.getNotDetReasons()) {
                    reportPurityError("purity.not.deterministic.", r);
                }
            }
        }
    }

    /**
     * Reports a single purity error.
     *
     * @param msgKeyPrefix the prefix of the message key to use when reporting
     * @param r the result to report
     */
    private void reportPurityError(String msgKeyPrefix, Pair<Tree, String> r) {
        String reason = r.second;
        @SuppressWarnings("compilermessages")
        @CompilerMessageKey String msgKey = msgKeyPrefix + reason;
        if (reason.equals("call")) {
            if (r.first instanceof MethodInvocationTree) {
                MethodInvocationTree mitree = (MethodInvocationTree) r.first;
                checker.reportError(r.first, msgKey, mitree.getMethodSelect());
            } else {
                NewClassTree nctree = (NewClassTree) r.first;
                checker.reportError(r.first, msgKey, nctree.getIdentifier());
            }
        } else {
            checker.reportError(r.first, msgKey);
        }
    }

    /**
     * Check the contracts written on a method declaration. Ensures that the postconditions hold on
     * exit, and that the contracts are well-formed.
     *
     * @param methodTree the method declaration
     * @param methodElement the method element
     * @param formalParamNames the formal parameter names
     * @param abstractMethod true if the method is abstract
     */
    private void checkContractsAtMethodDeclaration(
            MethodTree methodTree,
            ExecutableElement methodElement,
            List<String> formalParamNames,
            boolean abstractMethod) {
        Set<Contract> contracts = atypeFactory.getContractsFromMethod().getContracts(methodElement);

        if (contracts.isEmpty()) {
            return;
        }
        StringToJavaExpression stringToJavaExpr =
                stringExpr -> StringToJavaExpression.atMethodBody(stringExpr, methodTree, checker);
        for (Contract contract : contracts) {
            String expressionString = contract.expressionString;
            AnnotationMirror annotation =
                    contract.viewpointAdaptDependentTypeAnnotation(
                            atypeFactory, stringToJavaExpr, methodTree);

            JavaExpression exprJe;
            try {
                exprJe = StringToJavaExpression.atMethodBody(expressionString, methodTree, checker);
            } catch (JavaExpressionParseException e) {
                DiagMessage diagMessage = new DiagMessage(e);
                if (diagMessage.getMessageKey().equals("flowexpr.parse.error")) {
                    String s =
                            String.format(
                                    "'%s' in the %s %s on the declaration of method '%s': ",
                                    expressionString,
                                    contract.kind.errorKey,
                                    contract.contractAnnotation
                                            .getAnnotationType()
                                            .asElement()
                                            .getSimpleName(),
                                    methodTree.getName().toString());
                    checker.reportError(
                            methodTree, "flowexpr.parse.error", s + diagMessage.getArgs()[0]);
                } else {
                    checker.report(methodTree, new DiagMessage(e));
                }
                continue;
            }
            if (!CFAbstractStore.canInsertJavaExpression(exprJe)) {
                checker.reportError(methodTree, "flowexpr.parse.error", expressionString);
                continue;
            }
            if (!abstractMethod && contract.kind != Contract.Kind.PRECONDITION) {
                // Check the contract, which is a postcondition.
                // Preconditions are checked at method invocations, not declarations.

                switch (contract.kind) {
                    case POSTCONDITION:
                        checkPostcondition(methodTree, annotation, exprJe);
                        break;
                    case CONDITIONALPOSTCONDITION:
                        checkConditionalPostcondition(
                                methodTree,
                                annotation,
                                exprJe,
                                ((ConditionalPostcondition) contract).resultValue);
                        break;
                    default:
                        throw new BugInCF("Impossible: " + contract.kind);
                }
            }

            if (formalParamNames != null) {
                int paramIdx = formalParamNames.indexOf(expressionString);
                if (paramIdx >= 0) {
                    String locationOfExpression =
                            contract.kind.errorKey
                                    + " "
                                    + contract.contractAnnotation
                                            .getAnnotationType()
                                            .asElement()
                                            .getSimpleName()
                                    + " on the declaration";
                    checker.reportWarning(
                            methodTree,
                            "expression.parameter.name.shadows.field",
                            locationOfExpression,
                            methodTree.getName().toString(),
                            expressionString,
                            expressionString,
                            paramIdx + 1);
                }
            }

            checkParametersAreEffectivelyFinal(methodTree, exprJe);
        }
    }

    /**
     * Scans a {@link JavaExpression} and adds all the parameters in the {@code JavaExpression} to
     * the passed set.
     */
    private final JavaExpressionScanner<Set<Element>> findParameters =
            new JavaExpressionScanner<Set<Element>>() {
                @Override
                protected Void visitLocalVariable(
                        LocalVariable localVarExpr, Set<Element> parameters) {
                    if (localVarExpr.getElement().getKind() == ElementKind.PARAMETER) {
                        parameters.add(localVarExpr.getElement());
                    }
                    return super.visitLocalVariable(localVarExpr, parameters);
                }
            };

    /**
     * Check that the parameters used in {@code javaExpression} are effectively final for method
     * {@code method}.
     *
     * @param methodDeclTree a method declaration
     * @param javaExpression a Java expression
     */
    private void checkParametersAreEffectivelyFinal(
            MethodTree methodDeclTree, JavaExpression javaExpression) {
        // check that all parameters used in the expression are
        // effectively final, so that they cannot be modified
        Set<Element> parameters = new ArraySet<>(2);
        findParameters.scan(javaExpression, parameters);
        for (Element parameter : parameters) {
            if (!ElementUtils.isEffectivelyFinal(parameter)) {
                checker.reportError(
                        methodDeclTree,
                        "flowexpr.parameter.not.final",
                        parameter.getSimpleName(),
                        javaExpression);
            }
        }
    }

    /**
     * Check that the expression's type is annotated with {@code annotation} at the regular exit
     * store.
     *
     * @param methodTree declaration of the method
     * @param annotation expression's type must have this annotation
     * @param expression the expression that must have an annotation
     */
    protected void checkPostcondition(
            MethodTree methodTree, AnnotationMirror annotation, JavaExpression expression) {
        CFAbstractStore<?, ?> exitStore = atypeFactory.getRegularExitStore(methodTree);
        if (exitStore == null) {
            // If there is no regular exitStore, then the method cannot reach the regular exit and
            // there is no need to check anything.
            return;
        }

        CFAbstractValue<?> value = exitStore.getValue(expression);
        AnnotationMirror inferredAnno = null;
        if (value != null) {
            AnnotationMirrorSet annos = value.getAnnotations();
            inferredAnno = qualHierarchy.findAnnotationInSameHierarchy(annos, annotation);
        }
        if (!checkContract(expression, annotation, inferredAnno, exitStore)) {
            checker.reportError(
                    methodTree,
                    "contracts.postcondition.not.satisfied",
                    methodTree.getName(),
                    contractExpressionAndType(expression.toString(), inferredAnno),
                    contractExpressionAndType(expression.toString(), annotation));
        }
    }

    /**
     * Returns a string representation of an expression and type qualifier.
     *
     * @param expression a Java expression
     * @param qualifier the expression's type, or null if no information is available
     * @return a string representation of the expression and type qualifier
     */
    protected String contractExpressionAndType(
            String expression, @Nullable AnnotationMirror qualifier) {
        if (qualifier == null) {
            return "no information about " + expression;
        } else {
            return expression
                    + " is "
                    + atypeFactory.getAnnotationFormatter().formatAnnotationMirror(qualifier);
        }
    }

    /**
     * Check that the expression's type is annotated with {@code annotation} at every regular exit
     * that returns {@code result}.
     *
     * @param methodTree tree of method with the postcondition
     * @param annotation expression's type must have this annotation
     * @param expression the expression that the postcondition concerns
     * @param result result for which the postcondition is valid
     */
    protected void checkConditionalPostcondition(
            MethodTree methodTree,
            AnnotationMirror annotation,
            JavaExpression expression,
            boolean result) {
        boolean booleanReturnType =
                TypesUtils.isBooleanType(TreeUtils.typeOf(methodTree.getReturnType()));
        if (!booleanReturnType) {
            checker.reportError(
                    methodTree, "contracts.conditional.postcondition.invalid.returntype");
            // No reason to go ahead with further checking. The
            // annotation is invalid.
            return;
        }

        for (Pair<ReturnNode, ?> pair : atypeFactory.getReturnStatementStores(methodTree)) {
            ReturnNode returnStmt = pair.first;

            Node retValNode = returnStmt.getResult();
            if (retValNode instanceof MethodInvocationNode && !retValNode.getInSource()) {
                // A method that returns Boolean boxes the returned value with a synthetic
                // Boolean.valueOf call; look through it to a literal `true` or `false`.
                List<Node> arguments = ((MethodInvocationNode) retValNode).getArguments();
                if (arguments.size() == 1) {
                    retValNode = arguments.get(0);
                }
            }
            Boolean retVal =
                    retValNode instanceof BooleanLiteralNode
                            ? ((BooleanLiteralNode) retValNode).getValue()
                            : null;

            TransferResult<?, ?> transferResult = (TransferResult<?, ?>) pair.second;
            if (transferResult == null) {
                // Unreachable return statements have no stores, but there is no need to check them.
                continue;
            }
            CFAbstractStore<?, ?> exitStore =
                    (CFAbstractStore<?, ?>)
                            (result
                                    ? transferResult.getThenStore()
                                    : transferResult.getElseStore());
            CFAbstractValue<?> value = exitStore.getValue(expression);

            // don't check if return statement certainly does not match 'result'. at the moment,
            // this means the result is a boolean literal
            if (!(retVal == null || retVal == result)) {
                continue;
            }
            AnnotationMirror inferredAnno = null;
            if (value != null) {
                AnnotationMirrorSet annos = value.getAnnotations();
                inferredAnno = qualHierarchy.findAnnotationInSameHierarchy(annos, annotation);
            }

            if (!checkContract(expression, annotation, inferredAnno, exitStore)) {
                checker.reportError(
                        returnStmt.getTree(),
                        "contracts.conditional.postcondition.not.satisfied",
                        methodTree.getName(),
                        result,
                        contractExpressionAndType(expression.toString(), inferredAnno),
                        contractExpressionAndType(expression.toString(), annotation));
            }
        }
    }

    @Override
    public Void visitTypeParameter(TypeParameterTree tree, Void p) {
        if (tree.getBounds().size() > 1) {
            // The upper bound of the type parameter is an intersection
            AnnotatedTypeVariable type =
                    (AnnotatedTypeVariable) atypeFactory.getAnnotatedTypeFromTypeTree(tree);
            AnnotatedIntersectionType intersection =
                    (AnnotatedIntersectionType) type.getUpperBound();
            checkExplicitAnnotationsOnIntersectionBounds(intersection, tree.getBounds());
        }
        validateTypeOf(tree);

        return super.visitTypeParameter(tree, p);
    }

    /**
     * Issues "explicit.annotation.ignored" warning if any explicit annotation on an intersection
     * bound -- or, if written as an alias, its canonical form -- is not the same as the primary
     * annotation of the given intersection type. A checker that overrides {@link
     * AnnotatedTypeFactory#combineIntersectionBoundAnnotationsInHierarchy} so that every bound
     * counts can override this method to issue no warning.
     *
     * @param intersection type to use
     * @param boundTrees trees of {@code intersection} bounds
     */
    protected void checkExplicitAnnotationsOnIntersectionBounds(
            AnnotatedIntersectionType intersection, List<? extends Tree> boundTrees) {
        for (Tree boundTree : boundTrees) {
            AnnotatedTypeTree annotatedBound = TreeUtils.getOutermostAnnotatedTypeTree(boundTree);
            if (annotatedBound == null) {
                continue;
            }
            List<? extends AnnotationMirror> explicitAnnos =
                    TreeUtils.annotationsFromTree(annotatedBound);
            for (AnnotationMirror writtenAnno : explicitAnnos) {
                AnnotationMirror explicitAnno = atypeFactory.asSupportedQualifier(writtenAnno);
                if (explicitAnno != null) {
                    AnnotationMirror anno = intersection.getAnnotationInHierarchy(explicitAnno);
                    if (!AnnotationUtils.areSame(anno, explicitAnno)) {
                        checker.reportWarning(
                                boundTree,
                                "explicit.annotation.ignored",
                                explicitAnno,
                                anno,
                                explicitAnno,
                                anno);
                    }
                }
            }
        }
    }

    // **********************************************************************
    // Assignment checkers and pseudo-assignments
    // **********************************************************************

    /**
     * The value, if any, whose type has the annotations of the type recorded for the variable
     * declared using {@code var} that it is assigned to; see {@link
     * GenericAnnotatedTypeFactory#isVarTypeOf}. For it, {@link #commonAssignmentCheck(
     * AnnotatedTypeMirror, AnnotatedTypeMirror, Tree, String, Object...)} compares only the primary
     * annotations of the two types: the comparison of the other annotations is redundant, and it
     * could fail for a qualifier that is not a subtype of itself. The checks other than subtyping,
     * including those of subclasses, are performed as for any assignment.
     */
    private @Nullable Tree valueOfVarType = null;

    @Override
    public Void visitVariable(VariableTree tree, Void p) {
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        warnAboutTypeAnnotationsTooEarly(tree, tree.getModifiers());

        // VariableTree#getType returns null for binding variables from a DeconstructionPatternTree.
        if (tree.getType() != null) {
            visitAnnotatedType(tree.getModifiers().getAnnotations(), tree.getType());
        }

        AnnotatedTypeMirror variableType = atypeFactory.getAnnotatedTypeLhs(tree);

        Element varElt = TreeUtils.elementFromDeclaration(tree);
        if (varElt.getSimpleName().length() != 0
                || !TreeUtils.isVariableTreeDeclaredUsingVar(tree)) {
            // An unnamed variable `var _` cannot be used, and the programmer did not write its
            // type.
            atypeFactory.getDependentTypesHelper().checkTypeForErrorExpressions(variableType, tree);
        }
        atypeFactory.getQualifierDefaults().checkDefaultQualifiers(varElt, tree);
        if (varElt.getKind() == ElementKind.ENUM_CONSTANT) {
            commonAssignmentCheck(
                    tree, tree.getInitializer(), "enum.declaration.type.incompatible");
        } else if (tree.getInitializer() != null) {
            if (TreeUtils.isVariableTreeDeclaredUsingVar(tree)) {
                // The type of a variable declared using `var` is computed from the type of the
                // initializer as first computed (see GenericAnnotatedTypeFactory#getVarType), which
                // can differ from the type of the initializer when the analysis has finished. The
                // programmer did not write that type, so it is not validated.
                ExpressionTree initializer = tree.getInitializer();
                Tree oldValueOfVarType = valueOfVarType;
                if (atypeFactory.isVarTypeOf(tree, atypeFactory.getAnnotatedType(initializer))) {
                    valueOfVarType = initializer;
                }
                try {
                    commonAssignmentCheck(
                            variableType, initializer, "assignment.type.incompatible");
                } finally {
                    valueOfVarType = oldValueOfVarType;
                }
            } else {
                commonAssignmentCheck(tree, tree.getInitializer(), "assignment.type.incompatible");
            }
        } else if (ElementUtils.isBindingVariable(varElt)) {
            checkBindingVariable(tree, variableType);
        } else if (varElt.getKind() != ElementKind.LOCAL_VARIABLE
                || !TreeUtils.isVariableTreeDeclaredUsingVar(tree)) {
            // commonAssignmentCheck validates the type of `tree`,
            // so only validate if commonAssignmentCheck wasn't called.
            // The variable of an enhanced for loop declared using `var` is not validated, as the
            // programmer did not write its type; see visitEnhancedForLoop.
            validateTypeOf(tree);
        }
        // The type of a parameter of an implicitly typed lambda is the parameter type of the
        // function type, which the programmer did not write at this location. Its qualifiers come
        // from the target type or from type argument inference, so the location restrictions for
        // a parameter do not apply to it.
        if (!TreeUtils.isImplicitlyTypedLambda(getCurrentPath().getParentPath().getLeaf())) {
            typeValidator.validateVariableTargetLocation(variableType, tree);
        }
        warnRedundantAnnotations(tree, variableType);
        Void result = super.visitVariable(tree, p);

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return result;
    }

    /**
     * Checks the declaration of a pattern variable. If its pattern is nested in a record pattern
     * and matches every value of the record component, such as {@code List<String> l} or {@code var
     * l} for a component of type {@code List<@Nullable String>}, the variable is bound without a
     * test, as by an assignment, so the type of the component must be compatible with the type of
     * the variable. Any other pattern is a run-time test, for which only the written type is
     * validated.
     *
     * @param tree the declaration of a pattern variable
     * @param variableType the type of the variable
     */
    private void checkBindingVariable(VariableTree tree, AnnotatedTypeMirror variableType) {
        AnnotatedTypeMirror componentType =
                AnnotatedTypes.getNullMatchingComponentType(atypeFactory, tree);
        if (componentType == null) {
            validateTypeOf(tree);
            return;
        }
        // The type of a pattern variable declared using `var` is the type of the record component
        // that it is bound to as first computed (see GenericAnnotatedTypeFactory#getVarType), which
        // can differ from that type when the analysis has finished, for example after a later pass
        // over a loop. The programmer did not write the type, so it is not validated.
        boolean valid =
                tree.getType() == null
                        || TreeUtils.isVariableTreeDeclaredUsingVar(tree)
                        || validateTypeOf(tree);
        if (!valid) {
            return;
        }
        Tree oldValueOfVarType = valueOfVarType;
        if (atypeFactory.isVarTypeOf(tree, componentType)) {
            valueOfVarType = tree;
        }
        try {
            commonAssignmentCheck(
                    variableType, componentType, tree, "assignment.type.incompatible");
        } finally {
            valueOfVarType = oldValueOfVarType;
        }
    }

    /**
     * Issues a "redundant.anno" warning if the annotation written on the type is the same as the
     * default annotation for this type and location.
     *
     * @param tree an AST node
     * @param type get the explicit annotation on this type and compare it with the default one for
     *     this type and location
     */
    protected void warnRedundantAnnotations(Tree tree, AnnotatedTypeMirror type) {
        // Type variable uses don't have default annotations. So, any explicit annotation is not
        // redundant.
        if (!warnRedundantAnnotations || (type.getKind() == TypeKind.TYPEVAR)) {
            return;
        }
        AnnotationMirrorSet explicitAnnos = type.getExplicitAnnotations();
        if (explicitAnnos.isEmpty()) {
            return;
        }
        if (tree == null) {
            throw new BugInCF("unexpected null tree argument!");
        }

        AnnotatedTypeMirror defaultType = atypeFactory.getDefaultAnnotations(tree, type);
        for (AnnotationMirror explicitAnno : explicitAnnos) {
            AnnotationMirror defaultAM = defaultType.getAnnotationInHierarchy(explicitAnno);
            if (AnnotationUtils.areSame(defaultAM, explicitAnno)) {
                checker.reportWarning(tree, "redundant.anno", defaultAM);
            }
        }
    }

    /**
     * Warn if a type annotation is written before a modifier such as "public" or before a
     * declaration annotation.
     *
     * @param tree a VariableTree or a MethodTree
     * @param modifiersTree the modifiers sub-tree of tree
     */
    private void warnAboutTypeAnnotationsTooEarly(Tree tree, ModifiersTree modifiersTree) {

        // Don't issue warnings about compiler-inserted modifiers.
        // This simple code completely igonores enum constants and try-with-resources declarations.
        // It could be made to catch some user errors in those locations, but it doesn't seem worth
        // the effort to do so.
        if (tree instanceof VariableTree) {
            ElementKind varKind = TreeUtils.elementFromDeclaration((VariableTree) tree).getKind();
            switch (varKind) {
                case ENUM_CONSTANT:
                    // Enum constants are "public static final" by default, so the annotation always
                    // appears to be before "public".
                    return;
                case RESOURCE_VARIABLE:
                    // Try-with-resources variables are "final" by default, so the annotation always
                    // appears to be before "final".
                    return;
                default:
                    if (TreeUtils.isAutoGeneratedRecordMember(tree)) {
                        // Annotations can appear on record fields before the class body, so don't
                        // issue a warning about those.
                        return;
                    }
                    // Nothing to do
            }
        }

        Set<Modifier> modifierSet = modifiersTree.getFlags();
        List<? extends AnnotationTree> annotations = modifiersTree.getAnnotations();

        if (annotations.isEmpty()) {
            return;
        }

        // Warn about type annotations written before modifiers such as "public".  javac retains no
        // information about modifier locations.  So, this is a very partial check:  Issue a warning
        // if a type annotation is at the very beginning of the VariableTree, and a modifier follows
        // it.

        // Check if a type annotation precedes a declaration annotation.
        int lastDeclAnnoIndex = -1;
        for (int i = annotations.size() - 1; i > 0; i--) { // no need to check index 0
            if (!isTypeAnnotation(annotations.get(i))) {
                lastDeclAnnoIndex = i;
                break;
            }
        }
        if (lastDeclAnnoIndex != -1) {
            // Usually, there are few bad invariant annotations.
            List<AnnotationTree> badTypeAnnos = new ArrayList<>(2);
            for (int i = 0; i < lastDeclAnnoIndex; i++) {
                AnnotationTree anno = annotations.get(i);
                if (isTypeAnnotation(anno)) {
                    badTypeAnnos.add(anno);
                }
            }
            if (!badTypeAnnos.isEmpty()) {
                checker.reportWarning(
                        tree,
                        "type.anno.before.decl.anno",
                        badTypeAnnos,
                        annotations.get(lastDeclAnnoIndex));
            }
        }

        // Determine the length of the text that ought to precede the first type annotation.
        // If the type annotation appears before that text could appear, then warn that a
        // modifier appears after the type annotation.
        // TODO: in the future, account for the lengths of declaration annotations.  Length of
        // toString of the annotation isn't useful, as it might be different length than original
        // input.  Can use JCTree.getEndPosition(EndPosTable) and
        // com.sun.tools.javac.tree.EndPosTable, but it requires -Xjcov.
        AnnotationTree firstAnno = annotations.get(0);
        if (!modifierSet.isEmpty() && isTypeAnnotation(firstAnno)) {
            int precedingTextLength = 0;
            for (Modifier m : modifierSet) {
                precedingTextLength += m.toString().length() + 1; // +1 for the space
            }
            int annoStartPos = ((JCTree) firstAnno).getStartPosition();
            int varStartPos = ((JCTree) tree).getStartPosition();
            if (annoStartPos < varStartPos + precedingTextLength) {
                checker.reportWarning(tree, "type.anno.before.modifier", firstAnno, modifierSet);
            }
        }
    }

    /**
     * Returns true if the given annotation is a type annotation: that is, its definition is
     * meta-annotated with {@code @Target({TYPE_USE,....})}.
     */
    private boolean isTypeAnnotation(AnnotationTree anno) {
        Tree annoType = anno.getAnnotationType();
        ClassSymbol annoSymbol;
        switch (annoType.getKind()) {
            case IDENTIFIER:
                annoSymbol = (ClassSymbol) ((JCIdent) annoType).sym;
                break;
            case MEMBER_SELECT:
                annoSymbol = (ClassSymbol) ((JCFieldAccess) annoType).sym;
                break;
            default:
                throw new BugInCF("Unhandled kind: " + annoType.getKind() + " for " + anno);
        }
        for (AnnotationMirror metaAnno : annoSymbol.getAnnotationMirrors()) {
            if (AnnotationUtils.areSameByName(metaAnno, TARGET)) {
                AnnotationValue av = metaAnno.getElementValues().get(targetValueElement);
                return AnnotationUtils.annotationValueContainsToString(av, "TYPE_USE");
            }
        }

        return false;
    }

    /**
     * Performs two checks: subtyping and assignability checks, using {@link
     * #commonAssignmentCheck(Tree, ExpressionTree, String, Object[])}.
     *
     * <p>If the subtype check fails, it issues an "assignment.type.incompatible" error.
     */
    @Override
    public Void visitAssignment(AssignmentTree tree, Void p) {
        commonAssignmentCheck(
                tree.getVariable(), tree.getExpression(), "assignment.type.incompatible");
        return super.visitAssignment(tree, p);
    }

    /**
     * Performs a subtype check, to test whether the tree expression iterable type is a subtype of
     * the variable type in the enhanced for loop.
     *
     * <p>If the subtype check fails, it issues a "enhancedfor.type.incompatible" error.
     *
     * <p>An enhanced for loop also calls {@code iterator()} on an {@code Iterable} or reads the
     * length and the elements of an array, which no tree represents. A type system with a rule for
     * method calls or array accesses, such as a dereference rule, must override this method to
     * apply it to {@code tree.getExpression()}, as {@code NullnessNoInitVisitor} and {@code
     * LockVisitor} do.
     */
    @Override
    public Void visitEnhancedForLoop(EnhancedForLoopTree tree, Void p) {
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        AnnotatedTypeMirror var = atypeFactory.getAnnotatedTypeLhs(tree.getVariable());
        AnnotatedTypeMirror iteratedType =
                atypeFactory.getIterableElementType(tree.getExpression());
        // The type of a variable declared using `var` is computed from the element type as first
        // computed (see GenericAnnotatedTypeFactory#getVarType). The programmer did not write that
        // type, so it is not validated.
        boolean valid =
                TreeUtils.isVariableTreeDeclaredUsingVar(tree.getVariable())
                        || validateTypeOf(tree.getVariable());
        if (valid) {
            Tree oldValueOfVarType = valueOfVarType;
            if (atypeFactory.isVarTypeOf(tree.getVariable(), iteratedType)) {
                valueOfVarType = tree.getExpression();
            }
            try {
                commonAssignmentCheck(
                        var, iteratedType, tree.getExpression(), "enhancedfor.type.incompatible");
            } finally {
                valueOfVarType = oldValueOfVarType;
            }
        }
        Void result = super.visitEnhancedForLoop(tree, p);

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return result;
    }

    /**
     * Checks the method invocations that the CFG synthesized for conversions written in the source,
     * such as the {@code valueOf} call of a boxing conversion, the {@code intValue} call of an
     * unboxing conversion, and the {@code iterator} call of an enhanced for loop.
     *
     * <p>These trees are built by {@code TreeBuilder} inside the CFG builder, so they are not part
     * of the AST that this visitor scans and {@link #visitMethodInvocation} never sees them.
     * Without this, a type system's declaration of the called method is enforced for an explicit
     * call and silently ignored for the conversion that desugars to the same call.
     *
     * @param cfg the CFG whose synthetic method invocations to check
     */
    public void checkSyntheticMethodInvocations(ControlFlowGraph cfg) {
        if (ignoreDeadCode) {
            for (Node node : cfg.getAllNodes(atypeFactory::isIgnoredExceptionType)) {
                checkIfSyntheticMethodInvocation(node);
            }
            return;
        }
        // The visitor checks unreachable code, too, so check its synthetic invocations as well.
        // getAllNodesIncludingUnreachable returns the reachable nodes first.
        List<Node> reachableNodes = cfg.getAllNodes();
        List<Node> allNodes = cfg.getAllNodesIncludingUnreachable();
        for (Node node : reachableNodes) {
            checkIfSyntheticMethodInvocation(node);
        }
        // The CFG copies the close() call of a resource for every exit of a try-with-resources,
        // including an exit that cannot be taken, and the copies share their receiver node.  A
        // copy in unreachable code has no dataflow store, so its receiver would get the declared
        // type of the resource variable; skip it, since a reachable copy is checked.
        Set<Node> reachableReceivers = null;
        for (Node node : allNodes.subList(reachableNodes.size(), allNodes.size())) {
            if (node.getInSource() || !(node instanceof MethodInvocationNode)) {
                continue;
            }
            if (reachableReceivers == null) {
                reachableReceivers = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Node reachable : reachableNodes) {
                    if (!reachable.getInSource() && reachable instanceof MethodInvocationNode) {
                        Node receiver =
                                ((MethodInvocationNode) reachable).getTarget().getReceiver();
                        if (receiver != null) {
                            reachableReceivers.add(receiver);
                        }
                    }
                }
            }
            if (!reachableReceivers.contains(
                    ((MethodInvocationNode) node).getTarget().getReceiver())) {
                checkIfSyntheticMethodInvocation(node);
            }
        }
    }

    /**
     * Calls {@link #checkSyntheticMethodInvocation} if {@code node} is a synthetic method
     * invocation of a method that has an element.
     *
     * @param node a node of a CFG
     */
    private void checkIfSyntheticMethodInvocation(Node node) {
        if (node.getInSource() || !(node instanceof MethodInvocationNode)) {
            return;
        }
        MethodInvocationTree tree = ((MethodInvocationNode) node).getTree();
        if (tree == null || TreeUtils.elementFromUse(tree) == null) {
            return;
        }
        checkSyntheticMethodInvocation((MethodInvocationNode) node, tree);
    }

    /**
     * Checks that the receiver and the arguments of one synthetic method invocation satisfy the
     * declared type of the method that the conversion calls.
     *
     * <p>The types come from the dataflow store at the invocation rather than from {@link
     * AnnotatedTypeFactory#getAnnotatedType(Tree)}. A conversion usually applies to a local or a
     * resource variable, whose declared type is the top qualifier under CLIMB-to-top and whose real
     * type is whatever dataflow refined it to, so the declared type would report an error on almost
     * every conversion.
     *
     * <p>As for an explicit call, nothing is checked if {@link #shouldSkipUses(ExpressionTree)}
     * holds for the invocation.
     *
     * @param node the synthetic invocation
     * @param tree the tree of {@code node}
     */
    protected void checkSyntheticMethodInvocation(
            MethodInvocationNode node, MethodInvocationTree tree) {
        if (shouldSkipUses(tree)) {
            return;
        }
        AnnotatedExecutableType invokedMethod = atypeFactory.methodFromUse(tree).executableType;
        ExecutableElement method = invokedMethod.getElement();
        // The argument trees of a synthetic invocation are the source expressions being
        // converted, so their types are already the refined ones.  Unlike checkArguments, do not
        // scan the arguments: the visitor scans them as part of the AST, and here it is not
        // positioned inside the method, so a visit from here would see a tree path without the
        // argument's enclosing statements (InterningVisitor's heuristics walk that path).
        List<AnnotatedTypeMirror> parameterTypes = invokedMethod.getParameterTypes();
        List<? extends ExpressionTree> arguments = tree.getArguments();
        int numArguments = Math.min(parameterTypes.size(), arguments.size());
        for (int i = 0; i < numArguments; i++) {
            commonAssignmentCheck(
                    parameterTypes.get(i),
                    arguments.get(i),
                    "argument.type.incompatible",
                    method.getParameters().get(i),
                    ElementUtils.getSimpleDescription(method));
        }

        // Report a receiver error only if the call is rejected under both the type that the tree
        // gives and the type that dataflow gives.  For a local or a resource variable the tree
        // gives the top qualifier under CLIMB-to-top, which rejects nearly every conversion; the
        // refined type from the store is the real one, but it is not always comparable with the
        // declared receiver.  Requiring both keeps this check from inventing an error that the
        // same call written out in source would not get.
        Node receiverNode = node.getTarget().getReceiver();
        AnnotatedTypeMirror refined = receiverNode == null ? null : typeAtNode(receiverNode, node);
        if (refined == null || isInvocabilityError(invokedMethod, tree, refined)) {
            checkMethodInvocability(invokedMethod, tree, null);
        }
    }

    /**
     * Returns the type that dataflow determined for {@code node} at {@code at}, or null if {@code
     * node} has no tree.
     *
     * @param node the node whose type to return
     * @param at the node at whose program point to read the store
     * @return the type of {@code node} at {@code at}, or null
     */
    private @Nullable AnnotatedTypeMirror typeAtNode(Node node, Node at) {
        if (node.getTree() == null) {
            return null;
        }
        AnnotatedTypeMirror type = atypeFactory.getAnnotatedType(node.getTree());
        if (at.getBlock() == null) {
            return type;
        }
        CFAbstractStore<?, ?> store = (CFAbstractStore<?, ?>) atypeFactory.getStoreBefore(at);
        if (store == null) {
            return type;
        }
        JavaExpression expr;
        try {
            expr = JavaExpression.fromNode(node);
        } catch (RuntimeException e) {
            // The node has no JavaExpression form; its declared type is the best available.
            return type;
        }
        if (!CFAbstractStore.canInsertJavaExpression(expr)) {
            // A literal, for instance.  The store holds no value for it, and getValue would throw;
            // the type from the tree is already the right one.
            return type;
        }
        CFAbstractValue<?> value = store.getValue(expr);
        if (value == null) {
            return type;
        }
        // getAnnotatedType returns a cached type, so refine a copy rather than mutating it.
        AnnotatedTypeMirror refined = type.deepCopy();
        refined.replaceAnnotations(value.getAnnotations());
        return refined;
    }

    /**
     * Performs a method invocation check.
     *
     * <p>An invocation of a method, m, on the receiver, r is valid only if:
     *
     * <ul>
     *   <li>passed arguments are subtypes of corresponding m parameters
     *   <li>r is a subtype of m receiver type
     *   <li>if m is generic, passed type arguments are subtypes of m type variables
     * </ul>
     */
    @Override
    public Void visitMethodInvocation(MethodInvocationTree tree, Void p) {
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        // Skip calls to the Enum constructor (they're generated by javac and
        // hard to check), also see CFGBuilder.visitMethodInvocation.
        if (TreeUtils.elementFromUse(tree) == null || TreeUtils.isEnumSuperCall(tree)) {
            return super.visitMethodInvocation(tree, p);
        }

        validateExplicitTypeArguments(tree, tree.getTypeArguments());
        if (shouldSkipUses(tree)) {
            return super.visitMethodInvocation(tree, p);
        }
        // Scan the annotations in the explicit type arguments, which super would scan.
        scan(tree.getTypeArguments(), p);
        ParameterizedExecutableType preInference =
                atypeFactory.methodFromUseWithoutTypeArgInference(tree);
        boolean hasTypeParams =
                !preInference.executableType.getElement().getTypeParameters().isEmpty();
        if (hasTypeParams && preInference.typeArgs.isEmpty()) {
            if (!checkTypeArgumentInference(tree, preInference.executableType)) {
                return null;
            }
        }
        // TODO: Reuse preInference when there are no type arguments to infer. Currently only
        // methodFromUse adapts the parameters to the arguments (vararg expansion), because that
        // is tied to type argument inference; separate the two first.
        ParameterizedExecutableType mType = atypeFactory.methodFromUse(tree);
        AnnotatedExecutableType invokedMethod = mType.executableType;
        List<AnnotatedTypeMirror> typeargs = mType.typeArgs;
        atypeFactory
                .getDependentTypesHelper()
                .checkMethodInvocationForInexpressibleExpressions(invokedMethod, tree);

        List<AnnotatedTypeParameterBounds> paramBounds =
                CollectionsPlume.mapList(
                        AnnotatedTypeVariable::getBounds, invokedMethod.getTypeVariables());

        ExecutableElement method = invokedMethod.getElement();
        CharSequence methodName = ElementUtils.getSimpleDescription(method);
        checkTypeArguments(
                tree,
                paramBounds,
                typeargs,
                tree.getTypeArguments(),
                methodName,
                invokedMethod.getTypeVariables());
        List<AnnotatedTypeMirror> params = invokedMethod.getParameterTypes();
        checkArguments(params, tree.getArguments(), methodName, method.getParameters());
        checkVarargs(invokedMethod, tree);

        if (ElementUtils.isMethod(
                invokedMethod.getElement(), vectorCopyInto, atypeFactory.getProcessingEnv())) {
            typeCheckVectorCopyIntoArgument(tree, params);
        }

        checkMethodInvocability(invokedMethod, tree);

        ExecutableElement invokedMethodElement = invokedMethod.getElement();
        // check precondition annotations
        checkPreconditions(
                tree, atypeFactory.getContractsFromMethod().getPreconditions(invokedMethodElement));

        if (TreeUtils.isSuperConstructorCall(tree)) {
            checkSuperConstructorCall(tree);
        } else if (TreeUtils.isThisConstructorCall(tree)) {
            checkThisConstructorCall(tree);
        }

        // Do not call super, as that would observe the arguments without
        // a set assignment context.
        scan(tree.getMethodSelect(), p);

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return null; // super.visitMethodInvocation(tree, p);
    }

    /**
     * Reports a "type.arguments.not.inferred" error if type argument inference fails and returns
     * true if inference did not fail.
     *
     * @param tree a tree that requires type argument inference
     * @param methodType the type of the method before type argument substitution
     * @return true if type argument inference succeeds
     */
    private boolean checkTypeArgumentInference(
            ExpressionTree tree, AnnotatedExecutableType methodType) {
        InferenceResult args = atypeFactory.inferTypeArguments(tree, methodType);
        if (args != null && !args.inferenceFailed()) {
            return true;
        }
        if (args.inferenceBudgetExceeded()) {
            // Not a crash: inference was deliberately abandoned because the invocation is too
            // complex. Point the user at the fix -- supplying explicit type arguments -- with a
            // concrete example using the types javac inferred for this call.
            checker.reportError(
                    tree,
                    "type.argument.inference.budget",
                    ElementUtils.getSimpleDescription(methodType.getElement()),
                    explicitTypeArgumentExample(tree, methodType));
            return false;
        }
        if (args.inferenceCrashed()) {
            checker.reportError(
                    tree,
                    "type.argument.inference.crashed",
                    ElementUtils.getSimpleDescription(methodType.getElement()),
                    args == null ? "" : args.getErrorMsg());
            return false;
        }
        reportTypeArgumentInferenceFailure(tree, methodType, args);
        return false;
    }

    /**
     * Reports that type argument inference failed because the annotation constraint system had no
     * satisfying solution -- as opposed to {@link InferenceResult#inferenceBudgetExceeded()} or
     * {@link InferenceResult#inferenceCrashed()}, which are reported separately by {@link
     * #checkTypeArgumentInference} and never reach this method. This can happen even when javac's
     * own (unannotated) type argument inference succeeds for the same invocation, for example when
     * a type system's qualifier encoding makes some constraint sets unsatisfiable that are not
     * actually errors.
     *
     * <p>Regardless of how this method reports the failure (or whether it reports anything at all),
     * the caller treats type argument inference as failed for {@code tree}: it skips this
     * invocation's structural checks (argument and type-argument-bound compatibility), exactly as
     * it does for the budget-exceeded and crashed cases. This does not change the type computed for
     * the invocation expression itself, which {@link
     * org.checkerframework.framework.util.AnnotatedTypes#findTypeArguments} produces independently
     * of this method, using the same best-effort type arguments that {@code inferenceResult}
     * already carries.
     *
     * <p>The default implementation reports a hard error. A checker whose qualifier encoding makes
     * this failure mode common and usually spurious (for example, one with a nonstandard qualifier
     * order) may override this method to report a warning instead, via {@link
     * org.checkerframework.framework.source.SourceChecker#reportWarning} with the same {@code
     * "type.arguments.not.inferred"} message key, or to suppress the diagnostic entirely.
     *
     * @param tree a tree that requires type argument inference
     * @param methodType the type of the method before type argument substitution
     * @param inferenceResult the failed result of type argument inference; never null at this call
     *     site, because {@link #checkTypeArgumentInference} already dereferences it (via {@link
     *     InferenceResult#inferenceBudgetExceeded()} and {@link
     *     InferenceResult#inferenceCrashed()}) before reaching this method, so a null value there
     *     would already have thrown a {@link NullPointerException}
     */
    protected void reportTypeArgumentInferenceFailure(
            ExpressionTree tree,
            AnnotatedExecutableType methodType,
            InferenceResult inferenceResult) {
        checker.reportError(
                tree,
                "type.arguments.not.inferred",
                ElementUtils.getSimpleDescription(methodType.getElement()),
                inferenceResult.getErrorMsg());
    }

    /**
     * Returns a concrete example of an explicit type-argument invocation for a call whose annotated
     * type arguments could not be inferred. For each type variable it suggests the Java type that
     * javac inferred for this specific call (via {@link TreeUtils#inferredTypeArguments}), falling
     * back to the type variable's upper bound where the value cannot be recovered. For example, for
     * {@code <T> T id(T)} declared in {@code Foo}, the call {@code id("s")} yields {@code
     * Foo.<String>id(...)}; an instance method uses {@code receiver.}; a generic constructor of
     * {@code Foo} yields {@code new <...>Foo(...)}. Used by {@code type.argument.inference.budget}.
     *
     * @param tree the method-invocation, constructor, or member-reference tree
     * @param methodType the method or constructor (before type-argument substitution) whose type
     *     arguments could not be inferred
     * @return a concrete explicit-type-argument example for the invocation
     */
    private String explicitTypeArgumentExample(
            ExpressionTree tree, AnnotatedExecutableType methodType) {
        Map<Element, TypeMirror> javacInferred = TreeUtils.inferredTypeArguments(tree);
        StringJoiner typeArgs = new StringJoiner(", ", "<", ">");
        for (AnnotatedTypeVariable typeVar : methodType.getTypeVariables()) {
            TypeMirror value = javacInferred.get(typeVar.getUnderlyingType().asElement());
            if (value == null || value.getKind() == TypeKind.NULL) {
                value = typeVar.getUpperBound().getUnderlyingType();
            }
            typeArgs.add(TypesUtils.simpleTypeName(value));
        }
        ExecutableElement elt = methodType.getElement();
        if (elt.getKind() == ElementKind.CONSTRUCTOR) {
            return "new " + typeArgs + elt.getEnclosingElement().getSimpleName() + "(...)";
        }
        String qualifier =
                ElementUtils.isStatic(elt)
                        ? elt.getEnclosingElement().getSimpleName().toString()
                        : "receiver";
        return qualifier + "." + typeArgs + elt.getSimpleName() + "(...)";
    }

    /**
     * Checks that the following rule is satisfied: The type on a constructor declaration must be a
     * supertype of the return type of "this()" invocation within that constructor.
     *
     * <p>Subclasses can override this method to change the behavior for just "this" constructor
     * class. Or override {@link #checkThisOrSuperConstructorCall(MethodInvocationTree, String)} to
     * change the behavior for "this" and "super" constructor calls.
     *
     * @param thisCall the AST node for the constructor call
     */
    protected void checkThisConstructorCall(MethodInvocationTree thisCall) {
        checkThisOrSuperConstructorCall(thisCall, "this.invocation.invalid");
    }

    /**
     * Checks that the following rule is satisfied: The type on a constructor declaration must be a
     * supertype of the return type of "super()" invocation within that constructor.
     *
     * <p>Subclasses can override this method to change the behavior for just "super" constructor
     * class. Or override {@link #checkThisOrSuperConstructorCall(MethodInvocationTree, String)} to
     * change the behavior for "this" and "super" constructor calls.
     *
     * @param superCall the AST node for the super constructor call
     */
    protected void checkSuperConstructorCall(MethodInvocationTree superCall) {
        checkThisOrSuperConstructorCall(superCall, "super.invocation.invalid");
        checkSuperclassEnclosingInstance(superCall);
    }

    /**
     * Checks that the qualifiers of the type arguments of the enclosing instance of a superclass
     * constructor invocation are those of the enclosing type of the superclass, if the Java type
     * arguments are the same. The superclass of {@code class Sub extends Outer<String>.Inner} is
     * fixed by the extends clause, so its enclosing instance, the {@code o} of {@code o.super()} or
     * else the innermost enclosing instance of a subclass of {@code Outer}, must be an {@code
     * Outer<String>}: otherwise the members that {@code Sub} inherits from {@code Inner} have the
     * wrong type arguments. The qualifiers of the enclosing instance itself are not checked.
     *
     * @param superCall a superclass constructor invocation
     */
    private void checkSuperclassEnclosingInstance(MethodInvocationTree superCall) {
        ClassTree classTree = TreePathUtil.enclosingClass(atypeFactory.getPath(superCall));
        if (classTree == null) {
            return;
        }
        TypeElement classElement = TreeUtils.elementFromDeclaration(classTree);
        TypeMirror javaSuperclass = classElement.getSuperclass();
        if (javaSuperclass.getKind() != TypeKind.DECLARED
                || !TypesUtils.hasEnclosingType(javaSuperclass)) {
            // The superclass is not an inner class.
            return;
        }
        if (ElementUtils.isAnonymous(classElement)) {
            // The superclass of an anonymous class is a member of its enclosing instance's type.
            return;
        }
        AnnotatedDeclaredType classType = atypeFactory.getAnnotatedType(classTree);
        // The first direct supertype of a class is its superclass.
        AnnotatedDeclaredType superclass = classType.directSupertypes().get(0);
        AnnotatedDeclaredType formal = superclass.getEnclosingType();
        if (formal == null || superclass.isUnderlyingTypeRaw()) {
            return;
        }
        AnnotatedTypeMirror actual;
        ExpressionTree explicitEnclosing = TreeUtils.getReceiverTree(superCall);
        if (explicitEnclosing != null) {
            actual = atypeFactory.getAnnotatedType(explicitEnclosing);
        } else {
            // The implicit enclosing instance is the innermost enclosing instance, other than the
            // class itself, of a subclass of the superclass's enclosing class (JLS 8.8.7.1). The
            // search starts from the enclosing type, which excludes the class itself.
            actual =
                    AnnotatedTypes.innermostEnclosingSubtype(
                            classType.getEnclosingType(), formal.getUnderlyingType(), types);
        }
        while (actual != null && actual.getKind() == TypeKind.TYPEVAR) {
            actual = ((AnnotatedTypeVariable) actual).getUpperBound();
        }
        if (actual != null && actual.getKind() == TypeKind.INTERSECTION) {
            // The bound that is a subtype of the enclosing type of the superclass.
            AnnotatedTypeMirror subtypeBound = null;
            for (AnnotatedTypeMirror bound : ((AnnotatedIntersectionType) actual).getBounds()) {
                if (TypesUtils.isErasedSubtype(
                        bound.getUnderlyingType(), formal.getUnderlyingType(), types)) {
                    subtypeBound = bound;
                    break;
                }
            }
            actual = subtypeBound;
        }
        if (actual == null || actual.getKind() != TypeKind.DECLARED) {
            return;
        }
        AnnotatedDeclaredType actualAsFormal = AnnotatedTypes.asSuper(atypeFactory, actual, formal);
        if (!types.isSameType(actualAsFormal.getUnderlyingType(), formal.getUnderlyingType())) {
            // Java does not require the type arguments of the enclosing instance to be those of
            // the enclosing type of the superclass; only check the qualifiers when they are.
            return;
        }
        // Compare only the type arguments.
        for (AnnotatedDeclaredType a = actualAsFormal, f = formal;
                a != null && f != null;
                a = a.getEnclosingType(), f = f.getEnclosingType()) {
            a.replaceAnnotations(f.getAnnotations());
        }
        if (!typeHierarchy.isSubtype(actualAsFormal, formal)) {
            FoundRequired pair = FoundRequired.of(actualAsFormal, formal);
            checker.reportError(
                    superCall, "enclosingexpr.type.incompatible", pair.found, pair.required);
        }
    }

    /**
     * Checks that the following rule is satisfied: The type on a constructor declaration must be a
     * supertype of the return type of "this()" or "super()" invocation within that constructor.
     *
     * @param call the AST node for the constructor call
     * @param errorKey the error message key to use if the check fails
     */
    protected void checkThisOrSuperConstructorCall(
            MethodInvocationTree call, @CompilerMessageKey String errorKey) {
        TreePath path = atypeFactory.getPath(call);
        MethodTree enclosingMethod = TreePathUtil.enclosingMethod(path);
        AnnotatedTypeMirror superType = atypeFactory.getAnnotatedType(call);
        AnnotatedExecutableType constructorType = atypeFactory.getAnnotatedType(enclosingMethod);
        AnnotatedTypeMirror returnType = constructorType.getReturnType();
        AnnotationMirrorSet topAnnotations = qualHierarchy.getTopAnnotations();
        for (AnnotationMirror topAnno : topAnnotations) {
            if (!typeHierarchy.isSubtypeShallowEffective(superType, returnType, topAnno)) {
                AnnotationMirror superAnno = superType.getAnnotationInHierarchy(topAnno);
                AnnotationMirror constructorReturnAnno =
                        returnType.getAnnotationInHierarchy(topAnno);
                checker.reportError(call, errorKey, constructorReturnAnno, call, superAnno);
            }
        }
    }

    /**
     * If the given invocation is a varargs invocation, check that the array type of actual varargs
     * is a subtype of the corresponding formal parameter; issues "argument.invalid" error if not.
     *
     * <p>The caller must type-check for each element in varargs before or after calling this
     * method.
     *
     * @see #checkArguments
     * @param invokedMethod the method type to be invoked
     * @param tree method or constructor invocation tree
     */
    protected void checkVarargs(AnnotatedExecutableType invokedMethod, Tree tree) {
        if (!TreeUtils.isVarargsCall(tree)) {
            // If not a varargs invocation, type checking is already done in checkArguments.
            return;
        }
        if (tree instanceof MethodInvocationTree
                && TreeUtils.isSignaturePolymorphic((MethodInvocationTree) tree)) {
            // Signature polymorphic methods are type-checked at runtime.
            return;
        }

        if (!shouldCheckVarargs(tree)) {
            return;
        }

        // This is the varags type, an array.
        AnnotatedArrayType lastParamAnnotatedType = invokedMethod.getVarargType();

        AnnotatedTypeMirror wrappedVarargsType = atypeFactory.getAnnotatedTypeVarargsArray(tree);

        // When dataflow analysis is not enabled, it will be null and we can suppose there is no
        // annotation to be checked for generated varargs array.
        if (wrappedVarargsType == null) {
            return;
        }

        // The component type of wrappedVarargsType might not be a subtype of the component type of
        // lastParamAnnotatedType due to the difference of type inference between for an expression
        // and an invoked method element. We can consider that the component type of actual is same
        // with formal one because type checking for elements will be done in checkArguments. This
        // is also needed to avoid duplicating error message caused by elements in varargs.
        if (wrappedVarargsType.getKind() == TypeKind.ARRAY) {
            ((AnnotatedArrayType) wrappedVarargsType)
                    .setComponentType(lastParamAnnotatedType.getComponentType());
        }

        commonAssignmentCheck(
                lastParamAnnotatedType, wrappedVarargsType, tree, "varargs.type.incompatible");
    }

    /**
     * Returns true if the varargs array created for the given varargs invocation should be checked
     * against the formal varargs parameter type.
     *
     * <p>The default implementation returns false if zero varargs actual arguments were passed at
     * the call site, because no user arguments were passed to populate the varargs array. Checkers
     * that enforce container array annotations on implicit empty arrays (such as the Value Checker
     * enforcing {@code @MinLen}) may override this method to return true even when zero varargs
     * actual arguments were passed.
     *
     * @param tree the invocation tree
     * @return true if the varargs array should be checked
     */
    protected boolean shouldCheckVarargs(Tree tree) {
        return !TreeUtils.isCallToVarargsMethodWithZeroVarargsActuals(tree);
    }

    /**
     * Checks that all the given {@code preconditions} hold true immediately prior to the method
     * invocation or variable access at {@code tree}.
     *
     * @param tree the method invocation; immediately prior to it, the preconditions must hold true
     * @param preconditions the preconditions to be checked
     */
    protected void checkPreconditions(MethodInvocationTree tree, Set<Precondition> preconditions) {
        // This check is needed for the GUI effects and Units Checkers tests to pass.
        // TODO: Remove this check and investigate the root cause.
        if (preconditions.isEmpty()) {
            return;
        }

        StringToJavaExpression stringToJavaExpr =
                stringExpr -> StringToJavaExpression.atMethodInvocation(stringExpr, tree, checker);
        for (Contract c : preconditions) {
            Precondition p = (Precondition) c;
            String expressionString = p.expressionString;
            AnnotationMirror anno =
                    c.viewpointAdaptDependentTypeAnnotation(atypeFactory, stringToJavaExpr, tree);
            JavaExpression exprJe;
            try {
                exprJe = StringToJavaExpression.atMethodInvocation(expressionString, tree, checker);
            } catch (JavaExpressionParseException e) {
                // report errors here
                checker.report(tree, new DiagMessage(e));
                return;
            }

            CFAbstractStore<?, ?> store = atypeFactory.getStoreBefore(tree);

            AnnotationMirrorSet annos =
                    atypeFactory.getAnnotatedTypeBefore(exprJe, tree).getAnnotations();

            AnnotationMirror inferredAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(annos, anno);

            // If the expression is "this", then get the type of the method receiver.
            // TODO: There are other expressions that can be converted to trees, "#1" for
            // example.
            if (expressionString.equals("this")
                    && qualHierarchy.getTopAnnotations().contains(inferredAnno)) {
                AnnotatedTypeMirror atype = atypeFactory.getReceiverType(tree);
                if (atype != null) {
                    annos = atype.getEffectiveAnnotations();
                    inferredAnno = qualHierarchy.findAnnotationInSameHierarchy(annos, anno);
                }
            }

            if (!checkContract(exprJe, anno, inferredAnno, store)) {
                if (exprJe != null) {
                    expressionString = exprJe.toString();
                }
                checker.reportError(
                        tree,
                        "contracts.precondition.not.satisfied",
                        tree.getMethodSelect().toString(),
                        contractExpressionAndType(expressionString, inferredAnno),
                        contractExpressionAndType(expressionString, anno));
            }
        }
    }

    /**
     * Returns true if and only if {@code inferredAnnotation} is valid for a given expression to
     * match the {@code necessaryAnnotation}.
     *
     * <p>By default, {@code inferredAnnotation} must be a subtype of (or equal to) {@code
     * necessaryAnnotation}, but subclasses might override this behavior.
     *
     * @param expr an expression
     * @param necessaryAnnotation the annotation that is required for the expression
     * @param inferredAnnotation the annotation that is inferred for the expression
     * @param store the store
     * @return true if {@code inferredAnnotation} is a subtype of {@code necessaryAnnotation}
     */
    protected boolean checkContract(
            JavaExpression expr,
            AnnotationMirror necessaryAnnotation,
            AnnotationMirror inferredAnnotation,
            CFAbstractStore<?, ?> store) {
        if (inferredAnnotation == null) {
            return false;
        }
        TypeMirror exprTM = expr.getType();
        return qualHierarchy.isSubtypeShallow(inferredAnnotation, necessaryAnnotation, exprTM);
    }

    /**
     * Type checks the method arguments of {@code Vector.copyInto()}.
     *
     * <p>The Checker Framework special-cases the method invocation, as its type safety cannot be
     * expressed by Java's type system.
     *
     * <p>For a Vector {@code v} of type {@code Vector<E>}, the method invocation {@code
     * v.copyInto(arr)} is type-safe iff {@code arr} is an array of type {@code T[]}, where {@code
     * T} is a subtype of {@code E}.
     *
     * <p>In other words, this method checks that the type argument of the receiver method is a
     * subtype of the component type of the passed array argument.
     *
     * @param tree a method invocation of {@code Vector.copyInto()}
     * @param params the types of the parameters of {@code Vectory.copyInto()}
     */
    protected void typeCheckVectorCopyIntoArgument(
            MethodInvocationTree tree, List<? extends AnnotatedTypeMirror> params) {
        assert params.size() == 1
                : "invalid no. of parameters " + params + " found for method invocation " + tree;
        assert tree.getArguments().size() == 1
                : "invalid no. of arguments in method invocation " + tree;

        AnnotatedTypeMirror passed = atypeFactory.getAnnotatedType(tree.getArguments().get(0));
        AnnotatedArrayType passedAsArray = (AnnotatedArrayType) passed;

        AnnotatedTypeMirror receiver = atypeFactory.getReceiverType(tree);
        AnnotatedDeclaredType receiverAsVector =
                AnnotatedTypes.asSuper(atypeFactory, receiver, vectorType);
        if (receiverAsVector.getTypeArguments().isEmpty()) {
            return;
        }

        AnnotatedTypeMirror argComponent = passedAsArray.getComponentType();
        AnnotatedTypeMirror vectorTypeArg = receiverAsVector.getTypeArguments().get(0);
        Tree errorLocation = tree.getArguments().get(0);
        if (TypesUtils.isErasedSubtype(
                vectorTypeArg.getUnderlyingType(), argComponent.getUnderlyingType(), types)) {
            commonAssignmentCheck(
                    argComponent,
                    vectorTypeArg,
                    errorLocation,
                    "vector.copyinto.type.incompatible");
        } else {
            checker.reportError(
                    errorLocation,
                    "vector.copyinto.type.incompatible",
                    vectorTypeArg,
                    argComponent);
        }
    }

    /**
     * Performs a new class invocation check.
     *
     * <p>An invocation of a constructor, c, is valid only if:
     *
     * <ul>
     *   <li>passed arguments are subtypes of corresponding c parameters
     *   <li>if c is generic, passed type arguments are subtypes of c type variables
     * </ul>
     */
    @Override
    public Void visitNewClass(NewClassTree tree, Void p) {
        validateExplicitTypeArguments(tree, tree.getTypeArguments());
        if (checker.shouldSkipUses(TreeUtils.elementFromUse(tree))) {
            return super.visitNewClass(tree, p);
        }
        // Scan the annotations in the explicit type arguments, which super would scan.
        scan(tree.getTypeArguments(), p);

        ParameterizedExecutableType preInference =
                atypeFactory.constructorFromUseWithoutTypeArgInference(tree);
        if (!preInference.executableType.getElement().getTypeParameters().isEmpty()
                || TreeUtils.isDiamondTree(tree)) {
            // For an anonymous class, `new C<>(args) {...}`, the type arguments of C are inferred
            // from the super constructor.
            AnnotatedExecutableType inferenceType =
                    TreeUtils.isAnonymousDiamondTree(tree)
                            ? atypeFactory.getAnonymousDiamondSuperConstructor(tree)
                            : preInference.executableType;
            if (!checkTypeArgumentInference(tree, inferenceType)) {
                return null;
            }
        }

        ParameterizedExecutableType fromUse = atypeFactory.constructorFromUse(tree);
        AnnotatedExecutableType constructorType = fromUse.executableType;
        List<AnnotatedTypeMirror> typeargs = fromUse.typeArgs;

        // Type check inner class enclosing expr type
        checkEnclosingExpr(tree, constructorType);
        List<? extends ExpressionTree> passedArguments = tree.getArguments();
        List<AnnotatedTypeMirror> params = constructorType.getParameterTypes();

        ExecutableElement constructor = constructorType.getElement();
        CharSequence constructorName = ElementUtils.getSimpleDescription(constructor);

        List<? extends VariableElement> constructorParams = constructor.getParameters();
        if (TreeUtils.hasEnclosingInstanceParameter(constructor, tree)) {
            // The first parameter is the enclosing instance, which is not among the arguments;
            // see AnnotatedTypes#adaptParameters.
            constructorParams = constructorParams.subList(1, constructorParams.size());
        }
        checkArguments(params, passedArguments, constructorName, constructorParams);
        checkVarargs(constructorType, tree);

        List<AnnotatedTypeParameterBounds> paramBounds =
                CollectionsPlume.mapList(
                        AnnotatedTypeVariable::getBounds, constructorType.getTypeVariables());

        checkTypeArguments(
                tree,
                paramBounds,
                typeargs,
                tree.getTypeArguments(),
                constructorName,
                constructor.getTypeParameters());

        boolean valid = validateTypeOf(tree);

        if (valid) {
            AnnotatedDeclaredType dt = atypeFactory.getAnnotatedType(tree);
            checkDiamondTypeArguments(tree, dt);
            atypeFactory.getDependentTypesHelper().checkTypeForErrorExpressions(dt, tree);
            checkConstructorInvocation(dt, constructorType, tree);
        }
        // Do not call super, as that would observe the arguments without
        // a set assignment context.
        scan(tree.getEnclosingExpression(), p);
        scan(tree.getIdentifier(), p);
        scan(tree.getClassBody(), p);

        return null;
    }

    @Override
    public Void visitLambdaExpression(LambdaExpressionTree tree, Void p) {

        AnnotatedExecutableType functionType = atypeFactory.getFunctionTypeFromTree(tree);

        if (!(tree.getBody() instanceof BlockTree)) {
            // Check return type for single statement returns here.
            AnnotatedTypeMirror ret = functionType.getReturnType();
            if (ret.getKind() != TypeKind.VOID) {
                commonAssignmentCheck(
                        ret, (ExpressionTree) tree.getBody(), "return.type.incompatible");
            }
        }

        // Check parameters
        for (int i = 0; i < functionType.getParameterTypes().size(); ++i) {
            AnnotatedTypeMirror lambdaParameter =
                    atypeFactory.getAnnotatedType(tree.getParameters().get(i));
            commonAssignmentCheck(
                    lambdaParameter,
                    functionType.getParameterTypes().get(i),
                    tree.getParameters().get(i),
                    "lambda.param.type.incompatible",
                    i);
        }

        // TODO: Postconditions?
        // https://github.com/typetools/checker-framework/issues/801

        return super.visitLambdaExpression(tree, p);
    }

    @Override
    public Void visitMemberReference(MemberReferenceTree tree, Void p) {
        validateExplicitTypeArguments(tree, tree.getTypeArguments());
        // A type before ::, as List<Box<@Nullable String>> in List<Box<@Nullable String>>::size or
        // Outer<@Nullable String>.Inner in Outer<@Nullable String>.Inner::m, is a written type,
        // too. A simple name, as Box in Box::m, has no written annotations or type arguments.
        ExpressionTree qualifier = tree.getQualifierExpression();
        if (!(qualifier instanceof IdentifierTree) && TreeUtils.isTypeTree(qualifier)) {
            validateTypeOf(qualifier);
        }
        checkMethodReferencePreconditions(tree);
        this.checkMethodReferenceAsOverride(tree, p);
        return super.visitMemberReference(tree, p);
    }

    /**
     * Reports each precondition of the method that a method reference refers to: it need not hold
     * when the function is invoked. This is conservative: the precondition may hold at every
     * invocation, for example because it holds where the method reference is written and cannot
     * change, which the analysis of the equivalent lambda can establish, or because a precondition
     * of the functional interface method implies it. This needs only the referenced method, so it
     * does not depend on type argument inference or on the functional interface. As for a method
     * invocation, nothing is reported if {@link #shouldSkipUses(ExpressionTree)} returns true.
     *
     * <p>TODO: Allow a precondition that a precondition of the functional interface method implies,
     * which is checked at every invocation of the function. That needs the precondition translated
     * into the terms of the functional interface method: for an unbound method reference, {@code
     * this} is {@code #1} and {@code #i} is {@code #(i+1)}.
     *
     * @param tree a method reference
     */
    private void checkMethodReferencePreconditions(MemberReferenceTree tree) {
        if (shouldSkipUses(tree)) {
            return;
        }
        ExecutableElement method = TreeUtils.elementFromUse(tree);
        for (Precondition precondition :
                atypeFactory.getContractsFromMethod().getPreconditions(method)) {
            checker.reportError(
                    tree,
                    "contracts.precondition.methodref.invalid",
                    method.getSimpleName(),
                    precondition.expressionString,
                    precondition.annotation);
        }
    }

    /** A set containing {@code Tree.Kind.METHOD} and {@code Tree.Kind.LAMBDA_EXPRESSION}. */
    private final ArraySet<Tree.Kind> methodAndLambdaExpression =
            new ArraySet<>(Arrays.asList(Tree.Kind.METHOD, Tree.Kind.LAMBDA_EXPRESSION));

    /**
     * Checks that the type of the return expression is a subtype of the enclosing method required
     * return type. If not, it issues a "return.type.incompatible" error.
     */
    @Override
    public Void visitReturn(ReturnTree tree, Void p) {
        // Don't try to check return expressions for void methods.
        if (tree.getExpression() == null) {
            return super.visitReturn(tree, p);
        }

        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        Tree enclosing = TreePathUtil.enclosingOfKind(getCurrentPath(), methodAndLambdaExpression);

        AnnotatedTypeMirror declaredReturnType = null;
        if (enclosing instanceof MethodTree) {
            MethodTree enclosingMethod = (MethodTree) enclosing;
            boolean valid = validateTypeOf(enclosingMethod);
            if (valid) {
                declaredReturnType = atypeFactory.getMethodReturnType(enclosingMethod, tree);
            }
        } else {
            AnnotatedExecutableType result =
                    atypeFactory.getFunctionTypeFromTree((LambdaExpressionTree) enclosing);
            declaredReturnType = result.getReturnType();
        }

        if (declaredReturnType != null) {
            commonAssignmentCheck(
                    declaredReturnType, tree.getExpression(), "return.type.incompatible");
        }
        Void result = super.visitReturn(tree, p);

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return result;
    }

    /**
     * Ensure that the annotation arguments comply to their declarations. This needs some special
     * casing, as annotation arguments form special trees.
     */
    @Override
    public Void visitAnnotation(AnnotationTree tree, Void p) {
        List<? extends ExpressionTree> args = tree.getArguments();
        if (args.isEmpty()) {
            // Nothing to do if there are no annotation arguments.
            return null;
        }

        TypeElement annoType = (TypeElement) TreeInfo.symbol((JCTree) tree.getAnnotationType());

        Name annoName = annoType.getQualifiedName();
        if (InternalUtils.sameName(annoName, DefaultQualifier.class.getName())
                || InternalUtils.sameName(annoName, SuppressWarnings.class.getName())) {
            // Skip these two annotations, as we don't care about the arguments to them.
            return null;
        }

        List<ExecutableElement> methods = ElementFilter.methodsIn(annoType.getEnclosedElements());
        // Mapping from argument simple name to its annotated type.
        Map<String, AnnotatedTypeMirror> annoTypes = ArrayMap.newArrayMapOrHashMap(methods.size());
        for (ExecutableElement meth : methods) {
            AnnotatedExecutableType exeatm = atypeFactory.getAnnotatedType(meth);
            AnnotatedTypeMirror retty = exeatm.getReturnType();
            annoTypes.put(meth.getSimpleName().toString(), retty);
        }

        for (ExpressionTree arg : args) {
            if (!(arg instanceof AssignmentTree)) {
                // TODO: when can this happen?
                continue;
            }

            AssignmentTree at = (AssignmentTree) arg;
            // Ensure that we never ask for the annotated type of an annotation, because
            // we don't have a type for annotations.
            if (at.getExpression().getKind() == Tree.Kind.ANNOTATION) {
                visitAnnotation((AnnotationTree) at.getExpression(), p);
                continue;
            }
            if (at.getExpression() instanceof NewArrayTree) {
                NewArrayTree nat = (NewArrayTree) at.getExpression();
                boolean isAnno = false;
                for (ExpressionTree init : nat.getInitializers()) {
                    if (init.getKind() == Tree.Kind.ANNOTATION) {
                        visitAnnotation((AnnotationTree) init, p);
                        isAnno = true;
                    }
                }
                if (isAnno) {
                    continue;
                }
            }

            AnnotatedTypeMirror expected = annoTypes.get(at.getVariable().toString());
            AnnotatedTypeMirror actual = atypeFactory.getAnnotatedType(at.getExpression());
            if (expected.getKind() != TypeKind.ARRAY) {
                // Expected is not an array -> direct comparison.
                commonAssignmentCheck(
                        expected, actual, at.getExpression(), "annotation.type.incompatible");
            } else if (actual.getKind() == TypeKind.ARRAY) {
                // Both actual and expected are arrays.
                commonAssignmentCheck(
                        expected, actual, at.getExpression(), "annotation.type.incompatible");
            } else {
                // The declaration is an array type, but just a single element is given.
                commonAssignmentCheck(
                        ((AnnotatedArrayType) expected).getComponentType(),
                        actual,
                        at.getExpression(),
                        "annotation.type.incompatible");
            }
        }
        return null;
    }

    @Override
    public Void visitConditionalExpression(ConditionalExpressionTree tree, Void p) {
        if (TreeUtils.isPolyExpression(tree)) {
            // From the JLS:
            // A poly reference conditional expression is compatible with a target type T if its
            // second and third operand expressions are compatible with T. In the Checker
            // Framework, #commonAssignmentCheck(Tree, ExpressionTree, String, Object[]) checks
            // each operand of an assigned conditional expression, and
            // #commonAssignmentCheck(AnnotatedTypeMirror, ExpressionTree, String, Object[])
            // checks each result expression against T if one of them, possibly nested, is a
            // lambda expression or a method reference; otherwise the conditional expression is
            // checked as a whole.
            return super.visitConditionalExpression(tree, p);
        }

        // If the computation of the type of the ConditionalExpressionTree in
        // org.checkerframework.framework.type.TypeFromTree.TypeFromExpression.visitConditionalExpression(ConditionalExpressionTree,
        // AnnotatedTypeFactory) is correct, the following checks are redundant. However, let's add
        // another failsafe guard and do the checks.
        AnnotatedTypeMirror cond = atypeFactory.getAnnotatedType(tree);
        this.commonAssignmentCheck(cond, tree.getTrueExpression(), "conditional.type.incompatible");
        this.commonAssignmentCheck(
                cond, tree.getFalseExpression(), "conditional.type.incompatible");
        return super.visitConditionalExpression(tree, p);
    }

    /**
     * If "-AignoreDeadCode" was passed on the command line and {@code tree}'s condition is a
     * compile-time constant, skips checking the branch that can never execute.
     *
     * <p>Only {@code if} needs this treatment: a {@code while}/{@code for} loop whose condition is
     * a compile-time constant {@code false} is already a compile-time error (an unreachable
     * statement), so such a loop body cannot appear in valid Java source.
     */
    @Override
    public Void visitIf(IfTree tree, Void p) {
        if (ignoreDeadCode) {
            ExpressionTree condition = tree.getCondition();
            if (TreeUtils.isExprConstTrue(condition)) {
                scan(condition, p);
                return scan(tree.getThenStatement(), p);
            } else if (TreeUtils.isExprConstFalse(condition)) {
                scan(condition, p);
                // `scan` returns null (without doing anything) if passed a null tree, which
                // correctly handles an `if` with no `else`.
                return scan(tree.getElseStatement(), p);
            }
        }
        return super.visitIf(tree, p);
    }

    /**
     * This method validates the type of the switch expression. It issues an error if the type of a
     * value that the switch expression can result is not a subtype of the switch type.
     *
     * <p>If a subclass overrides this method, it must call {@code super.scan(switchExpressionTree,
     * null)} so that the blocks and statements in the cases are checked.
     *
     * @param switchExpressionTree a {@code SwitchExpressionTree}
     */
    public void visitSwitchExpression17(Tree switchExpressionTree) {
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        boolean valid = validateTypeOf(switchExpressionTree);
        if (valid) {
            AnnotatedTypeMirror switchType = atypeFactory.getAnnotatedType(switchExpressionTree);
            for (ExpressionTree valueTree :
                    TreeUtils.getResultExpressions((ExpressionTree) switchExpressionTree)) {
                commonAssignmentCheck(switchType, valueTree, "switch.expression.type.incompatible");
            }
        }
        super.scan(switchExpressionTree, null);

        checkSlowTypechecking(switchExpressionTree, startSlowTypeCheckingTree, startMillis);
    }

    // **********************************************************************
    // Check for illegal re-assignment
    // **********************************************************************

    /** Performs assignability check. */
    @Override
    public Void visitUnary(UnaryTree tree, Void p) {
        Tree.Kind treeKind = tree.getKind();
        if (treeKind == Tree.Kind.PREFIX_DECREMENT
                || treeKind == Tree.Kind.PREFIX_INCREMENT
                || treeKind == Tree.Kind.POSTFIX_DECREMENT
                || treeKind == Tree.Kind.POSTFIX_INCREMENT) {
            // Check the assignment that occurs at the increment/decrement. i.e.:
            // exp = exp + 1 or exp = exp - 1
            AnnotatedTypeMirror varType = atypeFactory.getAnnotatedTypeLhs(tree.getExpression());
            AnnotatedTypeMirror valueType;
            if (treeKind == Tree.Kind.POSTFIX_DECREMENT
                    || treeKind == Tree.Kind.POSTFIX_INCREMENT) {
                // For postfixed increments or decrements, the type of the tree the type of the
                // expression before 1 is added or subtracted. So, use a special method to get the
                // type after 1 has been added or subtracted.
                valueType = atypeFactory.getAnnotatedTypeRhsUnaryAssign(tree);
            } else {
                // For prefixed increments or decrements, the type of the tree the type of the
                // expression after 1 is added or subtracted. So, its type can be found using the
                // usual method.
                valueType = atypeFactory.getAnnotatedType(tree);
            }
            String errorKey =
                    (treeKind == Tree.Kind.PREFIX_INCREMENT
                                    || treeKind == Tree.Kind.POSTFIX_INCREMENT)
                            ? "unary.increment.type.incompatible"
                            : "unary.decrement.type.incompatible";
            commonAssignmentCheck(varType, valueType, tree, errorKey);
        }
        return super.visitUnary(tree, p);
    }

    /** Performs assignability check. */
    @Override
    public Void visitCompoundAssignment(CompoundAssignmentTree tree, Void p) {
        // If tree is the tree representing the compounds assignment s += expr,
        // Then this method should check whether s + expr can be assigned to s,
        // but the "s + expr" tree does not exist.  So instead, check that
        // s += expr can be assigned to s.
        commonAssignmentCheck(tree.getVariable(), tree, "compound.assignment.type.incompatible");
        return super.visitCompoundAssignment(tree, p);
    }

    // **********************************************************************
    // Check for invalid types inserted by the user
    // **********************************************************************

    @Override
    public Void visitNewArray(NewArrayTree tree, Void p) {
        boolean valid = validateTypeOf(tree);

        if (valid && tree.getType() != null) {
            AnnotatedArrayType arrayType = atypeFactory.getAnnotatedType(tree);
            atypeFactory.getDependentTypesHelper().checkTypeForErrorExpressions(arrayType, tree);
            if (tree.getInitializers() != null) {
                checkArrayInitialization(arrayType.getComponentType(), tree.getInitializers());
            }
        }

        return super.visitNewArray(tree, p);
    }

    /**
     * If the lint option "cast:redundant" is set, this method issues a warning if the cast is
     * redundant.
     *
     * @param typeCastTree the TypeCastTree to check
     */
    protected void checkTypecastRedundancy(TypeCastTree typeCastTree) {
        if (!lintCastRedundantEnabled) {
            return;
        }

        AnnotatedTypeMirror castType = atypeFactory.getAnnotatedType(typeCastTree);
        AnnotatedTypeMirror exprType = atypeFactory.getAnnotatedType(typeCastTree.getExpression());

        if (castType.equals(exprType)) {
            checker.reportWarning(typeCastTree, "cast.redundant", castType);
        }
    }

    /**
     * Issues a warning if the given explicitly-written typecast is unsafe. Does nothing if the lint
     * option "-cast:unsafe" is set. Only primary qualifiers are checked unless the command line
     * option "checkCastElementType" is supplied.
     *
     * @param typeCastTree an explicitly-written typecast
     */
    protected void checkTypecastSafety(TypeCastTree typeCastTree) {
        if (!lintCastUnsafeEnabled) {
            return;
        }
        AnnotatedTypeMirror castType = atypeFactory.getAnnotatedType(typeCastTree);
        AnnotatedTypeMirror exprType = atypeFactory.getAnnotatedType(typeCastTree.getExpression());
        boolean reported = false;
        for (AnnotationMirror top : atypeFactory.getQualifierParameterHierarchies(castType)) {
            if (!isTypeCastSafeInvariant(castType, exprType, top)) {
                FoundRequired pair = FoundRequired.of(exprType, castType);
                checker.reportError(
                        typeCastTree, "invariant.cast.unsafe", pair.found, pair.required);
            }
            reported = true; // don't issue cast unsafe warning.
        }

        // Don't call TypeHierarchy#isSubtype(exprType, castType) because the underlying Java types
        // will not be in the correct subtyping relationship if this is a downcast.
        if (!reported
                && !isTypeCastSafe(castType, exprType)
                && !isBoxingCastSafeForBoxedValue(typeCastTree, castType, exprType)) {
            // Print the types verbosely only if they would otherwise print the same.
            FoundRequired pair = FoundRequired.of(exprType, castType);
            checker.reportWarning(typeCastTree, "cast.unsafe", pair.found, pair.required);
        }
    }

    /**
     * Returns true if {@code typeCastTree} casts a primitive value to a reference type and the cast
     * is safe for the boxed value. Such a cast boxes the value (JLS 5.5): the CFG translates it to
     * a synthetic {@code valueOf} call, the operand of the cast's {@code TypeCastNode}, and the
     * cast can take its qualifiers from that call's result, which may differ from the primitive's.
     *
     * @param typeCastTree a type cast
     * @param castType the annotated type of the cast
     * @param exprType the annotated type of the cast expression
     * @return true if the cast boxes a primitive value and is safe for the boxed value
     */
    private boolean isBoxingCastSafeForBoxedValue(
            TypeCastTree typeCastTree, AnnotatedTypeMirror castType, AnnotatedTypeMirror exprType) {
        if (!exprType.getKind().isPrimitive() || castType.getKind().isPrimitive()) {
            return false;
        }
        TypeCastNode castNode =
                atypeFactory.getFirstNodeOfKindForTree(typeCastTree, TypeCastNode.class);
        if (castNode == null) {
            return false;
        }
        AnnotatedTypeMirror boxedType =
                atypeFactory.getAnnotatedType(castNode.getOperand().getTree());
        return isTypeCastSafe(castType, boxedType);
    }

    /**
     * Returns true if the cast is safe.
     *
     * <p>Only primary qualifiers are checked unless the command line option "checkCastElementType"
     * is supplied.
     *
     * @param castType annotated type of the cast
     * @param exprType annotated type of the casted expression
     * @return true if the type cast is safe, false otherwise
     */
    protected boolean isTypeCastSafe(AnnotatedTypeMirror castType, AnnotatedTypeMirror exprType) {
        TypeKind castTypeKind = castType.getKind();
        if (castTypeKind == TypeKind.DECLARED) {
            // Don't issue an error if the annotations are equivalent to the qualifier upper bound
            // of the type.
            AnnotatedDeclaredType castDeclared = (AnnotatedDeclaredType) castType;
            AnnotationMirrorSet bounds =
                    atypeFactory.getTypeDeclarationBounds(castDeclared.getUnderlyingType());

            if (AnnotationUtils.areSame(castDeclared.getAnnotations(), bounds)) {
                return true;
            }
        }

        AnnotationMirrorSet castAnnos;
        AnnotatedTypeMirror newCastType;
        TypeMirror newCastTM;
        if (!checkCastElementType
                || (castTypeKind.isPrimitive() && exprType.getKind().isPrimitive())) {
            // Either the checkCastElementType option wasn't specified, or the cast is between two
            // primitive types, which have neither type arguments nor array elements to check.  A
            // primitive conversion is handled by the getWidenedType call below; the element-type
            // checks would instead treat it as a reference upcast or downcast, because a widening
            // primitive conversion is a subtype relationship for javax.lang.model.util.Types.
            // Only check effective annotations.
            castAnnos = castType.getEffectiveAnnotations();
            newCastType = castType;
            newCastTM = newCastType.getUnderlyingType();
        } else {
            if (castTypeKind == TypeKind.TYPEVAR) {
                newCastType = ((AnnotatedTypeVariable) castType).getUpperBound();
            } else {
                newCastType = castType;
            }
            newCastTM = newCastType.getUnderlyingType();
            AnnotatedTypeMirror newExprType;
            if (exprType.getKind() == TypeKind.TYPEVAR) {
                newExprType = ((AnnotatedTypeVariable) exprType).getUpperBound();
            } else {
                newExprType = exprType;
            }
            TypeMirror newExprTM = newExprType.getUnderlyingType();

            // Whether the cast is an upcast, whose type arguments the type hierarchy checked in
            // full below.
            boolean isUpcast = false;
            // TypeHierarchy#isSubtype may only be called if the underlying Java type of its first
            // argument is a subtype of the underlying Java type of its second argument.  That
            // holds for an upcast, but not for a downcast such as "(ArrayList<String>) list", nor
            // for a cross-cast between unrelated types such as two interfaces.
            try {
                if (TypesUtils.isErasedSubtype(newExprTM, newCastTM, types)) {
                    if (!typeHierarchy.isSubtype(newExprType, newCastType)) {
                        return false;
                    }
                    isUpcast = true;
                } else if (TypesUtils.isErasedSubtype(newCastTM, newExprTM, types)) {
                    // This is a downcast.  View the cast type as the expression's type; this
                    // substitutes the cast type's type arguments into the expression's type.
                    // Compare that with the expression's type, which checks the type arguments
                    // that the two types have in common.  (A downcast guarantees nothing about
                    // type arguments that only the cast type has; the check of the number of type
                    // arguments below warns about those.)
                    AnnotatedTypeMirror castTypeAsExprType =
                            AnnotatedTypes.asSuper(atypeFactory, newCastType, newExprType);
                    if (!typeHierarchy.isSubtype(newExprType, castTypeAsExprType)) {
                        return false;
                    }
                } else if (newCastType.getKind() == TypeKind.DECLARED
                        && newExprType.getKind() == TypeKind.DECLARED
                        && !((AnnotatedDeclaredType) newCastType).isUnderlyingTypeRaw()
                        && !((AnnotatedDeclaredType) newCastType).getTypeArguments().isEmpty()) {
                    // The Java types are unrelated, as in a cast between two interfaces.  The
                    // expression's type says nothing about the cast type's type arguments, so
                    // warn, as is done below for a cast to a type with a different number of type
                    // arguments.
                    return false;
                }
            } catch (BugInCF e) {
                // A cast may relate types that the type hierarchy cannot compare, even when their
                // erasures are in a subtype relationship.  For example, for the cast
                // "(List<Number>) list" where list has type "List<T>", the type hierarchy compares
                // the type arguments Number and T, and StructuralEqualityComparer has no case for
                // a declared type and a type variable.  Report the cast as not statically
                // verifiable rather than aborting the compilation.  DefaultTypeHierarchy#isSubtype
                // clears its visit histories in a finally block, so a thrown exception leaves no
                // stale state behind.
                return false;
            }
            if (newCastType.getKind() == TypeKind.ARRAY
                    && newExprType.getKind() != TypeKind.ARRAY) {
                if (newExprType.getKind() != TypeKind.NULL) {
                    // Always warn if the cast contains an array, but the expression
                    // doesn't, as in "(Object[]) o" where o is of type Object.  The null literal
                    // is an exception: it has no elements, so there is nothing to check, and the
                    // cast cannot fail at run time.
                    return false;
                }
            } else if (newCastType.getKind() == TypeKind.ARRAY
                    && newExprType.getKind() == TypeKind.ARRAY) {
                // When -AcheckCastElementType is enabled, array components must be invariant,
                // because arrays are mutable and component qualifiers are not reified at run
                // time, so a cast cannot check them and two differently-qualified references can
                // alias one array.  This is the same rule DefaultTypeHierarchy#visitArray_Array
                // applies under -AinvariantArrays, but it cannot be delegated to the type
                // hierarchy here.  That method's equality test, areEqualInHierarchy, is protected
                // and depends on the visitor's currentTop, so it is not reachable through the
                // TypeHierarchy interface, and the interface's isSubtype may only be called when
                // the underlying Java types are already in a subtype relationship -- which two
                // array components in a cast need not be, as in "(String[]) objectArray".  What
                // the interface does offer for unrelated types is isSubtypeShallowEffective, so
                // compare the components with it in both directions, one dimension at a time.
                // Being shallow costs nothing here: a component that is itself structured, such
                // as the type argument in "List<@Nullable String>[]", is already checked by the
                // isSubtype call above, which the erased types of an array cast always reach.
                AnnotatedTypeMirror castCurr = newCastType;
                AnnotatedTypeMirror exprCurr = newExprType;
                while (castCurr.getKind() == TypeKind.ARRAY
                        && exprCurr.getKind() == TypeKind.ARRAY) {
                    castCurr = ((AnnotatedArrayType) castCurr).getComponentType();
                    exprCurr = ((AnnotatedArrayType) exprCurr).getComponentType();
                    if (!typeHierarchy.isSubtypeShallowEffective(castCurr, exprCurr)
                            || !typeHierarchy.isSubtypeShallowEffective(exprCurr, castCurr)) {
                        return false;
                    }
                }
                // Casting to more dimensions than the expression has, as in "(Object[][]) objArr",
                // reaches an array component on the cast side whose qualifiers nothing on the
                // expression side constrains, so reject it.  The opposite, casting away a
                // dimension as in "(Object[]) objArrArr", is not rejected: every component
                // compared above matched, and what remains is a Java typing question that the
                // run time enforces with ArrayStoreException, not a qualifier question.
                if (castCurr.getKind() == TypeKind.ARRAY && exprCurr.getKind() != TypeKind.ARRAY) {
                    return false;
                }
            } else if (newCastType.getKind() == TypeKind.DECLARED
                    && newExprType.getKind() == TypeKind.DECLARED) {
                int castSize = ((AnnotatedDeclaredType) newCastType).getTypeArguments().size();
                int exprSize = ((AnnotatedDeclaredType) newExprType).getTypeArguments().size();

                if (castSize != exprSize && !isUpcast) {
                    // Warn if the cast and expression contain a different number of type
                    // arguments, e.g. to catch a cast from "Object" to "List<@NonNull Object>".
                    // A downcast or a cross-cast guarantees nothing about type arguments that
                    // only the cast type has.  For an upcast, the type hierarchy above viewed the
                    // expression's type as the cast type's class and compared all of the type
                    // arguments, so a different number of them is not by itself a problem, as in
                    // "(Iterable<String>) list" where list has a type that extends
                    // ArrayList<String> and declares no type parameter of its own.
                    // TODO: the same number of arguments actually doesn't guarantee anything.
                    return false;
                }
            } else if (castTypeKind == TypeKind.TYPEVAR && exprType.getKind() == TypeKind.TYPEVAR) {
                // If both the cast type and the casted expression are type variables, then check
                // the bounds.
                AnnotationMirrorSet lowerBoundAnnotationsCast =
                        AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, castType);
                AnnotationMirrorSet lowerBoundAnnotationsExpr =
                        AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, exprType);
                return qualHierarchy.isSubtypeShallow(
                                lowerBoundAnnotationsExpr,
                                newExprTM,
                                lowerBoundAnnotationsCast,
                                newCastTM)
                        && typeHierarchy.isSubtypeShallowEffective(exprType, castType);
            }
            if (castTypeKind == TypeKind.TYPEVAR) {
                // If the cast type is a type var, but the expression is not, then check that the
                // type of the expression is a subtype of the lower bound.
                castAnnos =
                        AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, castType);
            } else {
                castAnnos = castType.getAnnotations();
            }
        }

        AnnotatedTypeMirror exprTypeWidened = atypeFactory.getWidenedType(exprType, castType);
        return qualHierarchy.isSubtypeShallow(
                exprTypeWidened.getEffectiveAnnotations(),
                exprTypeWidened.getUnderlyingType(),
                castAnnos,
                newCastTM);
    }

    /**
     * Returns true if it is legal to cast the {@code exprType} to {@code castType}, a type with a
     * qualifier parameter.
     *
     * <p>If {@code exprType} has qualifier parameter, the cast is legal if the qualifiers are
     * invariant. Otherwise, the cast is legal is if the qualifier on both types is bottom.
     *
     * @param castType a type with a qualifier parameter
     * @param exprType type of the expressions that is cast which may or may not have a qualifier
     *     parameter
     * @param top the top qualifier of the hierarchy to check
     * @return true if casting the {@code exprType} to {@code castType}, a type with a qualifier
     *     parameter, is legal
     */
    private boolean isTypeCastSafeInvariant(
            AnnotatedTypeMirror castType, AnnotatedTypeMirror exprType, AnnotationMirror top) {
        if (!isTypeCastSafe(castType, exprType)) {
            return false;
        }

        if (atypeFactory.hasQualifierParameterInHierarchy(exprType, top)) {
            // The isTypeCastSafe call above checked that the exprType is a subtype of castType,
            // so just check the reverse to check that the qualifiers are equivalent.
            return typeHierarchy.isSubtypeShallowEffective(castType, exprType, top);
        }
        AnnotationMirror castTypeAnno = castType.getEffectiveAnnotationInHierarchy(top);
        AnnotationMirror exprTypeAnno = exprType.getEffectiveAnnotationInHierarchy(top);
        // Otherwise the cast is unsafe, unless the qualifiers on both cast and expr are bottom.
        AnnotationMirror bottom = qualHierarchy.getBottomAnnotation(top);
        return AnnotationUtils.areSame(castTypeAnno, bottom)
                && AnnotationUtils.areSame(exprTypeAnno, bottom);
    }

    @Override
    public Void visitTypeCast(TypeCastTree tree, Void p) {
        // validate "tree" instead of "tree.getType()" to prevent duplicate errors.
        boolean valid = validateTypeOf(tree) && validateTypeOf(tree.getExpression());
        if (valid) {
            checkTypecastSafety(tree);
            checkTypecastRedundancy(tree);
        }
        AnnotatedTypeMirror type = atypeFactory.getAnnotatedType(tree);

        if (atypeFactory.getDependentTypesHelper().hasDependentAnnotations()) {
            atypeFactory
                    .getDependentTypesHelper()
                    .checkTypeForErrorExpressions(type, tree.getType());
        }

        if (tree.getType() instanceof IntersectionTypeTree) {
            AnnotatedIntersectionType intersection = (AnnotatedIntersectionType) type;
            checkExplicitAnnotationsOnIntersectionBounds(
                    intersection, ((IntersectionTypeTree) tree.getType()).getBounds());
        }
        return super.visitTypeCast(tree, p);
    }

    @Override
    public Void visitInstanceOf(InstanceOfTree tree, Void p) {
        if (!lintInstanceofUnsafeEnabled) {
            return super.visitInstanceOf(tree, p);
        }
        // The "reference type" is the type after "instanceof".
        Tree patternTree = InstanceOfUtils.getPattern(tree);
        if (patternTree != null) {
            if (TreeUtils.isBindingPatternTree(patternTree)) {
                VariableTree variableTree = BindingPatternUtils.getVariable(patternTree);
                validateTypeOf(variableTree);
                if (variableTree.getModifiers() != null) {
                    AnnotatedTypeMirror variableType = atypeFactory.getAnnotatedType(variableTree);
                    AnnotatedTypeMirror expType =
                            atypeFactory.getAnnotatedType(tree.getExpression());
                    if (!isInstanceOfPatternSafe(variableType, expType)) {
                        checker.reportWarning(
                                tree, "instanceof.pattern.unsafe", expType, variableTree);
                    }
                }
            } else {
                // TODO: implement deconstructed patterns.
            }
        } else {
            Tree refTypeTree = tree.getType();
            validateTypeOf(refTypeTree);
            if (TreeUtils.getOutermostAnnotatedTypeTree(refTypeTree) != null) {
                AnnotatedTypeMirror refType = atypeFactory.getAnnotatedType(refTypeTree);
                AnnotatedTypeMirror expType = atypeFactory.getAnnotatedType(tree.getExpression());
                if (typeHierarchy.isSubtype(refType, expType)
                        && !refType.getAnnotations().equals(expType.getAnnotations())) {
                    checker.reportWarning(tree, "instanceof.unsafe", expType, refType);
                }
            }
        }

        return super.visitInstanceOf(tree, p);
    }

    /**
     * Returns true if the instanceof binding pattern is safe.
     *
     * @param variableType annotated type of the pattern variable
     * @param expType annotated type of the expression being tested
     * @return true if the pattern is safe, false otherwise
     */
    protected boolean isInstanceOfPatternSafe(
            AnnotatedTypeMirror variableType, AnnotatedTypeMirror expType) {
        return isTypeCastSafe(variableType, expType);
    }

    /**
     * Checks the type of the exception parameter. Subclasses should override {@link
     * #checkExceptionParameter} rather than this method to change the behavior of this check.
     */
    @Override
    public Void visitCatch(CatchTree tree, Void p) {
        checkExceptionParameter(tree);
        return super.visitCatch(tree, p);
    }

    /**
     * Checks the type of a thrown exception. Subclasses should override
     * checkThrownExpression(ThrowTree tree) rather than this method to change the behavior of this
     * check.
     */
    @Override
    public Void visitThrow(ThrowTree tree, Void p) {
        // boilerplate
        long startMillis = System.currentTimeMillis();
        Tree startSlowTypeCheckingTree = slowTypecheckingTree;

        checkThrownExpression(tree);
        Void result = super.visitThrow(tree, p);

        checkSlowTypechecking(tree, startSlowTypeCheckingTree, startMillis);

        return result;
    }

    /**
     * Rather than overriding this method, clients should often override {@link
     * #visitAnnotatedType(List,Tree)}. That method also handles the case of annotations at the
     * beginning of a variable or method declaration. javac parses all those annotations as being on
     * the variable or method declaration, even though the ones that are type annotations logically
     * belong to the variable type or method return type.
     */
    @Override
    public Void visitAnnotatedType(AnnotatedTypeTree tree, Void p) {
        visitAnnotatedType(null, tree);
        return super.visitAnnotatedType(tree, p);
    }

    /**
     * Checks an annotated type. Invoked by {@link #visitAnnotatedType(AnnotatedTypeTree, Void)},
     * {@link #visitVariable}, and {@link #visitMethod}. Exists to prevent code duplication among
     * the three. Checking in {@code visitVariable} and {@code visitMethod} is needed because there
     * isn't an AnnotatedTypeTree within a variable declaration or for a method return type -- all
     * the annotations are attached to the VariableTree or MethodTree, respectively.
     *
     * @param annoTrees annotations written before a variable/method declaration, if this type is
     *     from one; null otherwise. This might contain type annotations that the Java parser
     *     attached to the declaration rather than to the type.
     * @param typeTree the type that any type annotations in annoTrees apply to
     */
    public void visitAnnotatedType(
            @Nullable List<? extends AnnotationTree> annoTrees, Tree typeTree) {
        warnAboutIrrelevantJavaTypes(annoTrees, typeTree);
    }

    /**
     * Warns if a type annotation is written on a Java type that is not listed in
     * the @RelevantJavaTypes annotation.
     *
     * @param annoTrees annotations written before a variable/method declaration, if this type is
     *     from one; null otherwise. This might contain type annotations that the Java parser
     *     attached to the declaration rather than to the type.
     * @param typeTree the type that any type annotations in annoTrees apply to
     */
    public void warnAboutIrrelevantJavaTypes(
            @Nullable List<? extends AnnotationTree> annoTrees, Tree typeTree) {
        if (!shouldWarnAboutIrrelevantJavaTypes()) {
            return;
        }

        Tree t = typeTree;
        while (true) {
            switch (t.getKind()) {

                // Recurse for compound types whose top level is not at the far left.
                case ARRAY_TYPE:
                    t = ((ArrayTypeTree) t).getType();
                    continue;
                case MEMBER_SELECT:
                    t = ((MemberSelectTree) t).getExpression();
                    continue;
                case PARAMETERIZED_TYPE:
                    t = ((ParameterizedTypeTree) t).getType();
                    continue;

                // Base cases
                case PRIMITIVE_TYPE:
                case IDENTIFIER:
                    maybeReportAnnoOnIrrelevant(t, TreeUtils.typeOf(t), annoTrees);
                    return;
                case ANNOTATED_TYPE:
                    AnnotatedTypeTree at = (AnnotatedTypeTree) t;
                    ExpressionTree underlying = at.getUnderlyingType();
                    maybeReportAnnoOnIrrelevant(
                            t, TreeUtils.typeOf(underlying), at.getAnnotations());
                    return;

                default:
                    return;
            }
        }
    }

    /**
     * If the given Java basetype is not relevant, report an "anno.on.irrelevant" if it is
     * annotated. This method does not necessarily issue an error, but it might.
     *
     * @param errorLocation where to report the error
     * @param type the Java basetype
     * @param annos the annotation on the type
     */
    private void maybeReportAnnoOnIrrelevant(
            Tree errorLocation, TypeMirror type, List<? extends AnnotationTree> annos) {
        // Most trees carry no explicit annotations; skip before allocating the supportedAnnoTrees
        // result list.
        if (annos == null || annos.isEmpty()) {
            return;
        }
        List<AnnotationTree> supportedAnnoTrees = supportedAnnoTrees(annos);
        if (!supportedAnnoTrees.isEmpty() && !atypeFactory.isRelevant(type)) {
            String extraInfo = atypeFactory.irrelevantExtraMessage();
            checker.reportError(errorLocation, "anno.on.irrelevant", annos, type, extraInfo);
        }
    }

    /**
     * Returns true if the checker should issue warnings about irrelevant java types.
     *
     * @return true if the checker should issue warnings about irrelevant java types
     */
    protected boolean shouldWarnAboutIrrelevantJavaTypes() {
        return atypeFactory.relevantJavaTypes != null;
    }

    /**
     * Returns a new list containing only the supported annotations from its argument -- that is,
     * those that are part of the current type system, directly or via an alias.
     *
     * <p>This method ignores aliases of supported annotations that are declaration annotations,
     * because they may apply to inner types.
     *
     * @param annoTrees annotation trees
     * @return a new list containing only the supported annotations from its argument
     */
    private List<AnnotationTree> supportedAnnoTrees(List<? extends AnnotationTree> annoTrees) {
        List<AnnotationTree> result = new ArrayList<>(1);
        for (AnnotationTree at : annoTrees) {
            AnnotationMirror anno = TreeUtils.annotationFromAnnotationTree(at);
            if (AnnotationUtils.isTypeUseAnnotation(anno)
                    && atypeFactory.isSupportedQualifierOrAlias(anno)) {
                result.add(at);
            }
        }
        return result;
    }

    // **********************************************************************
    // Helper methods to provide a single overriding point
    // **********************************************************************

    /**
     * Cache to avoid calling {@link #getExceptionParameterLowerBoundAnnotations} more than once.
     */
    private @MonotonicNonNull AnnotationMirrorSet getExceptionParameterLowerBoundAnnotationsCache;

    /**
     * Returns a set of AnnotationMirrors that is a lower bound for exception parameters. The same
     * as {@link #getExceptionParameterLowerBoundAnnotations}, but uses a cache.
     *
     * @return a set of AnnotationMirrors that is a lower bound for exception parameters
     */
    private AnnotationMirrorSet getExceptionParameterLowerBoundAnnotationsCached() {
        if (getExceptionParameterLowerBoundAnnotationsCache == null) {
            getExceptionParameterLowerBoundAnnotationsCache =
                    getExceptionParameterLowerBoundAnnotations();
        }
        return getExceptionParameterLowerBoundAnnotationsCache;
    }

    /** Cache to avoid calling {@link #getThrowUpperBoundAnnotations} more than once. */
    private @MonotonicNonNull AnnotationMirrorSet getThrowUpperBoundAnnotationsCache;

    /**
     * Returns a set of AnnotationMirrors that is an upper bound for thrown expressions. The same as
     * {@link #getThrowUpperBoundAnnotations}, but uses a cache.
     *
     * @return a set of AnnotationMirrors that is an upper bound for thrown expressions
     */
    private AnnotationMirrorSet getThrowUpperBoundAnnotationsCached() {
        if (getThrowUpperBoundAnnotationsCache == null) {
            getThrowUpperBoundAnnotationsCache = getThrowUpperBoundAnnotations();
        }
        return getThrowUpperBoundAnnotationsCache;
    }

    /**
     * Issue error if the exception parameter is not a supertype of the annotation specified by
     * {@link #getExceptionParameterLowerBoundAnnotations()}, which is top by default.
     *
     * <p>Subclasses may override this method to change the behavior of this check. Subclasses
     * wishing to enforce that exception parameter be annotated with other annotations can just
     * override {@link #getExceptionParameterLowerBoundAnnotations()}.
     *
     * @param tree a CatchTree to check
     */
    protected void checkExceptionParameter(CatchTree tree) {
        AnnotationMirrorSet requiredAnnotations =
                getExceptionParameterLowerBoundAnnotationsCached();
        VariableTree excParamTree = tree.getParameter();
        AnnotatedTypeMirror excParamType = atypeFactory.getAnnotatedType(excParamTree);

        for (AnnotationMirror required : requiredAnnotations) {
            AnnotationMirror found = excParamType.getAnnotationInHierarchy(required);
            assert found != null;
            if (!typeHierarchy.isSubtypeShallowEffective(required, excParamType)) {
                checker.reportError(excParamTree, "exception.parameter.invalid", found, required);
            } else if (excParamType.getKind() == TypeKind.UNION) {
                // The alternatives of a union type with an invalid annotation have it, too.
                AnnotatedUnionType aut = (AnnotatedUnionType) excParamType;
                for (AnnotatedTypeMirror alternativeType : aut.getAlternatives()) {
                    if (!typeHierarchy.isSubtypeShallowEffective(required, alternativeType)) {
                        AnnotationMirror alternativeAnno =
                                alternativeType.getAnnotationInHierarchy(required);
                        checker.reportError(
                                excParamTree,
                                "exception.parameter.invalid",
                                alternativeAnno,
                                required);
                    }
                }
            }
        }
    }

    /**
     * Returns a set of AnnotationMirrors that is a lower bound for exception parameters. If a user
     * writes a more specific (lower) annotation than this on an exception parameter, the Checker
     * Framework issues a warning indicating that the written annotation cannot be verified.
     *
     * <p>This implementation returns top; subclasses can change this behavior.
     *
     * @return set of annotation mirrors, one per hierarchy, that form a lower bound of annotations
     *     that can be written on an exception parameter
     */
    protected AnnotationMirrorSet getExceptionParameterLowerBoundAnnotations() {
        return qualHierarchy.getTopAnnotations();
    }

    /**
     * Checks the type of the thrown expression.
     *
     * <p>By default, this method checks that the thrown expression is a subtype of top.
     *
     * <p>Issue error if the thrown expression is not a sub type of the annotation given by {@link
     * #getThrowUpperBoundAnnotations()}, the same as {@link
     * #getExceptionParameterLowerBoundAnnotations()} by default.
     *
     * <p>Subclasses may override this method to change the behavior of this check. Subclasses
     * wishing to enforce that the thrown expression be a subtype of a type besides {@link
     * #getExceptionParameterLowerBoundAnnotations}, should override {@link
     * #getThrowUpperBoundAnnotations()}.
     *
     * @param tree a ThrowTree to check
     */
    protected void checkThrownExpression(ThrowTree tree) {
        AnnotatedTypeMirror throwType = atypeFactory.getAnnotatedType(tree.getExpression());
        TypeMirror throwTM = throwType.getUnderlyingType();
        Set<? extends AnnotationMirror> required = getThrowUpperBoundAnnotationsCached();
        switch (throwType.getKind()) {
            case NULL:
            case DECLARED:
            case TYPEVAR:
            case WILDCARD:
                if (!typeHierarchy.isSubtypeShallowEffective(throwType, required)) {
                    AnnotationMirrorSet found = throwType.getEffectiveAnnotations();
                    checker.reportError(
                            tree.getExpression(), "throw.type.invalid", found, required);
                }
                break;

            case UNION:
                AnnotatedUnionType unionType = (AnnotatedUnionType) throwType;
                AnnotationMirrorSet foundPrimary = unionType.getAnnotations();
                if (!qualHierarchy.isSubtypeShallow(foundPrimary, required, throwTM)) {
                    checker.reportError(
                            tree.getExpression(), "throw.type.invalid", foundPrimary, required);
                    // The alternatives of a union type with an invalid annotation have it, too.
                    break;
                }
                for (AnnotatedTypeMirror altern : unionType.getAlternatives()) {
                    TypeMirror alternTM = altern.getUnderlyingType();
                    if (!qualHierarchy.isSubtypeShallow(
                            altern.getAnnotations(), required, alternTM)) {
                        checker.reportError(
                                tree.getExpression(),
                                "throw.type.invalid",
                                altern.getAnnotations(),
                                required);
                    }
                }
                break;
            default:
                throw new BugInCF("Unexpected throw expression type: " + throwType.getKind());
        }
    }

    /**
     * Returns a set of AnnotationMirrors that is an upper bound for thrown exceptions.
     *
     * <p>Note: by default this method returns {@code getExceptionParameterLowerBoundAnnotations()},
     * so that the same bound is enforced.
     *
     * <p>(Default is top.)
     *
     * @return set of annotation mirrors, one per hierarchy, that form an upper bound of thrown
     *     expressions
     */
    protected AnnotationMirrorSet getThrowUpperBoundAnnotations() {
        return getExceptionParameterLowerBoundAnnotations();
    }

    /**
     * Checks the validity of an assignment (or pseudo-assignment) from a value to a variable and
     * emits an error message (through the compiler's messaging interface) if it is not valid.
     *
     * @param varTree the AST node for the lvalue (usually a variable)
     * @param valueExpTree the AST node for the rvalue (the new value)
     * @param errorKey the error message key to use if the check fails
     * @param extraArgs arguments to the error message key, before "found" and "expected" types
     * @return true if the check succeeds, false if an error message was issued
     */
    protected boolean commonAssignmentCheck(
            Tree varTree,
            ExpressionTree valueExpTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        // Check each result expression of a conditional or switch expression, so that an error
        // is reported at the result expression that is not compatible with the variable.
        List<ExpressionTree> results = TreeUtils.getResultExpressions(valueExpTree);
        if (!results.isEmpty()) {
            boolean success = true;
            for (ExpressionTree result : results) {
                success &= commonAssignmentCheck(varTree, result, errorKey, extraArgs);
            }
            return success;
        }

        AnnotatedTypeMirror varType = atypeFactory.getAnnotatedTypeLhs(varTree);
        assert varType != null : "no variable found for tree: " + varTree;

        if (!validateType(varTree, varType)) {
            if (showchecks) {
                System.out.printf(
                        "%s %s (at %s): actual tree = %s %s%n   expected: %s %s%n",
                        this.getClass().getSimpleName(),
                        "skipping test whether actual is a subtype of expected"
                                + " because validateType() returned false",
                        fileAndLineNumber(valueExpTree),
                        valueExpTree.getKind(),
                        valueExpTree,
                        varType.getKind(),
                        varType.toString());
            }
            return true;
        }

        return commonAssignmentCheck(varType, valueExpTree, errorKey, extraArgs);
    }

    /**
     * Returns true if {@code tree} is a lambda expression or a method reference, or a conditional
     * or switch expression with such a result expression, possibly nested in parentheses or in
     * another conditional or switch expression.
     *
     * @param tree an expression
     * @return true if {@code tree} is or has a lambda expression or method reference result
     */
    private static boolean hasFunctionalResult(ExpressionTree tree) {
        tree = TreeUtils.withoutParens(tree);
        if (tree instanceof LambdaExpressionTree || tree instanceof MemberReferenceTree) {
            return true;
        }
        for (ExpressionTree result : TreeUtils.getResultExpressions(tree)) {
            if (hasFunctionalResult(result)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks the validity of an assignment (or pseudo-assignment) from a value to a variable and
     * emits an error message (through the compiler's messaging interface) if it is not valid.
     *
     * @param varType the annotated type for the lvalue (usually a variable)
     * @param valueExpTree the AST node for the rvalue (the new value)
     * @param errorKey the error message key to use if the check fails
     * @param extraArgs arguments to the error message key, before "found" and "expected" types
     * @return true if the check succeeds, false if an error message was issued
     */
    protected boolean commonAssignmentCheck(
            AnnotatedTypeMirror varType,
            ExpressionTree valueExpTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        // A poly conditional or switch expression is compatible with its target type if each of
        // its result expressions is (JLS 15.25.3, 15.28.1). Its own type, the least upper bound of
        // the types of its result expressions, is not meaningful for a lambda expression or a
        // method reference result, whose type is the target type. If its type is a captured type
        // variable, such as for two String result expressions passed to a List<? super String>,
        // the least upper bound is the captured type variable, which loses that the result
        // expressions are Strings: a qualifier on a String may be irrelevant to the checker, but
        // not one on a captured type variable, which may stand for any supertype of String.
        // Likewise, a conditional expression whose type is a union type loses the qualifiers on the
        // type arguments of the supertypes of its operands. For a switch expression,
        // visitSwitchExpression17 compares each result expression with that union type.
        ExpressionTree withoutParens = TreeUtils.withoutParens(valueExpTree);
        List<ExpressionTree> results = TreeUtils.getResultExpressions(withoutParens);
        if (!results.isEmpty()
                && TreeUtils.isPolyExpression(withoutParens)
                && ((withoutParens instanceof ConditionalExpressionTree
                                && TreeUtils.typeOf(withoutParens).getKind() == TypeKind.UNION)
                        || TypesUtils.isCapturedTypeVariable(TreeUtils.typeOf(withoutParens))
                        || results.stream().anyMatch(BaseTypeVisitor::hasFunctionalResult))) {
            boolean success = true;
            for (ExpressionTree result : results) {
                success &= commonAssignmentCheck(varType, result, errorKey, extraArgs);
            }
            return success;
        }
        if (shouldSkipUses(valueExpTree)) {
            if (showchecks) {
                System.out.printf(
                        "%s %s (at %s): actual tree = %s %s%n   expected: %s %s%n",
                        this.getClass().getSimpleName(),
                        "skipping test whether actual is a subtype of expected"
                                + " because shouldSkipUses() returned true",
                        fileAndLineNumber(valueExpTree),
                        valueExpTree.getKind(),
                        valueExpTree,
                        varType.getKind(),
                        varType.toString());
            }
            return true;
        }
        if (withoutParens instanceof MemberReferenceTree
                || withoutParens instanceof LambdaExpressionTree) {
            // Member references and lambda expressions are type checked separately
            // and do not need to be checked again as arguments.
            if (showchecks) {
                System.out.printf(
                        "%s %s (at %s): actual tree = %s %s%n   expected: %s %s%n",
                        this.getClass().getSimpleName(),
                        "skipping test whether actual is a subtype of expected"
                                + " because member reference and lambda expression are type-checked separately",
                        fileAndLineNumber(valueExpTree),
                        valueExpTree.getKind(),
                        valueExpTree,
                        varType.getKind(),
                        varType.toString());
            }
            return true;
        }
        boolean result = true;
        if (varType.getKind() == TypeKind.ARRAY
                && valueExpTree instanceof NewArrayTree
                && ((NewArrayTree) valueExpTree).getType() == null) {
            AnnotatedTypeMirror compType = ((AnnotatedArrayType) varType).getComponentType();
            NewArrayTree arrayTree = (NewArrayTree) valueExpTree;
            assert arrayTree.getInitializers() != null
                    : "array initializers are not expected to be null in: " + valueExpTree;
            result = checkArrayInitialization(compType, arrayTree.getInitializers()) && result;
        }
        if (!validateTypeOf(valueExpTree)) {
            if (showchecks) {
                System.out.printf(
                        "%s %s (at %s): actual tree = %s %s%n   expected: %s %s%n",
                        this.getClass().getSimpleName(),
                        "skipping test whether actual is a subtype of expected"
                                + " because validateTypeOf() returned false",
                        fileAndLineNumber(valueExpTree),
                        valueExpTree.getKind(),
                        valueExpTree,
                        varType.getKind(),
                        varType.toString());
            }
            return result;
        }
        AnnotatedTypeMirror valueType = atypeFactory.getAnnotatedType(valueExpTree);
        assert valueType != null : "null type for expression: " + valueExpTree;
        result =
                commonAssignmentCheck(varType, valueType, valueExpTree, errorKey, extraArgs)
                        && result;
        return result;
    }

    /**
     * Checks the validity of an assignment (or pseudo-assignment) from a value to a variable and
     * emits an error message (through the compiler's messaging interface) if it is not valid.
     *
     * @param varType the annotated type of the variable
     * @param valueType the annotated type of the value
     * @param valueExpTree the location to use when reporting the error message
     * @param errorKey the error message key to use if the check fails
     * @param extraArgs arguments to the error message key, before "found" and "expected" types
     * @return true if the check succeeds, false if an error message was issued
     */
    protected boolean commonAssignmentCheck(
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueExpTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {

        commonAssignmentCheckStartDiagnostic(varType, valueType, valueExpTree);

        AnnotatedTypeMirror widenedValueType = atypeFactory.getWidenedType(valueType, varType);
        @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
        boolean isValueOfVarType = valueExpTree == valueOfVarType;
        boolean result =
                isValueOfVarType
                        ? typeHierarchy.isSubtypeShallowEffective(widenedValueType, varType)
                        : typeHierarchy.isSubtype(widenedValueType, varType);

        // TODO: integrate with subtype test.
        if (result) {
            for (Class<? extends Annotation> mono :
                    atypeFactory.getSupportedMonotonicTypeQualifiers()) {
                if (valueType.hasAnnotation(mono) && varType.hasAnnotation(mono)) {
                    checker.reportError(
                            valueExpTree,
                            "monotonic.type.incompatible",
                            mono.getSimpleName(),
                            mono.getSimpleName(),
                            valueType.toString());
                    result = false;
                }
            }
        } else {
            // `result` is false.
            // Use an error key only if it's overridden by a checker.
            reportCommonAssignmentError(
                    varType, widenedValueType, valueExpTree, errorKey, extraArgs);
        }

        commonAssignmentCheckEndDiagnostic(result, null, varType, valueType, valueExpTree);

        return result;
    }

    /**
     * Report a common assignment error. Allows checkers to change how the message is output.
     *
     * @param varType the annotated type of the variable
     * @param valueType the annotated type of the value
     * @param valueTree the location to use when reporting the error message
     * @param errorKey the error message key to use if the check fails
     * @param extraArgs arguments to the error message key, before "found" and "expected" types
     */
    protected void reportCommonAssignmentError(
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        FoundRequired pair = FoundRequired.of(valueType, varType);
        Object[] args = ArraysPlume.concatenate(extraArgs, pair.found, pair.required);
        Object @Nullable [] noteArgs = typeVariableUseNoteArgs(varType, valueType);
        if (noteArgs == null) {
            checker.reportError(valueTree, errorKey, args);
        } else {
            checker.report(
                    valueTree,
                    DiagMessage.error(errorKey, args).withNote("type.variable.use.note", noteArgs));
        }
    }

    /**
     * Returns the arguments of the note {@code type.variable.use.note} that explains an error for a
     * value of type {@code valueType} that is not compatible with an unqualified use of a type
     * variable, {@code varType}, or null if there is no such explanation. The value is a use of the
     * same type variable with a qualifier, as in a {@code @Nullable T} for a {@code T}, or {@code
     * null}. Either has its qualifier for every type argument, whereas the unqualified use has the
     * qualifier of its type argument.
     *
     * @param varType the type of the variable
     * @param valueType the type of the value
     * @return the arguments of the note: the value, its qualifiers, and the name of the type
     *     variable; or null if there is no note
     */
    private Object @Nullable [] typeVariableUseNoteArgs(
            AnnotatedTypeMirror varType, AnnotatedTypeMirror valueType) {
        if (varType.getKind() != TypeKind.TYPEVAR || !varType.getAnnotations().isEmpty()) {
            return null;
        }
        AnnotatedTypeVariable var = (AnnotatedTypeVariable) varType;
        TypeVariable typeVariable = var.getUnderlyingType();
        // A captured wildcard has no name that the user wrote, and no use that could be qualified.
        if (TypesUtils.isCapturedTypeVariable(typeVariable)) {
            return null;
        }
        boolean isNull = valueType.getKind() == TypeKind.NULL;
        if (!isNull
                && !(valueType.getKind() == TypeKind.TYPEVAR
                        && TypesUtils.areSame(
                                (TypeVariable) valueType.getUnderlyingType(), typeVariable))) {
            return null;
        }
        // The qualifiers of the value that the unqualified use does not have for every type
        // argument.
        AnnotationMirrorSet varLower =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, var);
        AnnotationMirrorSet qualifiers = new AnnotationMirrorSet();
        for (AnnotationMirror anno : valueType.getAnnotations()) {
            if (!AnnotationUtils.containsSame(varLower, anno)) {
                qualifiers.add(anno);
            }
        }
        // Print the qualifiers even if they are invisible, as @UnknownInterned in the Interning
        // Checker: the note is about them.
        String qualifierString =
                atypeFactory
                        .getAnnotationFormatter()
                        .formatAnnotationString(qualifiers, true)
                        .trim();
        if (qualifierString.isEmpty()) {
            return null;
        }
        // The simple name, as the type formatter prints it, not javac's string, which includes
        // fully qualified type annotations.
        String name = typeVariable.asElement().getSimpleName().toString();
        String value = isNull ? "null" : qualifierString + " " + name;
        return new Object[] {value, qualifierString, name};
    }

    /**
     * Prints a diagnostic about entering {@code commonAssignmentCheck()}, if the showchecks option
     * was set.
     *
     * @param varType the annotated type of the variable
     * @param valueType the annotated type of the value
     * @param valueExpTree the location to use when reporting the error message
     */
    protected final void commonAssignmentCheckStartDiagnostic(
            AnnotatedTypeMirror varType, AnnotatedTypeMirror valueType, Tree valueExpTree) {
        if (showchecks) {
            System.out.printf(
                    "%s %s (at %s): actual tree = %s %s%n     actual: %s %s%n   expected: %s %s%n",
                    this.getClass().getSimpleName(),
                    "about to test whether actual is a subtype of expected",
                    fileAndLineNumber(valueExpTree),
                    valueExpTree.getKind(),
                    valueExpTree,
                    valueType.getKind(),
                    valueType.toString(),
                    varType.getKind(),
                    varType.toString());
        }
    }

    /**
     * Prints a diagnostic about exiting {@code commonAssignmentCheck()}, if the showchecks option
     * was set.
     *
     * @param success true if the check succeeded
     * @param extraMessage information about why the result is what it is; may be null
     * @param varType the annotated type of the variable
     * @param valueType the annotated type of the value
     * @param valueExpTree the location to use when reporting the error message
     */
    protected final void commonAssignmentCheckEndDiagnostic(
            boolean success,
            @Nullable String extraMessage,
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueExpTree) {
        if (showchecks) {
            commonAssignmentCheckEndDiagnostic(
                    (success
                                    ? "success: actual is subtype of expected"
                                    : "FAILURE: actual is not subtype of expected")
                            + (extraMessage == null ? "" : " because " + extraMessage),
                    varType,
                    valueType,
                    valueExpTree);
        }
    }

    /**
     * Helper method for printing a diagnostic about exiting {@code commonAssignmentCheck()}, if the
     * showchecks option was set.
     *
     * <p>Most clients should call {@link #commonAssignmentCheckEndDiagnostic(boolean, String,
     * AnnotatedTypeMirror, AnnotatedTypeMirror, Tree)}. The purpose of this method is to permit
     * customizing the message that is printed.
     *
     * @param message the result, plus information about why the result is what it is
     * @param varType the annotated type of the variable
     * @param valueType the annotated type of the value
     * @param valueExpTree the location to use when reporting the error message
     */
    protected final void commonAssignmentCheckEndDiagnostic(
            String message,
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueExpTree) {
        if (showchecks) {
            System.out.printf(
                    " %s  (at %s): actual tree = %s %s%n     actual: %s %s%n   expected: %s %s%n",
                    message,
                    fileAndLineNumber(valueExpTree),
                    valueExpTree.getKind(),
                    valueExpTree,
                    valueType.getKind(),
                    valueType.toString(),
                    varType.getKind(),
                    varType.toString());
        }
    }

    /**
     * Returns "filename:linenumber:columnnumber" for the given tree. For brevity, the filename is
     * given as a simple name, without any directory components. If the line and column numbers are
     * unknown, they are omitted.
     *
     * @param tree a tree
     * @return the location of the given tree in source code
     */
    private String fileAndLineNumber(Tree tree) {
        StringBuilder result = new StringBuilder();
        result.append(Paths.get(root.getSourceFile().getName()).getFileName().toString());
        long valuePos = TreeUtils.getStartPosition(tree);
        LineMap lineMap = root.getLineMap();
        if (valuePos != -1 && lineMap != null) {
            result.append(":");
            result.append(lineMap.getLineNumber(valuePos));
            result.append(":");
            result.append(lineMap.getColumnNumber(valuePos));
        }
        return result.toString();
    }

    /**
     * Class that lazily creates string representations of {@link AnnotatedTypeMirror}s which are
     * only verbose if required to differentiate the two types.
     *
     * <p>The strings are evaluated lazily when {@code toString()} is called on the {@link #found}
     * or {@link #required} fields. This prevents expensive formatting operations when an error is
     * suppressed and never emitted.
     */
    protected static class FoundRequired {

        /**
         * Something with a possibly-verbose string representation: an {@link AnnotatedTypeMirror}
         * or an {@link AnnotatedTypeParameterBounds}, neither of which shares a supertype declaring
         * {@code toString(boolean)}.
         */
        private interface VerboseToString {
            /**
             * Returns this object's string representation.
             *
             * @param verbose if true, the returned representation is verbose
             * @return this object's string representation
             */
            String toString(boolean verbose);
        }

        /** Computes {@link #verbose}; null once {@link #verbose} has been computed. */
        private @Nullable BooleanSupplier verboseComputer;

        /** Whether the string representations should be verbose. */
        private boolean verbose = false;

        /**
         * Lazily computes and memoizes whether the string representations should be verbose.
         *
         * @return true if verbose toString should be used
         */
        private boolean isVerbose() {
            if (verboseComputer != null) {
                verbose = verboseComputer.getAsBoolean();
                verboseComputer = null;
            }
            return verbose;
        }

        /**
         * An object whose {@code toString()} method returns the found type's string representation.
         * Evaluated lazily to improve performance.
         */
        public final Object found;

        /**
         * An object whose {@code toString()} method returns the required type's string
         * representation. Evaluated lazily to improve performance.
         */
        public final Object required;

        /**
         * Create a FoundRequired.
         *
         * @param found the found type or bounds
         * @param required the required type or bounds
         * @param verboseComputer computes whether the two representations must be verbose to differ
         */
        private FoundRequired(
                VerboseToString found, VerboseToString required, BooleanSupplier verboseComputer) {
            this.verboseComputer = verboseComputer;
            this.found =
                    new Object() {
                        @Override
                        public String toString() {
                            return found.toString(isVerbose());
                        }
                    };
            this.required =
                    new Object() {
                        @Override
                        public String toString() {
                            return required.toString(isVerbose());
                        }
                    };
        }

        /**
         * Creates string representations of {@link AnnotatedTypeMirror}s which are only verbose if
         * required to differentiate the two types.
         *
         * @param found the found annotation
         * @param required the required annotation
         * @return a string representation of the two annotations
         */
        public static FoundRequired of(AnnotatedTypeMirror found, AnnotatedTypeMirror required) {
            return new FoundRequired(
                    found::toString, required::toString, () -> shouldPrintVerbose(found, required));
        }

        /**
         * Creates string representations of {@link AnnotatedTypeMirror} and {@link
         * AnnotatedTypeParameterBounds}s which are only verbose if required to differentiate the
         * two types.
         *
         * @param found the found annotation
         * @param required the required annotation
         * @return a string representation of the two annotations
         */
        public static FoundRequired of(
                AnnotatedTypeMirror found, AnnotatedTypeParameterBounds required) {
            return new FoundRequired(
                    found::toString, required::toString, () -> shouldPrintVerbose(found, required));
        }

        /**
         * Creates string representations of two {@link AnnotatedTypeParameterBounds}, which are
         * only verbose if required to differentiate the two. Used for a type parameter's own
         * declared upper and lower bounds; see {@link
         * BaseTypeVisitor.OverrideChecker#isTypeParameterBoundOverrideValid}.
         *
         * @param found the found bounds
         * @param required the required bounds
         * @return a string representation of the two bounds
         */
        public static FoundRequired of(
                AnnotatedTypeParameterBounds found, AnnotatedTypeParameterBounds required) {
            return new FoundRequired(
                    found::toString, required::toString, () -> shouldPrintVerbose(found, required));
        }
    }

    /**
     * Returns true if the verbose toString should be used when printing the two annotated types.
     *
     * @param atm1 the first AnnotatedTypeMirror
     * @param atm2 the second AnnotatedTypeMirror
     * @return true iff neither argument contains "@", or there are two annotated types (in either
     *     ATM) such that their toStrings are the same but their verbose toStrings differ
     */
    private static boolean shouldPrintVerbose(AnnotatedTypeMirror atm1, AnnotatedTypeMirror atm2) {
        if (!atm1.toString().contains("@") && !atm2.toString().contains("@")) {
            return true;
        }
        return containsSameToString(atm1, atm2);
    }

    /**
     * Returns true if the verbose toString should be used when printing the annotated type and the
     * bounds it is not within.
     *
     * @param atm the type
     * @param bounds the bounds
     * @return true iff bounds does not contain "@", or there are two annotated types (in either
     *     argument) such that their toStrings are the same but their verbose toStrings differ
     */
    private static boolean shouldPrintVerbose(
            AnnotatedTypeMirror atm, AnnotatedTypeParameterBounds bounds) {
        if (!atm.toString().contains("@") && !bounds.toString().contains("@")) {
            return true;
        }
        return containsSameToString(atm, bounds.getUpperBound(), bounds.getLowerBound());
    }

    /**
     * Return whether or not the verbose toString should be used when printing two bounds.
     *
     * @param bounds1 the first bounds
     * @param bounds2 the second bounds
     * @return true iff neither argument contains "@", or there are two annotated types (in either
     *     argument) such that their toStrings are the same but their verbose toStrings differ
     */
    private static boolean shouldPrintVerbose(
            AnnotatedTypeParameterBounds bounds1, AnnotatedTypeParameterBounds bounds2) {
        if (!bounds1.toString().contains("@") && !bounds2.toString().contains("@")) {
            return true;
        }
        return containsSameToString(
                bounds1.getUpperBound(),
                bounds1.getLowerBound(),
                bounds2.getUpperBound(),
                bounds2.getLowerBound());
    }

    /**
     * Returns true iff there are two annotated types (anywhere in any ATM) such that their
     * toStrings are the same but their verbose toStrings differ. If so, the Checker Framework
     * prints types verbosely.
     *
     * @param atms annotated type mirrors to compare
     * @return true iff there are two annotated types (anywhere in any ATM) such that their
     *     toStrings are the same but their verbose toStrings differ
     */
    private static boolean containsSameToString(AnnotatedTypeMirror... atms) {
        Map<String, String> simpleToVerbose = new HashMap<>();
        // Not a static field: a scanner keeps the types that it visited last.
        SimpleAnnotatedTypeScanner<Boolean, Void> hasSameToString =
                new SimpleAnnotatedTypeScanner<>(
                        (AnnotatedTypeMirror type, Void p) -> {
                            if (type == null) {
                                return false;
                            }
                            String verbose = type.toString(true);
                            String previous = simpleToVerbose.putIfAbsent(type.toString(), verbose);
                            return previous != null && !previous.equals(verbose);
                        },
                        Boolean::logicalOr,
                        false);
        for (AnnotatedTypeMirror atm : atms) {
            if (hasSameToString.visit(atm)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks that the array initializers are consistent with the array type.
     *
     * @param type the array elemen type
     * @param initializers the initializers
     * @return true if the check succeeds, false if an error message was issued
     */
    protected boolean checkArrayInitialization(
            AnnotatedTypeMirror type, List<? extends ExpressionTree> initializers) {
        // TODO: set assignment context like for method arguments?
        // Also in AbstractFlow.
        boolean result = true;
        for (ExpressionTree init : initializers) {
            result =
                    commonAssignmentCheck(type, init, "array.initializer.type.incompatible")
                            && result;
        }
        return result;
    }

    /**
     * Checks that the inferred type arguments of a class instance creation with a diamond, {@code
     * new C<>(...)} or {@code new C<>(...) {...}}, are within the bounds of the type parameters of
     * {@code C}. The type validator checks the type arguments of a type that is written, but not
     * those of a diamond, which are inferred; and {@link #visitNewClass} checks the inferred type
     * arguments of the constructor, which are those of its own type parameters, not of the class.
     *
     * @param tree a class instance creation
     * @param type the type of {@code tree}
     */
    private void checkDiamondTypeArguments(NewClassTree tree, AnnotatedDeclaredType type) {
        if (!TreeUtils.isDiamondTree(tree)) {
            return;
        }
        if (tree.getClassBody() != null) {
            // The type of an anonymous class creation is the anonymous class; check its direct
            // supertype C<...>.
            Element classElt = TreeUtils.elementFromTree(tree.getIdentifier());
            AnnotatedDeclaredType superType = null;
            for (AnnotatedDeclaredType directSuper : type.directSupertypes()) {
                if (directSuper.getUnderlyingType().asElement().equals(classElt)) {
                    superType = directSuper;
                    break;
                }
            }
            if (superType == null) {
                throw new BugInCF("No supertype %s of anonymous class %s", classElt, type);
            }
            type = superType;
        }
        checkInferredClassTypeArguments(tree.getIdentifier(), type);
    }

    /**
     * Checks that the type arguments of {@code type}, which were inferred for a diamond or for a
     * constructor reference such as {@code C::new}, are within the bounds of the type parameters of
     * its class. Type argument inference compares a type argument with the declared bounds, but a
     * type variable, such as a captured type variable for an argument of type {@code Box<? extends
     * List<String>>}, can be inferred with a lower bound below the lower bound of the type
     * parameter. Nothing is checked if {@link
     * org.checkerframework.framework.source.SourceChecker#shouldSkipUses(Element)} returns true for
     * the class, as for written type arguments.
     *
     * @param tree the tree for error reporting
     * @param type a use of a class with inferred type arguments
     */
    private void checkInferredClassTypeArguments(Tree tree, AnnotatedDeclaredType type) {
        TypeElement element = (TypeElement) type.getUnderlyingType().asElement();
        if (checker.shouldSkipUses(element)) {
            return;
        }
        checkTypeArguments(
                tree,
                atypeFactory.typeVariablesFromUse(type, element),
                type.getTypeArguments(),
                Collections.emptyList(),
                element.getSimpleName(),
                element.getTypeParameters());
    }

    /**
     * Checks that the annotations on the type arguments supplied to a type or a method invocation
     * are within the bounds of the type variables as declared, and issues the
     * "type.argument.type.incompatible" error if they are not.
     *
     * @param toptree the tree for error reporting, only used for inferred type arguments
     * @param paramBounds the bounds of the type parameters from a class or method declaration
     * @param typeargs the type arguments from the type or method invocation
     * @param typeargTrees the type arguments as trees, used for error reporting; a type argument
     *     that {@link #validateTypeOf} found not to be a valid type is not compared with its bound
     */
    protected void checkTypeArguments(
            Tree toptree,
            List<? extends AnnotatedTypeParameterBounds> paramBounds,
            List<? extends AnnotatedTypeMirror> typeargs,
            List<? extends Tree> typeargTrees,
            CharSequence typeOrMethodName,
            List<?> paramNames) {
        // System.out.printf("BaseTypeVisitor.checkTypeArguments: %s, TVs: %s, TAs: %s, TATs: %s%n",
        //         toptree, paramBounds, typeargs, typeargTrees);

        // If there are no type variables, do nothing.
        if (paramBounds.isEmpty()) {
            return;
        }

        int size = paramBounds.size();
        assert size == typeargs.size()
                : "BaseTypeVisitor.checkTypeArguments: mismatch between type arguments: "
                        + typeargs
                        + " and type parameter bounds"
                        + paramBounds;

        for (int i = 0; i < size; i++) {
            AnnotatedTypeParameterBounds bounds = paramBounds.get(i);
            AnnotatedTypeMirror typeArg = typeargs.get(i);

            if (atypeFactory.ignoreRawTypeArguments
                    && AnnotatedTypes.isTypeArgOfRawType(bounds.getUpperBound())) {
                continue;
            }

            AnnotatedTypeMirror paramUpperBound = bounds.getUpperBound();

            Tree reportErrorToTree;
            if (typeargTrees == null || typeargTrees.isEmpty()) {
                // The type arguments were inferred, report the error on the method invocation.
                reportErrorToTree = toptree;
            } else {
                reportErrorToTree = typeargTrees.get(i);
            }

            checkHasQualifierParameterAsTypeArgument(typeArg, paramUpperBound, toptree);
            Object paramName = paramNames.get(i);

            Tree typeArgTree =
                    (typeargTrees == null || typeargTrees.isEmpty()) ? null : typeargTrees.get(i);
            // The error that the type argument is not a valid type is the actual problem.
            if (typeArgTree != null && Boolean.FALSE.equals(validatedTypes.get(typeArgTree))) {
                continue;
            }
            if (!shouldCheckTypeArgument(
                    toptree, bounds, typeArg, typeArgTree, typeOrMethodName, paramName)) {
                continue;
            }

            commonAssignmentCheck(
                    paramUpperBound,
                    typeArg,
                    reportErrorToTree,
                    "type.argument.type.incompatible",
                    paramName,
                    typeOrMethodName);

            if (!typeHierarchy.isSubtype(bounds.getLowerBound(), typeArg)) {
                FoundRequired fr = FoundRequired.of(typeArg, bounds);
                checker.reportError(
                        reportErrorToTree,
                        "type.argument.type.incompatible",
                        paramName,
                        typeOrMethodName,
                        fr.found,
                        new Object() {
                            @Override
                            public String toString() {
                                return paramName + " " + fr.required;
                            }
                        });
            }
        }
    }

    /**
     * Returns true if the given type argument should be checked against its type parameter's
     * bounds. The default implementation always returns true.
     *
     * <p>A checker may override this method to skip both the upper-bound and the lower-bound check
     * for a given type argument, for example when its bound conformance is guaranteed by
     * construction under the checker's type system (for example, captures of source-written
     * wildcards under nonstandard subtyping). This method does not affect {@link
     * #checkHasQualifierParameterAsTypeArgument}, which always runs regardless of the result of
     * this method.
     *
     * @param toptree the tree for error reporting, only used for inferred type arguments
     * @param bounds the bounds of the type parameter corresponding to {@code typeArg}
     * @param typeArg the type argument from the type or method invocation
     * @param typeArgTree the type argument as a tree, used for error reporting; null if the type
     *     argument was inferred (that is, if the enclosing call's type argument trees were null or
     *     empty)
     * @param typeOrMethodName the name of the type or method being invoked
     * @param paramName the name of the type parameter corresponding to {@code typeArg}
     * @return true if {@code typeArg} should be checked against {@code bounds}
     */
    protected boolean shouldCheckTypeArgument(
            Tree toptree,
            AnnotatedTypeParameterBounds bounds,
            AnnotatedTypeMirror typeArg,
            @Nullable Tree typeArgTree,
            CharSequence typeOrMethodName,
            Object paramName) {
        return true;
    }

    /**
     * Reports an error if the type argument has a qualifier parameter and the type parameter upper
     * bound does not have a qualifier parameter.
     *
     * @param typeArgument type argument
     * @param typeParameterUpperBound upper bound of the type parameter
     * @param reportError where to report the error
     */
    private void checkHasQualifierParameterAsTypeArgument(
            AnnotatedTypeMirror typeArgument,
            AnnotatedTypeMirror typeParameterUpperBound,
            Tree reportError) {
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            if (atypeFactory.hasQualifierParameterInHierarchy(typeArgument, top)
                    && !getTypeFactory()
                            .hasQualifierParameterInHierarchy(typeParameterUpperBound, top)) {
                checker.reportError(reportError, "type.argument.invalid.hasqualparam", top);
            }
        }
    }

    /**
     * Returns true if to skip subtype checks on the receiver when checking method invocability. A
     * visitor may, for example, allow a method to be invoked even if the receivers are siblings in
     * a hierarchy, provided that some other condition (implemented by the visitor) is satisfied.
     *
     * @param tree the method invocation tree
     * @param methodDefinitionReceiver the ATM of the receiver of the method definition
     * @param methodCallReceiver the ATM of the receiver of the method call
     * @return true if to skip subtype checks on the receiver
     */
    protected boolean skipReceiverSubtypeCheck(
            MethodInvocationTree tree,
            AnnotatedTypeMirror methodDefinitionReceiver,
            AnnotatedTypeMirror methodCallReceiver) {
        return false;
    }

    /**
     * Returns true if to skip the subtype check of the receiver of the method that a method
     * reference refers to, as {@link #skipReceiverSubtypeCheck} does for a method invocation. For
     * an unbound method reference, {@code receiverArg} is the type of the first parameter of the
     * function type; otherwise it is the type of the receiver expression.
     *
     * @param tree the method reference
     * @param receiverDecl the type of the receiver of the referenced method
     * @param receiverArg the type of the receiver that the referenced method is invoked with
     * @return true if to skip the subtype check of the receiver
     */
    protected boolean skipMethodReferenceReceiverSubtypeCheck(
            MemberReferenceTree tree,
            AnnotatedTypeMirror receiverDecl,
            AnnotatedTypeMirror receiverArg) {
        return false;
    }

    /**
     * Returns true if invoking {@code method} on a receiver of type {@code receiverType} would be
     * reported as a {@code method.invocation.invalid} error. It answers the question that {@link
     * #checkMethodInvocability} answers, without reporting anything, which is what lets a synthetic
     * invocation be tested against two candidate receiver types and reported only if neither admits
     * the call.
     *
     * @param method the type of the invoked method
     * @param tree the method invocation tree
     * @param receiverType the type of the receiver
     * @return true if the invocation would be reported as an error
     */
    private boolean isInvocabilityError(
            AnnotatedExecutableType method,
            MethodInvocationTree tree,
            AnnotatedTypeMirror receiverType) {
        ExecutableElement invokedMethodElement = method.getElement();
        if (ElementUtils.isStatic(invokedMethodElement)
                || invokedMethodElement.getKind() == ElementKind.CONSTRUCTOR) {
            return false;
        }
        AnnotatedDeclaredType methodReceiver = method.getReceiverType();
        if (methodReceiver == null) {
            return false;
        }
        AnnotatedDeclaredType receiverToCheck =
                adjustMethodReceiver(tree, methodReceiver, receiverType);
        return !skipReceiverSubtypeCheck(tree, receiverToCheck, receiverType)
                && !typeHierarchy.isSubtype(receiverType, receiverToCheck);
    }

    /**
     * Tests whether the method can be invoked using the receiver of the 'tree' method invocation,
     * and issues a "method.invocation.invalid" if the invocation is invalid.
     *
     * <p>This implementation tests whether the receiver in the method invocation is a subtype of
     * the method receiver type. This behavior can be specialized by overriding
     * skipReceiverSubtypeCheck.
     *
     * @param method the type of the invoked method
     * @param tree the method invocation tree
     */
    protected final void checkMethodInvocability(
            AnnotatedExecutableType method, MethodInvocationTree tree) {
        checkMethodInvocability(method, tree, null);
    }

    /**
     * Like {@link #checkMethodInvocability(AnnotatedExecutableType, MethodInvocationTree)}, but
     * uses {@code receiverType} as the type of the receiver instead of asking the type factory for
     * the type of {@code tree}'s receiver. A synthetic invocation, whose receiver is often a local
     * or a resource variable whose declared type is the top qualifier under CLIMB-to-top, passes
     * the type that dataflow refined it to.
     *
     * <p>This is the method to override: it is the one both callers reach, whereas the two-argument
     * version is final and only delegates here. Overriding only the two-argument version would
     * leave a synthetic invocation unaffected by the override.
     *
     * @param method the type of the invoked method
     * @param tree the method invocation tree
     * @param receiverType the type of the receiver, or null to use the type of {@code tree}'s
     *     receiver
     */
    protected void checkMethodInvocability(
            AnnotatedExecutableType method,
            MethodInvocationTree tree,
            @Nullable AnnotatedTypeMirror receiverType) {
        ExecutableElement invokedMethodElement = method.getElement();
        if (ElementUtils.isStatic(invokedMethodElement)) {
            // Static methods don't have a receiver to check.
            return;
        }
        if (invokedMethodElement.getKind() == ElementKind.CONSTRUCTOR) {
            // TODO: Explicit "this()" calls of constructors have an implicit passed
            // from the enclosing constructor. We must not use the self type, but
            // instead should find a way to determine the receiver of the enclosing constructor.
            // rcv =
            // ((AnnotatedExecutableType)atypeFactory.getAnnotatedType(atypeFactory.getEnclosingMethod(tree))).getReceiverType();
            return;
        }

        AnnotatedDeclaredType methodReceiver = method.getReceiverType();
        AnnotatedTypeMirror treeReceiver =
                receiverType != null ? receiverType : atypeFactory.getReceiverType(tree);
        AnnotatedDeclaredType receiverToCheck =
                adjustMethodReceiver(tree, methodReceiver, treeReceiver);

        if (!skipReceiverSubtypeCheck(tree, receiverToCheck, treeReceiver)) {
            // The diagnostic can be a bit misleading because the check is of the receiver but
            // `tree` is the entire method invocation (where the receiver might be implicit).
            commonAssignmentCheckStartDiagnostic(methodReceiver, treeReceiver, tree);
            boolean success = typeHierarchy.isSubtype(treeReceiver, receiverToCheck);
            commonAssignmentCheckEndDiagnostic(success, null, methodReceiver, treeReceiver, tree);
            if (!success) {
                reportMethodInvocabilityError(tree, treeReceiver, methodReceiver);
            }
        }
    }

    /**
     * Report a method invocability error. Allows checkers to change how the message is output.
     *
     * @param tree the method invocation
     * @param found the receiver type
     * @param expected the expected receiver type
     */
    protected void reportMethodInvocabilityError(
            MethodInvocationTree tree, AnnotatedTypeMirror found, AnnotatedTypeMirror expected) {
        checker.reportError(
                tree,
                "method.invocation.invalid",
                TreeUtils.elementFromUse(tree),
                found.toString(),
                expected.toString());
    }

    /**
     * Adjusts the method receiver type. The default implementation replaces the polymorphic
     * annotations on the receiver type arguments with the annotations from the actual receiver type
     * arguments, to relax subtyping checks.
     *
     * @param tree the method invocation tree
     * @param methodReceiver the declared receiver type of the method
     * @param treeReceiver the type of the receiver expression in the tree
     * @return a copy of methodReceiver with adjustments made, or the original methodReceiver if no
     *     changes were made
     */
    private AnnotatedDeclaredType adjustMethodReceiver(
            MethodInvocationTree tree,
            AnnotatedDeclaredType methodReceiver,
            AnnotatedTypeMirror treeReceiver) {

        if (methodReceiver.getTypeArguments().isEmpty()) {
            return methodReceiver;
        }

        ParameterizedExecutableType methodDefPreSubstitution =
                atypeFactory.methodFromUseWithoutTypeArgInference(tree);
        List<AnnotatedTypeMirror> declaredTypeArgs =
                methodDefPreSubstitution.executableType.getReceiverType().getTypeArguments();

        AnnotatedTypeMirror asSuper =
                AnnotatedTypes.asSuper(atypeFactory, treeReceiver, methodReceiver);
        if (!(asSuper instanceof AnnotatedDeclaredType)) {
            return methodReceiver;
        }

        AnnotatedDeclaredType treeReceiverDeclared =
                (AnnotatedDeclaredType) atypeFactory.applyCaptureConversion(asSuper);
        List<AnnotatedTypeMirror> callingTypeArgs = treeReceiverDeclared.getTypeArguments();

        if (declaredTypeArgs.isEmpty() || callingTypeArgs.size() != declaredTypeArgs.size()) {
            return methodReceiver;
        }

        AnnotatedDeclaredType receiverToCheck = methodReceiver;
        boolean needsSubstitution = false;

        for (int i = 0; i < callingTypeArgs.size(); ++i) {
            AnnotatedTypeMirror callingArg = callingTypeArgs.get(i);
            AnnotatedTypeMirror declaredArg = declaredTypeArgs.get(i);

            if (callingArg.getKind() == TypeKind.WILDCARD
                    || callingArg.getKind() == TypeKind.TYPEVAR) {
                for (AnnotationMirror methodPoly : qualHierarchy.getPolymorphicAnnotations()) {
                    if (declaredArg.hasAnnotation(methodPoly)) {
                        if (!needsSubstitution) {
                            receiverToCheck = methodReceiver.deepCopy(true);
                            needsSubstitution = true;
                        }
                        // Relax only the polymorphic qualifier hierarchy. Replacing the
                        // whole type argument would also skip checks in other hierarchies.
                        atypeFactory.replaceAnnotations(
                                callingArg,
                                receiverToCheck.getTypeArguments().get(i),
                                qualHierarchy.getTopAnnotation(methodPoly));
                    }
                }
            }
        }

        return receiverToCheck;
    }

    /**
     * Check that the (explicit) annotations on a new class tree are comparable to the result type
     * of the constructor. Issue an error if not.
     *
     * <p>Issue a warning if the annotations on the constructor invocation is a subtype of the
     * constructor result type. This is equivalent to down-casting.
     *
     * <p>For type checking of the enclosing expression of inner type instantiations, see {@link
     * #checkEnclosingExpr(NewClassTree, AnnotatedTypeMirror.AnnotatedExecutableType)}
     *
     * @param invocation the AnnotatedDeclaredType of the constructor invocation
     * @param constructor the AnnotatedExecutableType of the constructor declaration
     * @param newClassTree the NewClassTree
     */
    protected void checkConstructorInvocation(
            AnnotatedDeclaredType invocation,
            AnnotatedExecutableType constructor,
            NewClassTree newClassTree) {
        // Only check the primary annotations, the type arguments are checked elsewhere.
        AnnotationMirrorSet explicitAnnos = atypeFactory.getExplicitNewClassAnnos(newClassTree);
        if (explicitAnnos.isEmpty()) {
            return;
        }
        AnnotatedTypeMirror constructorReturn = constructor.getReturnType();
        for (AnnotationMirror explicit : explicitAnnos) {
            // The return type of the constructor (resultAnnos) must be comparable to the
            // annotations on the constructor invocation (explicitAnnos).
            boolean resultIsSubtypeOfExplicit =
                    typeHierarchy.isSubtypeShallowEffective(constructorReturn, explicit);
            if (!(typeHierarchy.isSubtypeShallowEffective(explicit, constructorReturn)
                    || resultIsSubtypeOfExplicit)) {
                AnnotationMirror resultAnno = constructorReturn.getAnnotationInHierarchy(explicit);
                checker.reportError(
                        newClassTree,
                        "constructor.invocation.invalid",
                        constructor.toString(),
                        explicit,
                        resultAnno);
                return;
            } else if (!resultIsSubtypeOfExplicit) {
                AnnotationMirror resultAnno = constructorReturn.getAnnotationInHierarchy(explicit);
                // Issue a warning if the annotations on the constructor invocation is a subtype of
                // the constructor result type. This is equivalent to down-casting.
                checker.reportWarning(
                        newClassTree, "cast.unsafe.constructor.invocation", resultAnno, explicit);
                return;
            }
        }
    }

    /**
     * Helper method to type check the enclosing expression of an inner class instantiation.
     *
     * @param node the NewClassTree
     * @param constructorType the annotatedExecutableType of the constructor declaration
     */
    protected void checkEnclosingExpr(NewClassTree node, AnnotatedExecutableType constructorType) {
        if (!checkEnclosingExpr) {
            return;
        }
        AnnotatedTypeMirror formalReceiverType = constructorType.getReceiverType();
        if (formalReceiverType != null) {
            AnnotatedTypeMirror passedReceiverType = atypeFactory.getReceiverType(node);
            commonAssignmentCheck(
                    formalReceiverType,
                    passedReceiverType,
                    node,
                    "enclosingexpr.type.incompatible");
        }
    }

    /**
     * A helper method to check that each passed argument is a subtype of the corresponding required
     * argument. Issues an "argument.invalid" error for each passed argument that not a subtype of
     * the required one.
     *
     * <p>Note this method requires the lists to have the same length, as it does not handle cases
     * like var args.
     *
     * @see #checkVarargs(AnnotatedTypeMirror.AnnotatedExecutableType, Tree)
     * @param requiredTypes the required types. This may differ from the formal parameter types,
     *     because it replaces a varargs parameter by multiple parameters with the vararg's element
     *     type.
     * @param passedArgs the expressions passed to the corresponding types
     * @param executableName the name of the method or constructor being called
     * @param paramNames the names of the callee's formal parameters
     */
    protected void checkArguments(
            List<? extends AnnotatedTypeMirror> requiredTypes,
            List<? extends ExpressionTree> passedArgs,
            CharSequence executableName,
            List<?> paramNames) {
        int numRequired = requiredTypes.size();
        assert numRequired == passedArgs.size()
                : String.format(
                        "numRequired %d should equal %d in checkArguments(%s, %s, %s, %s)",
                        numRequired,
                        passedArgs.size(),
                        listToString(requiredTypes),
                        listToString(passedArgs),
                        executableName,
                        listToString(paramNames));
        int maxParamNamesIndex = paramNames.size() - 1;
        // Rather weak assertion, due to how varargs parameters are treated.
        assert numRequired >= maxParamNamesIndex
                : String.format(
                        "mismatched lengths %d %d %d checkArguments(%s, %s, %s, %s)",
                        numRequired,
                        passedArgs.size(),
                        paramNames.size(),
                        listToString(requiredTypes),
                        listToString(passedArgs),
                        executableName,
                        listToString(paramNames));

        for (int i = 0; i < numRequired; ++i) {
            AnnotatedTypeMirror requiredType = requiredTypes.get(i);
            ExpressionTree passedArg = passedArgs.get(i);
            Object paramName = paramNames.get(Math.min(i, maxParamNamesIndex));
            commonAssignmentCheck(
                    requiredType,
                    passedArg,
                    "argument.type.incompatible",
                    // TODO: for expanded varargs parameters, maybe adjust the name
                    paramName,
                    executableName);
            scan(passedArg, null);
        }
    }

    // com.sun.tools.javac.util.List has a toString that does not include surrounding "[...]",
    // making it hard to interpret in messages.
    /**
     * Produce a printed representation of a list, in the standard format with surrounding "[...]".
     *
     * @param lst a list to format
     * @return the printed representation of the list
     */
    private String listToString(List<?> lst) {
        StringJoiner result = new StringJoiner(",", "[", "]");
        for (Object elt : lst) {
            result.add(elt.toString());
        }
        return result.toString();
    }

    /**
     * Returns true if both types are type variables and outer contains inner. Outer contains inner
     * implies: {@literal inner.upperBound <: outer.upperBound outer.lowerBound <:
     * inner.lowerBound}.
     *
     * @return true if both types are type variables and outer contains inner
     */
    protected boolean testTypevarContainment(AnnotatedTypeMirror inner, AnnotatedTypeMirror outer) {
        if (inner.getKind() == TypeKind.TYPEVAR && outer.getKind() == TypeKind.TYPEVAR) {
            AnnotatedTypeVariable innerAtv = (AnnotatedTypeVariable) inner;
            AnnotatedTypeVariable outerAtv = (AnnotatedTypeVariable) outer;

            if (AnnotatedTypes.areCorrespondingTypeVariables(elements, innerAtv, outerAtv)) {
                return typeHierarchy.isSubtype(innerAtv.getUpperBound(), outerAtv.getUpperBound())
                        && typeHierarchy.isSubtype(
                                outerAtv.getLowerBound(), innerAtv.getLowerBound());
            }
        }

        return false;
    }

    /**
     * Create an OverrideChecker.
     *
     * <p>This exists so that subclasses can subclass OverrideChecker and use their subclass instead
     * of using OverrideChecker itself.
     *
     * @param overriderTree the AST node of the overriding method or method reference
     * @param overriderMethodType the type of the overriding method
     * @param overriderType the type enclosing the overrider method, usually an
     *     AnnotatedDeclaredType; for Method References may be something else
     * @param overriderReturnType the return type of the overriding method
     * @param overriddenMethodType the type of the overridden method
     * @param overriddenType the declared type enclosing the overridden method
     * @param overriddenReturnType the return type of the overridden method
     * @return an OverrideChecker
     */
    protected OverrideChecker createOverrideChecker(
            Tree overriderTree,
            AnnotatedExecutableType overriderMethodType,
            AnnotatedTypeMirror overriderType,
            AnnotatedTypeMirror overriderReturnType,
            AnnotatedExecutableType overriddenMethodType,
            AnnotatedDeclaredType overriddenType,
            AnnotatedTypeMirror overriddenReturnType) {
        return new OverrideChecker(
                overriderTree,
                overriderMethodType,
                overriderType,
                overriderReturnType,
                overriddenMethodType,
                overriddenType,
                overriddenReturnType);
    }

    /**
     * Type checks that a method may override another method. Uses an OverrideChecker subclass as
     * created by {@link #createOverrideChecker}. This version of the method uses the annotated type
     * factory to get the annotated type of the overriding method, and does NOT expose that type.
     *
     * @see #checkOverride(MethodTree, AnnotatedTypeMirror.AnnotatedExecutableType,
     *     AnnotatedTypeMirror.AnnotatedDeclaredType, AnnotatedTypeMirror.AnnotatedExecutableType,
     *     AnnotatedTypeMirror.AnnotatedDeclaredType)
     * @param overriderTree declaration tree of overriding method
     * @param overriderType type of overriding class
     * @param overriddenMethodType type of overridden method
     * @param overriddenType type of overridden class
     * @return true if the override is allowed
     */
    protected boolean checkOverride(
            MethodTree overriderTree,
            AnnotatedDeclaredType overriderType,
            AnnotatedExecutableType overriddenMethodType,
            AnnotatedDeclaredType overriddenType) {

        // Get the type of the overriding method.
        AnnotatedExecutableType overriderMethodType = atypeFactory.getAnnotatedType(overriderTree);
        overriddenMethodType =
                atypeFactory.permissiveOverriddenType(
                        overriderTree,
                        overriderMethodType,
                        overriderMethodType.getReturnType(),
                        overriderType,
                        overriddenMethodType,
                        overriddenType);

        // Call the other version of the method, which takes overriderMethodType. Both versions
        // exist to allow checkers to override one or the other depending on their needs.
        return checkOverride(
                overriderTree,
                overriderMethodType,
                overriderType,
                overriddenMethodType,
                overriddenType);
    }

    /**
     * Type checks that a method may override another method. Uses an OverrideChecker subclass as
     * created by {@link #createOverrideChecker}. This version of the method exposes the
     * AnnotatedExecutableType of the overriding method. Override this version of the method if you
     * need to access that type.
     *
     * @see #checkOverride(MethodTree, AnnotatedTypeMirror.AnnotatedDeclaredType,
     *     AnnotatedTypeMirror.AnnotatedExecutableType, AnnotatedTypeMirror.AnnotatedDeclaredType)
     * @param overriderTree declaration tree of overriding method
     * @param overriderMethodType type of the overriding method
     * @param overriderType type of overriding class
     * @param overriddenMethodType type of overridden method
     * @param overriddenType type of overridden class
     * @return true if the override is allowed
     */
    protected boolean checkOverride(
            MethodTree overriderTree,
            AnnotatedExecutableType overriderMethodType,
            AnnotatedDeclaredType overriderType,
            AnnotatedExecutableType overriddenMethodType,
            AnnotatedDeclaredType overriddenType) {

        // This needs to be done before overriderMethodType.getReturnType() and
        // overriddenMethodType.getReturnType()
        if (overriderMethodType.getTypeVariables().isEmpty()
                && !overriddenMethodType.getTypeVariables().isEmpty()) {
            overriddenMethodType = overriddenMethodType.getErased();
        }

        OverrideChecker overrideChecker =
                createOverrideChecker(
                        overriderTree,
                        overriderMethodType,
                        overriderType,
                        overriderMethodType.getReturnType(),
                        overriddenMethodType,
                        overriddenType,
                        overriddenMethodType.getReturnType());

        return overrideChecker.checkOverride();
    }

    /**
     * Returns the first component of an intersection type that has the given method.
     *
     * @param intersection an intersection type
     * @param method a method of {@code intersection}
     * @return the first component of {@code intersection} that is a subtype of the type that
     *     declares {@code method}
     */
    private AnnotatedTypeMirror componentWithMethod(
            AnnotatedIntersectionType intersection, ExecutableElement method) {
        TypeMirror declaringType = types.erasure(method.getEnclosingElement().asType());
        for (AnnotatedTypeMirror component : intersection.getBounds()) {
            if (types.isSubtype(types.erasure(component.getUnderlyingType()), declaringType)) {
                return component;
            }
        }
        throw new BugInCF("No component of %s has the method %s", intersection, method);
    }

    /**
     * Check that a method reference is allowed. Uses the OverrideChecker class.
     *
     * @param memberReferenceTree the tree for the method reference
     * @return true if the method reference is allowed
     */
    protected boolean checkMethodReferenceAsOverride(
            MemberReferenceTree memberReferenceTree, Void p) {

        Pair<AnnotatedTypeMirror, AnnotatedExecutableType> result =
                atypeFactory.getFnInterfaceFromTree(memberReferenceTree);
        // The type to which the member reference is assigned -- also known as the target type of
        // the reference.
        AnnotatedTypeMirror functionalInterface = result.first;
        // The type of the single method that is declared by the functional interface.
        AnnotatedExecutableType functionType = result.second;
        if (functionalInterface.getKind() == TypeKind.INTERSECTION) {
            functionalInterface =
                    componentWithMethod(
                            (AnnotatedIntersectionType) functionalInterface,
                            functionType.getElement());
        }

        // ========= Overriding Type =========
        // The tree before :: is an expression or type use.
        ExpressionTree preColonTree = memberReferenceTree.getQualifierExpression();
        MemberReferenceKind memRefKind =
                MemberReferenceKind.getMemberReferenceKind(memberReferenceTree);
        // The ::method element, see JLS 15.13.1 Compile-Time Declaration of a Method Reference
        ExecutableElement compileTimeDeclaration = TreeUtils.elementFromUse(memberReferenceTree);
        boolean isLikeDiamond = TreeUtils.isLikeDiamondMemberReference(memberReferenceTree);

        AnnotatedTypeMirror enclosingType;
        // True if the type before :: is raw and its type arguments come from the function type.
        boolean qualifierTypeArgsFromFunctionType = false;
        if (memRefKind.hasExpressionQualifier()) {
            enclosingType = atypeFactory.getAnnotatedType(preColonTree);
        } else if (isLikeDiamond) {
            enclosingType =
                    compileTimeDeclaration.getTypeParameters().isEmpty()
                                    && functionalInterface.getKind() == TypeKind.DECLARED
                            ? getTypeToSearchForRawQualifier(preColonTree, functionType)
                            : null;
            if (enclosingType != null) {
                qualifierTypeArgsFromFunctionType = true;
            } else {
                TypeElement typeElt = TypesUtils.getTypeElement(TreeUtils.typeOf(preColonTree));
                // A use of the class, not its declaration.
                enclosingType = atypeFactory.getAnnotatedType(typeElt).asUse();
            }
        } else {
            // The tree before :: is a type tree.
            enclosingType = atypeFactory.getAnnotatedTypeFromTypeTree(preColonTree);
            if (TreeUtils.isDiamondMemberReference(memberReferenceTree)) {
                // The type arguments of a constructor reference such as HashMap::new are
                // inferred, as for a diamond, so use a use of the class with its type parameters
                // as type arguments, as inference does.
                enclosingType =
                        atypeFactory
                                .getAnnotatedType(
                                        TypesUtils.getTypeElement(
                                                enclosingType.getUnderlyingType()))
                                .asUse();
            }
            if (memRefKind.isUnbound() && enclosingType.getKind() == TypeKind.ARRAY) {
                enclosingType =
                        getTypeToSearchForArrayQualifier(
                                (AnnotatedArrayType) enclosingType, functionType);
            }
        }

        // ========= Overriding Executable =========
        ParameterizedExecutableType preInference =
                atypeFactory.methodFromUseWithoutTypeArgInference(
                        memberReferenceTree, compileTimeDeclaration, enclosingType);
        // A generic method of a raw type has the erasure of its type, which has no type variables
        // to infer.
        boolean isErasedGenericMethod =
                !compileTimeDeclaration.getTypeParameters().isEmpty()
                        && preInference.executableType.getTypeVariables().isEmpty();
        // If the type arguments of the type before :: come from the function type, then the
        // compile-time declaration is not generic, and there is nothing to infer.
        boolean inferTypeArgs =
                TreeUtils.needsTypeArgInference(memberReferenceTree)
                        && !qualifierTypeArgsFromFunctionType;
        if (inferTypeArgs && !isErasedGenericMethod) {
            if (!checkTypeArgumentInference(memberReferenceTree, preInference.executableType)) {
                return true;
            }
        }

        // The type of the compileTimeDeclaration if it were invoked with a receiver expression
        // of type {@code type}
        AnnotatedExecutableType invocationType =
                inferTypeArgs
                        ? atypeFactory.methodFromUse(
                                        memberReferenceTree, compileTimeDeclaration, enclosingType)
                                .executableType
                        : preInference.executableType;
        if (TreeUtils.isDiamondMemberReference(memberReferenceTree)) {
            checkInferredClassTypeArguments(
                    preColonTree, (AnnotatedDeclaredType) invocationType.getReturnType());
        }

        if (functionalInterface.getKind() == TypeKind.DECLARED) {
            // The result of an array constructor reference is the array type, not the type that
            // javac's constructor for arrays returns.
            AnnotatedTypeMirror overriderReturnType =
                    compileTimeDeclaration.getKind() == ElementKind.CONSTRUCTOR
                                    && enclosingType.getKind() == TypeKind.ARRAY
                            ? enclosingType
                            : invocationType.getReturnType();
            functionType =
                    atypeFactory.permissiveOverriddenType(
                            memberReferenceTree,
                            invocationType,
                            overriderReturnType,
                            null,
                            functionType,
                            (AnnotatedDeclaredType) functionalInterface);
        }

        // This needs to be done before invocationType.getReturnType() and
        // functionType.getReturnType()
        if (invocationType.getTypeVariables().isEmpty()
                && !functionType.getTypeVariables().isEmpty()) {
            functionType = functionType.getErased();
        }

        // Use the function type's parameters to resolve polymorphic qualifiers.
        QualifierPolymorphism poly = atypeFactory.getQualifierPolymorphism();
        poly.resolve(memberReferenceTree, functionType, invocationType);

        List<? extends ExpressionTree> explicitTypeArgs = memberReferenceTree.getTypeArguments();
        if (explicitTypeArgs != null && !explicitTypeArgs.isEmpty() && !isErasedGenericMethod) {
            // As for an invocation, check the explicit type arguments against the bounds of the
            // type parameters of the method or constructor, with polymorphic qualifiers resolved,
            // as in a bound that is a use of a class with a qualifier parameter.
            List<AnnotatedTypeVariable> typeVars = invocationType.getTypeVariables();
            List<? extends AnnotatedTypeMirror> typeArgs = preInference.typeArgs;
            List<? extends ExpressionTree> typeArgTrees = explicitTypeArgs;
            List<AnnotatedTypeParameterBounds> bounds =
                    CollectionsPlume.mapList(AnnotatedTypeVariable::getBounds, typeVars);
            if (isLikeDiamond) {
                // For a raw type before ::, as C in C::<X>m, the type arguments of C come from
                // the function type, which the bounds here do not have: they would refer to the
                // type parameters of C. So check only the type arguments whose bounds refer to no
                // type parameter of the class that declares the method (C or a supertype of C) or
                // of a class that encloses that class. The bounds here are those of the
                // declaration, so substitute the explicit type arguments for the type parameters
                // of the method in them.
                List<TypeVariable> classTypeVars =
                        enclosingClassTypeVariables(compileTimeDeclaration);
                List<TypeVariable> methodTypeVars = new ArrayList<>(typeVars.size());
                Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArg = new HashMap<>();
                for (int i = 0; i < typeVars.size(); i++) {
                    TypeVariable typeVar = typeVars.get(i).getUnderlyingType();
                    methodTypeVars.add(typeVar);
                    typeVarToTypeArg.put(typeVar, typeArgs.get(i));
                }
                TypeVariableSubstitutor substitutor = atypeFactory.getTypeVarSubstitutor();
                List<AnnotatedTypeVariable> checkedTypeVars = new ArrayList<>();
                List<AnnotatedTypeMirror> checkedTypeArgs = new ArrayList<>();
                List<ExpressionTree> checkedTypeArgTrees = new ArrayList<>();
                List<AnnotatedTypeParameterBounds> checkedBounds = new ArrayList<>();
                for (int i = 0; i < typeVars.size(); i++) {
                    // The type parameters of the method are replaced by the explicit type
                    // arguments, so what their own bounds mention does not matter here. The
                    // lower bound of a type parameter is the null type.
                    if (!ContainsInferenceVariable.hasAnyTypeVariable(
                            classTypeVars, methodTypeVars, methodTypeVars.get(i).getUpperBound())) {
                        checkedTypeVars.add(typeVars.get(i));
                        checkedTypeArgs.add(typeArgs.get(i));
                        checkedTypeArgTrees.add(explicitTypeArgs.get(i));
                        AnnotatedTypeParameterBounds declared = bounds.get(i);
                        checkedBounds.add(
                                new AnnotatedTypeParameterBounds(
                                        substitutor.substitute(
                                                typeVarToTypeArg, declared.getUpperBound()),
                                        declared.getLowerBound()));
                    }
                }
                typeVars = checkedTypeVars;
                typeArgs = checkedTypeArgs;
                typeArgTrees = checkedTypeArgTrees;
                bounds = checkedBounds;
            }
            checkTypeArguments(
                    memberReferenceTree,
                    bounds,
                    typeArgs,
                    typeArgTrees,
                    ElementUtils.getSimpleDescription(compileTimeDeclaration),
                    typeVars);
        }

        AnnotatedTypeMirror invocationReturnType;
        if (compileTimeDeclaration.getKind() == ElementKind.CONSTRUCTOR) {
            invocationReturnType =
                    atypeFactory.getResultingTypeOfConstructorMemberReference(
                            memberReferenceTree, invocationType);
        } else {
            invocationReturnType = invocationType.getReturnType();
        }

        AnnotatedTypeMirror functionTypeReturnType = functionType.getReturnType();
        if (functionTypeReturnType.getKind() == TypeKind.VOID) {
            // If the functional interface return type is void, the overriding return type doesn't
            // matter.
            functionTypeReturnType = invocationReturnType;
        }

        if (functionalInterface.getKind() == TypeKind.DECLARED) {
            // Check the member reference as if invocationType overrides functionType.
            OverrideChecker overrideChecker =
                    createOverrideChecker(
                            memberReferenceTree,
                            invocationType,
                            enclosingType,
                            invocationReturnType,
                            functionType,
                            (AnnotatedDeclaredType) functionalInterface,
                            functionTypeReturnType);
            return overrideChecker.checkOverride();
        } else {
            // If the functionalInterface is not a declared type, it must be from a wildcard from a
            // raw type. In that case, only return false if raw types should not be ignored.
            return !atypeFactory.ignoreRawTypeArguments;
        }
    }

    /**
     * Returns the type to search for the compile-time declaration of an unbound method reference
     * whose qualifier, the type before {@code ::}, is a raw type or a member type of a raw type.
     * JLS 15.13.1: if a parameterization of the raw type is a supertype of the first parameter type
     * of the function type, then the type to search is the capture of that parameterization.
     *
     * @param qualifierTree the type tree before {@code ::}, whose type is raw
     * @param functionType the function type of the target type of the method reference
     * @return the parameterization of the type of {@code qualifierTree} that is a supertype of the
     *     first parameter type of {@code functionType}, or null if there is none
     */
    private @Nullable AnnotatedTypeMirror getTypeToSearchForRawQualifier(
            ExpressionTree qualifierTree, AnnotatedExecutableType functionType) {
        AnnotatedTypeMirror qualifierType =
                atypeFactory.getAnnotatedTypeFromTypeTree(qualifierTree);
        AnnotatedTypeMirror firstParameter = functionType.getParameterTypes().get(0);
        if (qualifierType.getKind() != TypeKind.DECLARED
                || !types.isSubtype(
                        types.erasure(firstParameter.getUnderlyingType()),
                        types.erasure(qualifierType.getUnderlyingType()))) {
            return null;
        }
        AnnotatedTypeMirror parameterization =
                AnnotatedTypes.asSuper(atypeFactory, firstParameter, qualifierType);
        if (parameterization.getKind() != TypeKind.DECLARED
                || TypesUtils.isRawOrMemberOfRaw(parameterization.getUnderlyingType())) {
            return null;
        }
        // The qualifiers of the type to search are those of the type before ::, as for a
        // parameterized type there.
        parameterization.replaceAnnotations(qualifierType.getAnnotations());
        return atypeFactory.applyCaptureConversion(parameterization);
    }

    /**
     * Returns the type to search for the compile-time declaration of an unbound method reference
     * whose qualifier, the type before {@code ::}, is an array type. It is the first parameter type
     * of the function type, viewed as the array type before {@code ::}. So {@code String[]::clone}
     * is checked as the lambda {@code a -> a.clone()} is: the method is invoked on an array of the
     * first parameter type, whose qualifiers are not those of the type as written.
     *
     * @param qualifierType the type of the tree before {@code ::}
     * @param functionType the function type of the target type of the method reference
     * @return the first parameter type of {@code functionType} as an array of the Java type of
     *     {@code qualifierType}, or {@code qualifierType} if that parameter type is not such an
     *     array
     */
    private AnnotatedTypeMirror getTypeToSearchForArrayQualifier(
            AnnotatedArrayType qualifierType, AnnotatedExecutableType functionType) {
        AnnotatedTypeMirror firstParameter = functionType.getParameterTypes().get(0);
        if (!types.isSubtype(
                types.erasure(firstParameter.getUnderlyingType()),
                types.erasure(qualifierType.getUnderlyingType()))) {
            return qualifierType;
        }
        AnnotatedTypeMirror arrayType =
                AnnotatedTypes.asSuper(atypeFactory, firstParameter, qualifierType);
        return arrayType.getKind() == TypeKind.ARRAY ? arrayType : qualifierType;
    }

    /**
     * Class to perform method override and method reference checks.
     *
     * <p>Method references are checked similarly to method overrides, with the method reference
     * viewed as overriding the functional interface's method.
     *
     * <p>Checks that an overriding method's return type, parameter types, and receiver type are
     * correct with respect to the annotations on the overridden method's return type, parameter
     * types, and receiver type.
     *
     * <p>Furthermore, any contracts on the method must satisfy behavioral subtyping, that is,
     * postconditions must be at least as strong as the postcondition on the superclass, and
     * preconditions must be at most as strong as the condition on the superclass.
     *
     * <p>This method returns the result of the check, but also emits error messages as a side
     * effect.
     */
    public class OverrideChecker {

        /**
         * The declaration of an overriding method. Or, it could be a method reference that is being
         * passed to a method.
         */
        protected final Tree overriderTree;

        /** True if {@link #overriderTree} is a MEMBER_REFERENCE. */
        protected final boolean isMethodReference;

        /**
         * The overridden method's type variables mapped to uses of the overriding method's type
         * variables at the same position, as in JLS 8.4.4. Empty if there is nothing to adapt: for
         * a method reference, or if the methods do not declare the same number of type parameters.
         */
        private final Map<TypeVariable, AnnotatedTypeMirror> typeVariableMapping;

        /** The type of the overriding method. */
        protected final AnnotatedExecutableType overrider;

        /** The subtype that declares the overriding method. */
        protected final AnnotatedTypeMirror overriderType;

        /** The type of the overridden method. */
        protected final AnnotatedExecutableType overridden;

        /** The supertype that declares the overridden method. */
        protected final AnnotatedDeclaredType overriddenType;

        /** The teturn type of the overridden method. */
        protected final AnnotatedTypeMirror overriddenReturnType;

        /** The return type of the overriding method. */
        protected final AnnotatedTypeMirror overriderReturnType;

        /**
         * Create an OverrideChecker.
         *
         * <p>Notice that the return types are passed in separately. This is to support some types
         * of method references where the overrider's return type is not the appropriate type to
         * check.
         *
         * @param overriderTree the AST node of the overriding method or method reference
         * @param overrider the type of the overriding method
         * @param overriderType the type enclosing the overrider method, usually an
         *     AnnotatedDeclaredType; for Method References may be something else
         * @param overriderReturnType the return type of the overriding method
         * @param overridden the type of the overridden method
         * @param overriddenType the declared type enclosing the overridden method
         * @param overriddenReturnType the return type of the overridden method
         */
        public OverrideChecker(
                Tree overriderTree,
                AnnotatedExecutableType overrider,
                AnnotatedTypeMirror overriderType,
                AnnotatedTypeMirror overriderReturnType,
                AnnotatedExecutableType overridden,
                AnnotatedDeclaredType overriddenType,
                AnnotatedTypeMirror overriddenReturnType) {

            this.overriderTree = overriderTree;
            this.overrider = overrider;
            this.overriderType = overriderType;
            this.overriderReturnType = overriderReturnType;
            this.overridden = overridden;
            this.overriddenType = overriddenType;
            this.overriddenReturnType = overriddenReturnType;

            this.isMethodReference = overriderTree instanceof MemberReferenceTree;
            this.typeVariableMapping = computeTypeVariableMapping();
        }

        /**
         * Returns the overridden method's type variables mapped to uses of the overriding method's
         * type variables at the same position, as in JLS 8.4.4, or an empty map if there is nothing
         * to adapt: for a method reference, or if the methods do not declare the same number of
         * type parameters.
         *
         * @return a map from the overridden method's type variables to uses of the overriding
         *     method's
         */
        private Map<TypeVariable, AnnotatedTypeMirror> computeTypeVariableMapping() {
            if (isMethodReference) {
                return Collections.emptyMap();
            }
            List<AnnotatedTypeVariable> overriderTypeVars = overrider.getTypeVariables();
            List<AnnotatedTypeVariable> overriddenTypeVars = overridden.getTypeVariables();
            if (overriderTypeVars.isEmpty()
                    || overriderTypeVars.size() != overriddenTypeVars.size()) {
                return Collections.emptyMap();
            }
            Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
            for (int i = 0; i < overriddenTypeVars.size(); i++) {
                mapping.put(
                        overriddenTypeVars.get(i).getUnderlyingType(),
                        overriderTypeVars.get(i).asUse());
            }
            return mapping;
        }

        /**
         * Returns {@code type}, a type in the signature of the overridden method, with the
         * overriding method's type variables substituted for the overridden method's, as in JLS
         * 8.4.4. Then every occurrence of a type parameter, wherever it is nested, is the same type
         * variable on both sides, and the qualifiers of the two declarations' bounds are compared
         * only by {@link #checkTypeParameterBounds}. Returns {@code type} itself if there is
         * nothing to substitute.
         *
         * <p>This renames type variables; it does not instantiate them. So it uses the default
         * {@link TypeVariableSubstitutor}, not the checker's own, whose rules for the annotations
         * of the substituted type may depend on the bound of the type variable being replaced.
         *
         * @param type a type in the signature of the overridden method
         * @return {@code type} adapted to the type parameters of the overriding method
         */
        private AnnotatedTypeMirror adaptToOverrider(AnnotatedTypeMirror type) {
            if (typeVariableMapping.isEmpty()) {
                return type;
            }
            return new TypeVariableSubstitutor().substitute(typeVariableMapping, type);
        }

        /**
         * Perform the check.
         *
         * @return true if the override is allowed
         */
        public boolean checkOverride() {
            if (checker.shouldSkipUses(overriddenType.getUnderlyingType().asElement())) {
                return true;
            }

            boolean result = checkReturn();
            result &= checkParameters();
            result &= checkTypeParameterBounds();
            if (isMethodReference) {
                result &= checkMemberReferenceReceivers();
            } else {
                result &= checkReceiverOverride();
            }
            result &= checkPreAndPostConditions();
            result &= checkPurity();

            return result;
        }

        /**
         * Check that an override respects purity.
         *
         * @return true if the override is allowed by purity rules
         */
        private boolean checkPurity() {
            String msgKey =
                    isMethodReference ? "purity.invalid.methodref" : "purity.invalid.overriding";

            // check purity annotations
            EnumSet<Pure.Kind> superPurity =
                    PurityUtils.getPurityKinds(atypeFactory, overridden.getElement());
            EnumSet<Pure.Kind> subPurity =
                    PurityUtils.getPurityKinds(atypeFactory, overrider.getElement());
            if (!subPurity.containsAll(superPurity)) {
                checker.reportError(
                        overriderTree,
                        msgKey,
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden,
                        subPurity,
                        superPurity);
                return false;
            }
            return true;
        }

        /**
         * Checks that overrides obey behavioral subtyping, that is, postconditions must be at least
         * as strong as the postcondition on the superclass, and preconditions must be at most as
         * strong as the condition on the superclass.
         *
         * @return true if the override satisfies the contract subsetting rules
         */
        private boolean checkPreAndPostConditions() {
            String msgKey = isMethodReference ? "methodref" : "override";
            if (isMethodReference) {
                // Preconditions are checked by checkMethodReferencePreconditions.
                // TODO: Check postconditions against those of the functional interface method.
                // The parse context always expects instance methods, but method references can be
                // static.
                return true;
            }

            ContractsFromMethod contractsUtils = atypeFactory.getContractsFromMethod();

            boolean result = true;

            // Check preconditions
            Set<Precondition> superPre = contractsUtils.getPreconditions(overridden.getElement());
            Set<Precondition> subPre = contractsUtils.getPreconditions(overrider.getElement());
            Set<Pair<JavaExpression, AnnotationMirror>> superPre2 =
                    parseAndLocalizeContracts(superPre, overridden);
            Set<Pair<JavaExpression, AnnotationMirror>> subPre2 =
                    parseAndLocalizeContracts(subPre, overrider);
            @SuppressWarnings("compilermessages")
            @CompilerMessageKey String premsg = "contracts.precondition." + msgKey + ".invalid";
            result &=
                    checkContractsSubset(overriderType, overriddenType, subPre2, superPre2, premsg);

            // Check postconditions
            Set<Postcondition> superPost =
                    contractsUtils.getPostconditions(overridden.getElement());
            Set<Postcondition> subPost = contractsUtils.getPostconditions(overrider.getElement());
            Set<Pair<JavaExpression, AnnotationMirror>> superPost2 =
                    parseAndLocalizeContracts(superPost, overridden);
            Set<Pair<JavaExpression, AnnotationMirror>> subPost2 =
                    parseAndLocalizeContracts(subPost, overrider);
            @SuppressWarnings("compilermessages")
            @CompilerMessageKey String postmsg = "contracts.postcondition." + msgKey + ".invalid";
            result &=
                    checkContractsSubset(
                            overriderType, overriddenType, superPost2, subPost2, postmsg);

            // Check conditional postconditions
            Set<ConditionalPostcondition> superCPost =
                    contractsUtils.getConditionalPostconditions(overridden.getElement());
            Set<ConditionalPostcondition> subCPost =
                    contractsUtils.getConditionalPostconditions(overrider.getElement());
            // consider only 'true' postconditions
            Set<Postcondition> superCPostTrue = filterConditionalPostconditions(superCPost, true);
            Set<Postcondition> subCPostTrue = filterConditionalPostconditions(subCPost, true);
            Set<Pair<JavaExpression, AnnotationMirror>> superCPostTrue2 =
                    parseAndLocalizeContracts(superCPostTrue, overridden);
            Set<Pair<JavaExpression, AnnotationMirror>> subCPostTrue2 =
                    parseAndLocalizeContracts(subCPostTrue, overrider);
            @SuppressWarnings("compilermessages")
            @CompilerMessageKey String posttruemsg = "contracts.conditional.postcondition.true." + msgKey + ".invalid";
            result &=
                    checkContractsSubset(
                            overriderType,
                            overriddenType,
                            superCPostTrue2,
                            subCPostTrue2,
                            posttruemsg);

            // consider only 'false' postconditions
            Set<Postcondition> superCPostFalse = filterConditionalPostconditions(superCPost, false);
            Set<Postcondition> subCPostFalse = filterConditionalPostconditions(subCPost, false);
            Set<Pair<JavaExpression, AnnotationMirror>> superCPostFalse2 =
                    parseAndLocalizeContracts(superCPostFalse, overridden);
            Set<Pair<JavaExpression, AnnotationMirror>> subCPostFalse2 =
                    parseAndLocalizeContracts(subCPostFalse, overrider);
            @SuppressWarnings("compilermessages")
            @CompilerMessageKey String postfalsemsg =
                    "contracts.conditional.postcondition.false." + msgKey + ".invalid";
            result &=
                    checkContractsSubset(
                            overriderType,
                            overriddenType,
                            superCPostFalse2,
                            subCPostFalse2,
                            postfalsemsg);
            return result;
        }

        /**
         * Issue a "methodref.receiver.invalid" or "methodref.receiver.bound.invalid" error if the
         * receiver for the method reference does not satisfy overriding rules.
         *
         * @return true if the override is legal
         */
        protected boolean checkMemberReferenceReceivers() {
            MemberReferenceTree memberTree = (MemberReferenceTree) overriderTree;
            // The kinds other than UNBOUND act like method invocations.
            AnnotatedTypeMirror receiverDecl;
            AnnotatedTypeMirror receiverArg;
            switch (MemberReferenceKind.getMemberReferenceKind(memberTree)) {
                case UNBOUND:
                    // This acts like a traditional override.
                    AnnotatedTypeMirror overriderReceiver = overrider.getReceiverType();
                    AnnotatedTypeMirror overriddenReceiver = overridden.getParameterTypes().get(0);
                    boolean unboundSuccess =
                            skipMethodReferenceReceiverSubtypeCheck(
                                            memberTree, overriderReceiver, overriddenReceiver)
                                    || typeHierarchy.isSubtype(
                                            overriddenReceiver, overriderReceiver);
                    if (!unboundSuccess) {
                        checker.reportError(
                                overriderTree,
                                "methodref.receiver.invalid",
                                overriderReceiver,
                                overriddenReceiver,
                                overriderType,
                                overrider,
                                overriddenType,
                                overridden);
                    }
                    return unboundSuccess;
                case SUPER:
                case BOUND:
                    // The type of the expression before ::.
                    receiverDecl = overrider.getReceiverType();
                    receiverArg = overriderType;
                    break;
                case IMPLICIT_INNER:
                    // JLS 15.13.1 "It is a compile-time error if the method reference expression is
                    // of the form ClassType :: [TypeArguments] new and a compile-time error would
                    // occur when determining an enclosing instance for ClassType as specified in
                    // 15.9.2 (treating the method reference expression as if it were an unqualified
                    // class instance creation expression)."

                    // So a member reference can only refer to an inner class constructor if a type
                    // that encloses the inner class can be found. So either "this" is that
                    // enclosing type or "this" has an enclosing type that is that type.
                    receiverDecl = overrider.getReceiverType();
                    receiverArg =
                            AnnotatedTypes.innermostEnclosingSubtype(
                                    atypeFactory.getSelfType(memberTree),
                                    receiverDecl.getUnderlyingType(),
                                    types);
                    if (receiverArg == null) {
                        throw new BugInCF(
                                "No enclosing instance of %s for %s", receiverDecl, memberTree);
                    }

                    break;
                case TOPLEVEL:
                case STATIC:
                case ARRAY_CTOR:
                default:
                    // Intentional fallthrough
                    // These don't have receivers
                    return true;
            }

            boolean success =
                    skipMethodReferenceReceiverSubtypeCheck(memberTree, receiverDecl, receiverArg)
                            || typeHierarchy.isSubtype(receiverArg, receiverDecl);
            if (!success) {
                checker.reportError(
                        overriderTree,
                        "methodref.receiver.bound.invalid",
                        receiverArg,
                        receiverDecl,
                        receiverArg,
                        overriderType,
                        overrider);
            }

            return success;
        }

        /**
         * Issue an "override.receiver.invalid" error if the receiver override is not valid.
         *
         * @return true if the override is legal
         */
        protected boolean checkReceiverOverride() {
            AnnotatedDeclaredType overriderReceiver = overrider.getReceiverType();
            AnnotatedDeclaredType overriddenReceiver = overridden.getReceiverType();
            // Check the receiver type.
            // isSubtype() requires its arguments to be actual subtypes with respect to the JLS, but
            // an overrider receiver is not a subtype of the overridden receiver.  So, check the
            // primary annotations and the type arguments separately.
            if (!isReceiverPrimaryOverrideValid(overriderReceiver, overriddenReceiver)
                    || !isReceiverTypeArgumentOverrideValid(
                            overriderReceiver, overriddenReceiver)) {
                FoundRequired pair = FoundRequired.of(overriderReceiver, overriddenReceiver);
                checker.reportError(
                        overriderTree,
                        "override.receiver.invalid",
                        pair.found,
                        pair.required,
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden);
                return false;
            }
            return true;
        }

        /**
         * Returns true if the primary annotations of the overrider's receiver accept every receiver
         * that the overridden method's receiver accepts.
         *
         * @param overriderReceiver the receiver of the overrider
         * @param overriddenReceiver the receiver of the overridden method
         * @return true if the primary annotations of the overrider's receiver are valid
         */
        private boolean isReceiverPrimaryOverrideValid(
                AnnotatedDeclaredType overriderReceiver, AnnotatedDeclaredType overriddenReceiver) {
            if (typeHierarchy.isSubtypeShallowEffective(overriddenReceiver, overriderReceiver)) {
                return true;
            }
            AnnotationMirrorSet declaredAnnos =
                    atypeFactory.getTypeDeclarationBounds(overriderType.getUnderlyingType());
            // All the type of an object must be no higher than its upper bound. So if the receiver
            // is annotated with the upper bound qualifiers, then the override is safe.
            return typeHierarchy.isSubtypeShallowEffective(overriderReceiver, declaredAnnos)
                    && typeHierarchy.isSubtypeShallowEffective(declaredAnnos, overriderReceiver);
        }

        /**
         * Returns true if the type arguments of the overrider's receiver accept every receiver that
         * the overridden method's receiver accepts.
         *
         * <p>Each type argument of the overrider's receiver and of its enclosing types is valid if
         * one of these holds:
         *
         * <ol>
         *   <li>It is a type variable that equals the same type argument of the type of this in the
         *       class that declares it, such as {@code E} in a receiver {@code Child<E> this}. The
         *       type of this, from {@link AnnotatedTypeFactory#getSelfType(TypeElement)}, accepts
         *       every instance of the class, so it cannot narrow the overridden receiver.
         *   <li>It equals the overridden receiver's type argument at every position that pins it,
         *       and at least one position does. For the receiver's own type arguments, a position
         *       of the overrider's class viewed as the overridden class, through every class in
         *       between, pins a type parameter if its argument is the type variable as in the type
         *       of this. An argument that differs from it, as {@code @NonNull E} or
         *       {@code @Nullable E} in {@code extends Parent<@NonNull E>} or {@code extends
         *       Parent<@Nullable E>} for a nullable {@code E}, does not pin {@code E}: the
         *       overridden receiver then constrains only that type, not {@code E}. This is
         *       conservative if no instance of the overrider's class is an instance of the
         *       overridden receiver's type, as for {@code Parent<@NonNull E>} and a class that
         *       extends {@code Parent<@Nullable E>}. For the type arguments of an enclosing type,
         *       the position of the type parameter in the overridden receiver's enclosing type of
         *       the same class pins it.
         * </ol>
         *
         * A type parameter that nothing pins is fixed by nothing, so any annotation on it that the
         * type of this does not have is a narrowing. An example is {@code F} in {@code Child<E, F>}
         * if that class extends {@code Parent<E>}. Primary annotations are not compared here; they
         * are checked by {@link #isReceiverPrimaryOverrideValid}.
         *
         * @param overriderReceiver the receiver of the overrider
         * @param overriddenReceiver the receiver of the overridden method
         * @return true if the type arguments of the overrider's receiver are valid
         */
        private boolean isReceiverTypeArgumentOverrideValid(
                AnnotatedDeclaredType overriderReceiver, AnnotatedDeclaredType overriddenReceiver) {
            // The overrider's class viewed as the overridden class, such as Parent<E>.
            AnnotatedDeclaredType seen =
                    AnnotatedTypes.asSuper(atypeFactory, overriderType, overriddenType);
            List<? extends AnnotatedTypeMirror> overriddenArgs =
                    overriddenReceiver.getTypeArguments();
            boolean isReceiver = true;
            for (AnnotatedDeclaredType type = overriderReceiver;
                    type != null;
                    type = type.getEnclosingType(), isReceiver = false) {
                TypeElement typeElt = (TypeElement) type.getUnderlyingType().asElement();
                List<? extends TypeParameterElement> params = typeElt.getTypeParameters();
                List<? extends AnnotatedTypeMirror> args = type.getTypeArguments();
                if (args.size() != params.size()) {
                    return false;
                }
                AnnotatedDeclaredType pinning =
                        isReceiver
                                ? seen
                                : AnnotatedTypes.enclosingTypeOfClass(
                                        overriddenReceiver.getEnclosingType(), typeElt);
                List<? extends AnnotatedTypeMirror> selfArgs =
                        atypeFactory.getSelfType(typeElt).getTypeArguments();
                for (int i = 0; i < args.size(); i++) {
                    AnnotatedTypeMirror arg = args.get(i);
                    if (isSelfTypeArgument(arg, params.get(i), selfArgs.get(i))) {
                        // The type of "this" accepts every instance of the class.
                        continue;
                    }
                    if (pinning == null) {
                        // Fixed by nothing: the overridden receiver has no counterpart.
                        return false;
                    }
                    List<? extends AnnotatedTypeMirror> pinningArgs = pinning.getTypeArguments();
                    boolean pinned = false;
                    for (int j = 0; j < pinningArgs.size(); j++) {
                        // In the extends or implements clause, only the type variable as in the
                        // type of this pins it: an argument such as `@NonNull X`, for a nullable X,
                        // constrains only `@NonNull X`.  An enclosing type is pinned positionally.
                        boolean pinsHere =
                                isReceiver
                                        ? isSelfTypeArgument(
                                                pinningArgs.get(j), params.get(i), selfArgs.get(i))
                                        : j == i;
                        if (pinsHere) {
                            pinned = true;
                            AnnotatedTypeMirror required =
                                    isReceiver ? overriddenArgs.get(j) : pinningArgs.get(j);
                            if (!isEqualType(arg, required)) {
                                return false;
                            }
                        }
                    }
                    if (!pinned) {
                        return false;
                    }
                }
            }
            return true;
        }

        /**
         * Returns true if the two types are subtypes of each other.
         *
         * @param type1 a type
         * @param type2 a type
         * @return true if the two types are equal
         */
        private boolean isEqualType(AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
            return typeHierarchy.isSubtype(type1, type2) && typeHierarchy.isSubtype(type2, type1);
        }

        /**
         * Returns true if {@code typeArg} is the type variable for {@code param} as it is in the
         * type of this, {@code selfArg}: a primary annotation that differs from that of {@code
         * selfArg}, as in {@code @NonNull E} for a nullable {@code E}, makes it a different type.
         *
         * @param typeArg a type argument
         * @param param a type parameter
         * @param selfArg the type argument for {@code param} in the type of this
         * @return true if {@code typeArg} is the type variable for {@code param} as in the type of
         *     this
         */
        private boolean isSelfTypeArgument(
                AnnotatedTypeMirror typeArg,
                TypeParameterElement param,
                AnnotatedTypeMirror selfArg) {
            return typeArg.getKind() == TypeKind.TYPEVAR
                    && ((AnnotatedTypeVariable) typeArg)
                            .getUnderlyingType()
                            .asElement()
                            .equals(param)
                    && isEqualType(typeArg, selfArg);
        }

        /**
         * Checks that the overrider's parameter types are supertypes of the overridden method's
         * parameter types, after the overridden parameter types are adapted to the overriding
         * method's type parameters as in JLS 8.4.4.
         *
         * @return true if the overrider's parameter types are valid
         */
        private boolean checkParameters() {
            List<AnnotatedTypeMirror> overriddenParams =
                    AnnotatedTypes.overriddenParameters(overriderTree, overridden);
            List<AnnotatedTypeMirror> overriderParams =
                    AnnotatedTypes.overriderParameters(
                            overriderTree, overrider, overriddenParams, overridden);

            List<AnnotatedTypeMirror> adaptedParams = new ArrayList<>(overriddenParams.size());
            for (AnnotatedTypeMirror overriddenParam : overriddenParams) {
                adaptedParams.add(adaptToOverrider(overriddenParam));
            }
            overriddenParams = adaptedParams;

            boolean result = true;
            for (int i = 0; i < overriderParams.size(); ++i) {
                AnnotatedTypeMirror capturedParam =
                        atypeFactory.applyCaptureConversion(overriddenParams.get(i));
                boolean success =
                        isParameterOverrideValid(
                                capturedParam, overriddenParams.get(i), overriderParams.get(i));
                checkParametersMsg(success, i, overriderParams, overriddenParams);
                result &= success;
            }
            return result;
        }

        /**
         * Returns true if {@code overriderParam} is an acceptable override of {@code
         * overriddenParam} (after {@code capturedOverriddenParam}, the capture-converted form of
         * {@code overriddenParam}, has been computed).
         *
         * <p>The default implementation requires contravariance: {@code capturedOverriddenParam}
         * must be a subtype of {@code overriderParam}, or -- as a fallback for corresponding type
         * variables declared by the overriding and overridden methods themselves, where a direct
         * subtype check can fail even though the override is valid -- {@code overriddenParam} must
         * be {@linkplain #testTypevarContainment(AnnotatedTypeMirror, AnnotatedTypeMirror)
         * contained by} {@code overriderParam}. A checker that requires parameter
         * <em>invariance</em> for overrides (both directions must be subtypes) should override this
         * method to also require the reverse: {@code typeHierarchy.isSubtype(overriderParam,
         * capturedOverriddenParam)}, falling back to {@code testTypevarContainment(overriderParam,
         * overriddenParam)} for the same reason the default implementation does in the forward
         * direction.
         *
         * @param capturedOverriddenParam the capture-converted overridden parameter type
         * @param overriddenParam the (uncaptured) overridden parameter type, used by the
         *     type-variable containment fallback
         * @param overriderParam the overriding parameter type
         * @return true if the override is compatible for this parameter
         */
        protected boolean isParameterOverrideValid(
                AnnotatedTypeMirror capturedOverriddenParam,
                AnnotatedTypeMirror overriddenParam,
                AnnotatedTypeMirror overriderParam) {
            if (typeHierarchy.isSubtype(capturedOverriddenParam, overriderParam)) {
                return true;
            }
            return testTypevarContainment(overriddenParam, overriderParam);
        }

        /**
         * Prints a debugging message (if {@code showchecks} is set) and, if {@code success} is
         * false, reports an {@code override.param.invalid} or {@code methodref.param.invalid} error
         * for the parameter at {@code index}.
         *
         * @param success whether the parameter at {@code index} is a valid override
         * @param index the index, into {@code overriderParams} and {@code overriddenParams}, of the
         *     parameter to report on
         * @param overriderParams the parameter types of the overriding method
         * @param overriddenParams the parameter types of the overridden method
         */
        private void checkParametersMsg(
                boolean success,
                int index,
                List<AnnotatedTypeMirror> overriderParams,
                List<AnnotatedTypeMirror> overriddenParams) {
            if (success && !showchecks) {
                return;
            }

            String msgKey =
                    isMethodReference ? "methodref.param.invalid" : "override.param.invalid";
            Tree posTree =
                    overriderTree instanceof MethodTree
                            ? ((MethodTree) overriderTree).getParameters().get(index)
                            : overriderTree;

            if (showchecks) {
                System.out.printf(
                        " %s (at %s):%n"
                                + "     overrider: %s %s (parameter %d type %s)%n"
                                + "    overridden: %s %s"
                                + " (parameter %d type %s)%n",
                        (success
                                ? "success: overridden parameter type is subtype of overriding"
                                : "FAILURE: overridden parameter type is not subtype of overriding"),
                        fileAndLineNumber(posTree),
                        overrider,
                        overriderType,
                        index,
                        overriderParams.get(index).toString(),
                        overridden,
                        overriddenType,
                        index,
                        overriddenParams.get(index).toString());
            }
            if (!success) {
                FoundRequired pair =
                        FoundRequired.of(overriderParams.get(index), overriddenParams.get(index));
                // For a method reference to a varargs method, overriderParams has the varargs
                // parameter expanded to the parameters of the function type, so an index past the
                // declared parameters is that of the varargs parameter.
                List<? extends VariableElement> declaredParams =
                        overrider.getElement().getParameters();
                VariableElement param =
                        declaredParams.get(Math.min(index, declaredParams.size() - 1));
                checker.reportError(
                        posTree,
                        msgKey,
                        param.toString(),
                        pair.found,
                        pair.required,
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden);
            }
        }

        /**
         * Checks that each of the overriding method's own type parameters is an acceptable override
         * of the corresponding type parameter of the overridden method, per {@link
         * #isTypeParameterBoundOverrideValid}, and issues an error for each one that is not.
         *
         * <p>Corresponds positionally, like {@link #checkParameters}: the type parameter at index
         * {@code i} of the overrider is compared against the type parameter at index {@code i} of
         * the overridden method, for as many indices as both declare.
         *
         * <p>Method references are exempt. Both sides can have non-empty type-parameter lists there
         * -- a method reference to a generic method, bound to a generic functional interface
         * method, has them on both sides (see {@code
         * checker/tests/nullness/java8/methodref/TestGenFunc.java}) -- so the early return below is
         * load-bearing, not merely defensive. Those two lists are not two declarations of one
         * overridable method: the referenced method's type parameters are instantiated at the
         * method reference, so the position-independent containment rule this check applies does
         * not carry over. There is also no type-parameter tree to report on, which is why {@link
         * #checkTypeParameterBoundsMsg} can cast {@code overriderTree} to a {@code MethodTree}.
         *
         * <p>As in JLS 8.4.4, the overridden signature is adapted to the overriding method's type
         * parameters before it is compared: the overriding method's type variables are substituted
         * for the overridden method's in the overridden bounds, as in {@link #checkParameters} and
         * {@link #checkReturn} for the parameter and return types. An F-bound such as {@code <T
         * extends Comparable<T>>}, or a bound that names another type parameter of the method,
         * would otherwise compare two distinct type variables.
         *
         * @return true if every type-parameter bound is compatible
         */
        private boolean checkTypeParameterBounds() {
            if (isMethodReference) {
                return true;
            }
            List<AnnotatedTypeVariable> overriderTypeVars = overrider.getTypeVariables();
            List<AnnotatedTypeVariable> overriddenTypeVars = overridden.getTypeVariables();
            int count = Math.min(overriderTypeVars.size(), overriddenTypeVars.size());
            if (count == 0) {
                return true;
            }
            List<AnnotatedTypeVariable> adaptedTypeVars =
                    new ArrayList<>(overriddenTypeVars.size());
            for (AnnotatedTypeVariable overriddenTypeVar : overriddenTypeVars) {
                AnnotatedTypeVariable adapted = overriddenTypeVar.shallowCopy();
                adapted.setUpperBound(adaptToOverrider(overriddenTypeVar.getUpperBound()));
                adapted.setLowerBound(adaptToOverrider(overriddenTypeVar.getLowerBound()));
                adaptedTypeVars.add(adapted);
            }
            overriddenTypeVars = adaptedTypeVars;
            boolean result = true;
            for (int i = 0; i < count; i++) {
                boolean success =
                        isTypeParameterBoundOverrideValid(
                                overriddenTypeVars.get(i), overriderTypeVars.get(i));
                checkTypeParameterBoundsMsg(success, i, overriderTypeVars, overriddenTypeVars);
                result &= success;
            }
            return result;
        }

        /**
         * Returns true if {@code overriderTypeVar}'s declared bound is an acceptable override of
         * {@code overriddenTypeVar}'s declared bound.
         *
         * <p>"Declared bound" means both {@link AnnotatedTypeVariable#getUpperBound()} and {@link
         * AnnotatedTypeVariable#getLowerBound()}: ordinary Java syntax only lets a type parameter
         * declaration write an upper bound (the {@code extends} clause), but the Checker Framework
         * additionally lets a checker's type system give meaning to the annotation written directly
         * on the type variable itself (as in {@code <@A T extends @B Object>}), which applies to
         * the lower bound -- see the manual section "Syntax for upper and lower bounds". An
         * override of this method should compare whichever of the two bounds its type system
         * attaches enforceable meaning to.
         *
         * <p>The overriding method's body is type-checked once, generically, against its own
         * declared bounds: it may consume a value of the type parameter as its upper bound, and
         * produce one from its lower bound. Both must remain valid for every instantiation the
         * overridden declaration permits, so the default implementation requires {@code
         * overriderTypeVar}'s bound range to contain {@code overriddenTypeVar}'s: {@code
         * overriddenTypeVar}'s upper bound must be a subtype of {@code overriderTypeVar}'s (per
         * {@link #typeHierarchy}), and {@code overriderTypeVar}'s lower bound must be a subtype of
         * {@code overriddenTypeVar}'s. This holds regardless of whether, or where, the type
         * parameter is used in the method's parameter or return types.
         *
         * <p>Ordinary Java places no constraint here beyond erasure compatibility, which javac
         * itself already enforces (in particular, javac requires two overriding declarations'
         * bounds to be identical up to erasure); this default only rejects an override when a
         * checker's type system attaches enforceable meaning to a qualifier that differs between
         * the two bounds.
         *
         * @param overriddenTypeVar the corresponding type parameter of the overridden method
         * @param overriderTypeVar the type parameter of the overriding method
         * @return true if the override is compatible for this type parameter's bound
         */
        protected boolean isTypeParameterBoundOverrideValid(
                AnnotatedTypeVariable overriddenTypeVar, AnnotatedTypeVariable overriderTypeVar) {
            return typeHierarchy.isSubtype(
                            overriddenTypeVar.getUpperBound(), overriderTypeVar.getUpperBound())
                    && typeHierarchy.isSubtype(
                            overriderTypeVar.getLowerBound(), overriddenTypeVar.getLowerBound());
        }

        /**
         * Issues an {@code override.typaram.invalid} error for the type parameter at {@code index}
         * if {@code success} is false.
         *
         * @param success whether the type parameter at {@code index} is a valid override
         * @param index the index, into {@code overriderTypeVars} and {@code overriddenTypeVars}, of
         *     the type parameter to report on
         * @param overriderTypeVars the type parameters of the overriding method
         * @param overriddenTypeVars the type parameters of the overridden method
         */
        private void checkTypeParameterBoundsMsg(
                boolean success,
                int index,
                List<AnnotatedTypeVariable> overriderTypeVars,
                List<AnnotatedTypeVariable> overriddenTypeVars) {
            if (success && !showchecks) {
                return;
            }
            AnnotatedTypeVariable overriderTypeVar = overriderTypeVars.get(index);
            AnnotatedTypeVariable overriddenTypeVar = overriddenTypeVars.get(index);
            // isTypeParameterBoundOverrideValid may have compared the upper bound, the lower
            // bound, or both -- report both here so the message is accurate either way.
            AnnotatedTypeParameterBounds overriderBounds =
                    new AnnotatedTypeParameterBounds(
                            overriderTypeVar.getUpperBound(), overriderTypeVar.getLowerBound());
            AnnotatedTypeParameterBounds overriddenBounds =
                    new AnnotatedTypeParameterBounds(
                            overriddenTypeVar.getUpperBound(), overriddenTypeVar.getLowerBound());
            // checkTypeParameterBounds returns early for a method reference, so overriderTree is
            // always a MethodTree here.
            Tree posTree = ((MethodTree) overriderTree).getTypeParameters().get(index);

            if (showchecks) {
                System.out.printf(
                        " %s (at %s):%n"
                                + "     overrider: %s %s (type parameter %d bound %s)%n"
                                + "    overridden: %s %s"
                                + " (type parameter %d bound %s)%n",
                        (success
                                ? "success: overriding type parameter bound is compatible with overridden"
                                : "FAILURE: overriding type parameter bound is not compatible with"
                                        + " overridden"),
                        fileAndLineNumber(posTree),
                        overrider,
                        overriderType,
                        index,
                        overriderBounds,
                        overridden,
                        overriddenType,
                        index,
                        overriddenBounds);
            }
            if (!success) {
                FoundRequired pair = FoundRequired.of(overriderBounds, overriddenBounds);
                checker.reportError(
                        posTree,
                        "override.typaram.invalid",
                        overriderTypeVar.getUnderlyingType().asElement().getSimpleName(),
                        pair.found,
                        pair.required,
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden);
            }
        }

        /**
         * Returns true if the return type of the overriding method is a subtype of the return type
         * of the overridden method, after the overridden return type is adapted to the overriding
         * method's type parameters as in JLS 8.4.4.
         *
         * @return true if the return type is correct
         */
        private boolean checkReturn() {
            if ((overriderReturnType.getKind() == TypeKind.VOID)) {
                // Nothing to check.
                return true;
            }
            AnnotatedTypeMirror adaptedReturnType = adaptToOverrider(overriddenReturnType);
            boolean success = isReturnOverrideValid(adaptedReturnType, overriderReturnType);

            checkReturnMsg(success, adaptedReturnType);
            return success;
        }

        /**
         * Returns true if {@code actualReturnType} is an acceptable override of {@code
         * requiredReturnType}.
         *
         * <p>The default implementation requires covariance: {@code actualReturnType} must be a
         * subtype of {@code requiredReturnType}, or -- as a fallback for corresponding type
         * variables declared by the overriding and overridden methods themselves, where a direct
         * subtype check can fail even though the override is valid -- {@code actualReturnType} must
         * {@linkplain #testTypevarContainment(AnnotatedTypeMirror, AnnotatedTypeMirror) contain}
         * {@code requiredReturnType}: the overriding occurrence's bound range must contain the
         * overridden one's, the same direction {@link
         * OverrideChecker#isTypeParameterBoundOverrideValid} requires for the type parameter's own
         * declared bound, and for the same reason -- an override may widen a return occurrence's
         * upper bound, because what a body can manufacture as a fresh value of the type variable is
         * governed by the occurrence's <em>lower</em> bound, which containment does not let the
         * override widen. Widening the upper bound only makes the body more conservative about
         * values it was handed.
         *
         * @param requiredReturnType the return type of the overridden method
         * @param actualReturnType the return type of the overriding method
         * @return true if the override is compatible for the return type
         */
        protected boolean isReturnOverrideValid(
                AnnotatedTypeMirror requiredReturnType, AnnotatedTypeMirror actualReturnType) {
            if (typeHierarchy.isSubtype(actualReturnType, requiredReturnType)) {
                return true;
            }
            return testTypevarContainment(requiredReturnType, actualReturnType);
        }

        /**
         * Issue an error message or log message about checking an overriding return type.
         *
         * @param success true if the check succeeded
         * @param adaptedReturnType the return type of the overridden method, adapted to the
         *     overriding method's type parameters
         */
        private void checkReturnMsg(boolean success, AnnotatedTypeMirror adaptedReturnType) {
            if (success && !showchecks) {
                return;
            }

            String msgKey =
                    isMethodReference ? "methodref.return.invalid" : "override.return.invalid";
            Tree posTree =
                    overriderTree instanceof MethodTree
                            ? ((MethodTree) overriderTree).getReturnType()
                            : overriderTree;
            // The return type of a MethodTree is null for a constructor.
            if (posTree == null) {
                posTree = overriderTree;
            }

            if (showchecks) {
                System.out.printf(
                        " %s (at %s):%n"
                                + "     overrider: %s %s (return type %s)%n"
                                + "    overridden: %s %s (return type %s)%n",
                        (success
                                ? "success: overriding return type is subtype of overridden"
                                : "FAILURE: overriding return type is not subtype of overridden"),
                        fileAndLineNumber(posTree),
                        overrider,
                        overriderType,
                        overrider.getReturnType().toString(),
                        overridden,
                        overriddenType,
                        adaptedReturnType.toString());
            }
            if (!success) {
                FoundRequired pair = FoundRequired.of(overriderReturnType, adaptedReturnType);
                checker.reportError(
                        posTree,
                        msgKey,
                        pair.found,
                        pair.required,
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden);
            }
        }
    }

    /**
     * Filters the set of conditional postconditions to return only those whose annotation result
     * value matches the value of the given boolean {@code b}. For example, if {@code b == true},
     * then the following {@code @EnsuresNonNullIf} conditional postcondition would match:<br>
     * {@code @EnsuresNonNullIf(expression="#1", result=true)}<br>
     * {@code boolean equals(@Nullable Object o)}
     *
     * @param conditionalPostconditions each is a ConditionalPostcondition
     * @param b the value required for the {@code result} element
     * @return all the given conditional postconditions whose {@code result} is {@code b}
     */
    private Set<Postcondition> filterConditionalPostconditions(
            Set<ConditionalPostcondition> conditionalPostconditions, boolean b) {
        if (conditionalPostconditions.isEmpty()) {
            return Collections.emptySet();
        }

        Set<Postcondition> result =
                ArraySet.newArraySetOrLinkedHashSet(conditionalPostconditions.size());
        for (Contract c : conditionalPostconditions) {
            ConditionalPostcondition p = (ConditionalPostcondition) c;
            if (p.resultValue == b) {
                result.add(
                        new Postcondition(p.expressionString, p.annotation, p.contractAnnotation));
            }
        }
        return result;
    }

    /**
     * Checks that {@code mustSubset} is a subset of {@code set} in the following sense: For every
     * expression in {@code mustSubset} there must be the same expression in {@code set}, with the
     * same (or a stronger) annotation.
     *
     * <p>This uses field {@link #methodTree} to determine where to issue an error message.
     *
     * @param overriderType the subtype
     * @param overriddenType the supertype
     * @param mustSubset annotations that should be weaker
     * @param set annotations that should be stronger
     * @param messageKey message key for error messages
     * @return whether the contracts are subsets
     */
    private boolean checkContractsSubset(
            AnnotatedTypeMirror overriderType,
            AnnotatedDeclaredType overriddenType,
            Set<Pair<JavaExpression, AnnotationMirror>> mustSubset,
            Set<Pair<JavaExpression, AnnotationMirror>> set,
            @CompilerMessageKey String messageKey) {
        boolean result = true;
        for (Pair<JavaExpression, AnnotationMirror> weak : mustSubset) {
            JavaExpression jexpr = weak.first;
            boolean found = false;

            for (Pair<JavaExpression, AnnotationMirror> strong : set) {
                // are we looking at a contract of the same receiver?
                if (jexpr.equals(strong.first)) {
                    // check subtyping relationship of annotations
                    TypeMirror jexprTM = jexpr.getType();
                    if (qualHierarchy.isSubtypeShallow(
                            strong.second, jexprTM, weak.second, jexprTM)) {
                        found = true;
                        break;
                    }
                }
            }

            if (!found) {
                result = false;

                String overriddenTypeString =
                        overriddenType.getUnderlyingType().asElement().toString();
                String overriderTypeString;
                if (overriderType.getKind() == TypeKind.DECLARED) {
                    DeclaredType overriderTypeMirror =
                            ((AnnotatedDeclaredType) overriderType).getUnderlyingType();
                    overriderTypeString = overriderTypeMirror.asElement().toString();
                } else {
                    overriderTypeString = overriderType.toString();
                }

                // weak.second is the AnnotationMirror that is too strong.  It might be from the
                // precondition or the postcondition.

                // These are the annotations that are too weak.
                StringJoiner strongRelevantAnnos =
                        new StringJoiner(" ").setEmptyValue("no information");
                for (Pair<JavaExpression, AnnotationMirror> strong : set) {
                    if (jexpr.equals(strong.first)) {
                        strongRelevantAnnos.add(strong.second.toString());
                    }
                }

                Object overriddenAnno;
                Object overriderAnno;
                if (messageKey.contains(".precondition.")) {
                    overriddenAnno = strongRelevantAnnos;
                    overriderAnno = weak.second;
                } else {
                    overriddenAnno = weak.second;
                    overriderAnno = strongRelevantAnnos;
                }

                checker.reportError(
                        methodTree,
                        messageKey,
                        jexpr,
                        methodTree.getName(),
                        overriddenTypeString,
                        overriddenAnno,
                        overriderTypeString,
                        overriderAnno);
            }
        }
        return result;
    }

    /**
     * Localizes some contracts -- that is, viewpoint-adapts them to some method body, according to
     * the value of {@link #methodTree}.
     *
     * <p>The input is a set of {@link Contract}s, each of which contains an expression string and
     * an annotation. In a {@link Contract}, Java expressions are exactly as written in source code,
     * not standardized or viewpoint-adapted.
     *
     * <p>The output is a set of pairs of {@link JavaExpression} (parsed expression string) and
     * standardized annotation (with respect to the path of {@link #methodTree}. This method
     * discards any contract whose expression cannot be parsed into a JavaExpression.
     *
     * @param contractSet a set of contracts
     * @param methodType the type of the method that the contracts are for
     * @return pairs of (expression, AnnotationMirror), which are localized contracts
     */
    private Set<Pair<JavaExpression, AnnotationMirror>> parseAndLocalizeContracts(
            Set<? extends Contract> contractSet, AnnotatedExecutableType methodType) {
        if (contractSet.isEmpty()) {
            return Collections.emptySet();
        }

        // This is the path to a place where the contract is being used, which might or might not be
        // where the contract was defined.  For example, methodTree might be an overriding
        // definition, and the contract might be for a superclass.
        MethodTree methodTree = this.methodTree;
        // The `this` of the class of methodTree, for a contract of an overridden method.
        ThisReference thisOfMethodTree =
                new ThisReference(
                        ElementUtils.enclosingTypeElement(
                                        TreeUtils.elementFromDeclaration(methodTree))
                                .asType());

        StringToJavaExpression stringToJavaExpr =
                expression -> {
                    JavaExpression javaExpr =
                            StringToJavaExpression.atMethodDecl(
                                    expression, methodType.getElement(), checker);
                    // methodType.getElement() is not necessarily the same method as methodTree, so
                    // viewpoint-adapt it to methodTree.
                    return ViewpointAdaptJavaExpression.viewpointAdapt(
                            javaExpr.atMethodBody(methodTree),
                            thisOfMethodTree,
                            null,
                            ElementUtils.enclosingTypeElement(methodType.getElement()));
                };

        Set<Pair<JavaExpression, AnnotationMirror>> result =
                ArraySet.newArraySetOrHashSet(contractSet.size());
        for (Contract p : contractSet) {
            String expressionString = p.expressionString;
            AnnotationMirror annotation =
                    p.viewpointAdaptDependentTypeAnnotation(
                            atypeFactory, stringToJavaExpr, methodTree);
            JavaExpression exprJe;
            try {
                // TODO: currently, these expressions are parsed many times.
                // This could be optimized to store the result the first time.
                // (same for other annotations)
                exprJe = stringToJavaExpr.toJavaExpression(expressionString);
            } catch (JavaExpressionParseException e) {
                // report errors here
                checker.report(methodTree, new DiagMessage(e));
                continue;
            }
            result.add(Pair.of(exprJe, annotation));
        }
        return result;
    }

    /**
     * Call this only when the current path is an identifier.
     *
     * @return the enclosing member select, or null if the identifier is not the field in a member
     *     selection
     */
    protected @Nullable MemberSelectTree enclosingMemberSelect() {
        TreePath path = this.getCurrentPath();
        assert path.getLeaf() instanceof IdentifierTree
                : "expected identifier, found: " + path.getLeaf();
        if (path.getParentPath().getLeaf() instanceof MemberSelectTree) {
            return (MemberSelectTree) path.getParentPath().getLeaf();
        } else {
            return null;
        }
    }

    /**
     * Returns the statement that encloses the given one.
     *
     * @param tree an AST node that is on the current path
     * @return the statement that encloses the given one
     */
    protected @Nullable Tree enclosingStatement(@FindDistinct Tree tree) {
        TreePath path = this.getCurrentPath();
        while (path != null && path.getLeaf() != tree) {
            path = path.getParentPath();
        }

        if (path != null) {
            return path.getParentPath().getLeaf();
        } else {
            return null;
        }
    }

    @Override
    public Void visitIdentifier(IdentifierTree tree, Void p) {
        checkAccess(tree, p);
        checkFieldAccessIsExpressible(tree);
        return super.visitIdentifier(tree, p);
    }

    @Override
    public Void visitMemberSelect(MemberSelectTree tree, Void p) {
        checkFieldAccessIsExpressible(tree);
        return super.visitMemberSelect(tree, p);
    }

    /**
     * If {@code tree} is an access of an instance field, reports an error for each dependent type
     * annotation in its type that cannot be expressed at {@code tree}, for example because the
     * class of the receiver hides the member that the annotation names. Two such annotations are
     * not known to denote the same expression, but are equal.
     *
     * @param tree an expression; the leaf of the current path
     */
    private void checkFieldAccessIsExpressible(ExpressionTree tree) {
        DependentTypesHelper dependentTypesHelper = atypeFactory.getDependentTypesHelper();
        if (!dependentTypesHelper.hasDependentAnnotations()) {
            return;
        }
        VariableElement field = TreeUtils.asFieldAccess(tree);
        if (field == null
                || ElementUtils.isStatic(field)
                || InternalUtils.isThisName(field.getSimpleName())
                || InternalUtils.isSuperName(field.getSimpleName())) {
            return;
        }
        boolean isAssigned = isAssignedTo(tree);
        dependentTypesHelper.checkFieldAccessForInexpressibleExpressions(
                () ->
                        isAssigned
                                ? atypeFactory.getAnnotatedTypeLhs(tree)
                                : atypeFactory.getAnnotatedType(tree),
                tree,
                isAssigned);
    }

    /**
     * Returns true if the current path, which ends in {@code tree}, assigns to {@code tree}: by an
     * assignment, a compound assignment, or an increment or decrement.
     *
     * @param tree the leaf of the current path
     * @return true if the current path assigns to {@code tree}
     */
    @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
    private boolean isAssignedTo(ExpressionTree tree) {
        TreePath parentPath = getCurrentPath().getParentPath();
        Tree parent = parentPath.getLeaf();
        while (parent instanceof ParenthesizedTree) {
            tree = (ExpressionTree) parent;
            parentPath = parentPath.getParentPath();
            parent = parentPath.getLeaf();
        }
        if (parent instanceof AssignmentTree) {
            return ((AssignmentTree) parent).getVariable() == tree;
        } else if (parent instanceof CompoundAssignmentTree) {
            return ((CompoundAssignmentTree) parent).getVariable() == tree;
        } else if (parent instanceof UnaryTree) {
            switch (parent.getKind()) {
                case PREFIX_INCREMENT:
                case PREFIX_DECREMENT:
                case POSTFIX_INCREMENT:
                case POSTFIX_DECREMENT:
                    return true;
                default:
                    return false;
            }
        }
        return false;
    }

    /**
     * Issues an error if access is not allowed, based on an {@code @Unused} annotation.
     *
     * @param identifierTree the identifier being accessed; the method does nothing if it is not a
     *     field
     * @param p ignored
     */
    protected void checkAccess(IdentifierTree identifierTree, Void p) {
        MemberSelectTree memberSel = enclosingMemberSelect();
        ExpressionTree tree;
        Element elem;

        if (memberSel == null) {
            tree = identifierTree;
            elem = TreeUtils.elementFromUse(identifierTree);
        } else {
            tree = memberSel;
            elem = TreeUtils.elementFromUse(memberSel);
        }

        if (elem == null || !elem.getKind().isField()) {
            return;
        }

        AnnotatedTypeMirror receiver = atypeFactory.getReceiverType(tree);

        checkAccessAllowed(elem, receiver, tree);
    }

    /**
     * Issues an error if access not allowed, based on an @Unused annotation.
     *
     * @param field the field to be accessed, whose declaration might be annotated by @Unused. It
     *     can also be (for example) {@code this}, in which case {@code receiverType} is null.
     * @param receiverType the type of the expression whose field is accessed; null if the field is
     *     static
     * @param accessTree the access expression
     */
    protected void checkAccessAllowed(
            Element field,
            @Nullable AnnotatedTypeMirror receiverType,
            @FindDistinct ExpressionTree accessTree) {
        // @Unused is conditioned on the type qualifier of the receiver, so a static field (which
        // has no receiver) cannot trigger an access violation.
        if (receiverType == null) {
            return;
        }
        AnnotationMirror unused = atypeFactory.getDeclAnnotation(field, Unused.class);
        if (unused == null) {
            return;
        }

        String when =
                AnnotationUtils.getElementValueClassName(unused, unusedWhenElement).toString();

        // TODO: Don't just look at the receiver type, but at the declaration annotations on the
        // receiver.  (That will enable handling type annotations that are not part of the type
        // system being checked.)

        // TODO: This requires exactly the same type qualifier, but it should permit subqualifiers.
        if (!AnnotationUtils.containsSameByName(receiverType.getAnnotations(), when)) {
            return;
        }

        Tree tree = this.enclosingStatement(accessTree);

        if (tree != null
                && tree instanceof AssignmentTree
                && ((AssignmentTree) tree).getVariable() == accessTree
                && TreeUtils.withoutParens(((AssignmentTree) tree).getExpression()).getKind()
                        == Tree.Kind.NULL_LITERAL) {
            // Assigning unused to null is OK.
            return;
        }

        checker.reportError(accessTree, "unallowed.access", field, receiverType);
    }

    /**
     * Tests that the qualifiers present on {@code useType} are valid qualifiers, given the
     * qualifiers on the declaration of the type, {@code declarationType}.
     *
     * <p>The check is shallow, as it does not descend into generic or array types (i.e. only
     * performing the validity check on the raw type or outermost array dimension). {@link
     * BaseTypeVisitor#validateTypeOf(Tree)} would call this for each type argument or array
     * dimension separately.
     *
     * <p>In most cases, {@code useType} simply needs to be a subtype of {@code declarationType}. If
     * a type system makes exceptions to this rule, its implementation should override this method.
     *
     * <p>This method is not called if {@link
     * BaseTypeValidator#shouldCheckTopLevelDeclaredOrPrimitiveType(AnnotatedTypeMirror, Tree)}
     * returns false -- by default, it is not called on the top level for locals and expressions. To
     * enforce a type validity property everywhere, override methods such as {@link
     * BaseTypeValidator#visitDeclared} rather than this method.
     *
     * @param declarationType the type of the class (TypeElement)
     * @param useType the use of the class (instance type)
     * @param tree the tree where the type is used
     * @return true if the useType is a valid use of elemType
     */
    public boolean isValidUse(
            AnnotatedDeclaredType declarationType, AnnotatedDeclaredType useType, Tree tree) {
        // Don't use isSubtype(ATM, ATM) because it will return false if the types have qualifier
        // parameters.
        AnnotationMirrorSet tops = qualHierarchy.getTopAnnotations();
        AnnotationMirrorSet upperBounds = atypeFactory.getTypeDeclarationBoundsFromUse(useType);

        for (AnnotationMirror top : tops) {
            AnnotationMirror upperBound = qualHierarchy.findAnnotationInHierarchy(upperBounds, top);
            if (!typeHierarchy.isSubtypeShallowEffective(useType, upperBound)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tests that the qualifiers present on the primitive type are valid.
     *
     * @param type the use of the primitive type
     * @param tree the tree where the type is used
     * @return true if the type is a valid use of the primitive type
     */
    public boolean isValidUse(AnnotatedPrimitiveType type, Tree tree) {
        AnnotationMirrorSet bounds =
                atypeFactory.getTypeDeclarationBounds(type.getUnderlyingType());
        return typeHierarchy.isSubtypeShallowEffective(type, bounds);
    }

    /**
     * Tests that the qualifiers present on the array type are valid. This method will be invoked
     * for each array level independently, i.e. this method only needs to check the top-level
     * qualifiers of an array.
     *
     * @param type the array type use
     * @param tree the tree where the type is used
     * @return true if the type is a valid array type
     */
    public boolean isValidUse(AnnotatedArrayType type, Tree tree) {
        AnnotationMirrorSet bounds =
                atypeFactory.getTypeDeclarationBounds(type.getUnderlyingType());
        return typeHierarchy.isSubtypeShallowEffective(type, bounds);
    }

    /**
     * Returns the type parameters of the classes that enclose {@code element}.
     *
     * @param element a method or constructor
     * @return the type parameters of the classes that enclose {@code element}
     */
    private static List<TypeVariable> enclosingClassTypeVariables(Element element) {
        List<TypeVariable> typeVars = new ArrayList<>();
        for (Element e = element.getEnclosingElement(); e != null; e = e.getEnclosingElement()) {
            if (e instanceof TypeElement) {
                for (TypeParameterElement typeParam : ((TypeElement) e).getTypeParameters()) {
                    typeVars.add((TypeVariable) typeParam.asType());
                }
            }
        }
        return typeVars;
    }

    /**
     * Validates the explicit type arguments of a method or constructor invocation or of a method
     * reference, as {@code G<@Nullable String>} in {@code this.<G<@Nullable String>>m()}, like
     * other written types. That they are within the bounds of the type parameters of the method or
     * constructor is checked separately.
     *
     * <p>This is done even if {@link #shouldSkipUses} skips the invoked method: the type arguments
     * are written in the code being checked, as is the type of a cast in an argument.
     *
     * <p>An expression in a dependent type annotation of a type argument, as {@code map} in {@code
     * this.<@KeyFor("map") String>m()}, is reported if it cannot be parsed at {@code tree}.
     *
     * @param tree the method or constructor invocation or the method reference
     * @param typeArgs the explicit type arguments, possibly empty, or null for a method reference
     *     without them
     */
    private void validateExplicitTypeArguments(
            ExpressionTree tree, @Nullable List<? extends Tree> typeArgs) {
        if (typeArgs == null) {
            return;
        }
        DependentTypesHelper dependentTypesHelper = atypeFactory.getDependentTypesHelper();
        boolean hasDependentAnnotations = dependentTypesHelper.hasDependentAnnotations();
        for (Tree typeArg : typeArgs) {
            validateTypeOf(typeArg);
            if (hasDependentAnnotations) {
                AnnotatedTypeMirror type = atypeFactory.getAnnotatedTypeFromTypeTree(typeArg);
                dependentTypesHelper.atExpression(type, tree);
                dependentTypesHelper.checkTypeForErrorExpressions(type, typeArg);
            }
        }
    }

    /**
     * Returns true if the tree expressed by the passed type tree is a valid type, and emits an
     * error if that is not the case (e.g. '@Mutable String'). If the tree is a method or
     * constructor, check the return type.
     *
     * <p>A tree is validated at most once: a later call for the same tree, as for a cast that is
     * the right-hand side of an assignment, returns the earlier result and does not report the
     * errors again.
     *
     * @param tree the AST type supplied by the user
     * @return true if the tree is a valid type
     */
    public boolean validateTypeOf(Tree tree) {
        Boolean previous = validatedTypes.get(tree);
        if (previous != null) {
            return previous;
        }
        boolean valid = validateTypeOfUncached(tree);
        validatedTypes.put(tree, valid);
        return valid;
    }

    /**
     * The result of {@link #validateTypeOf} for each tree of the current compilation unit that it
     * validated.
     */
    private final IdentityHashMap<Tree, Boolean> validatedTypes = new IdentityHashMap<>();

    /**
     * Validates the type of the tree as {@link #validateTypeOf} does, without looking up an earlier
     * result. {@link #validateTypeOf} calls this at most once per tree and reuses the result for
     * later calls, which may come from a different position of the visitor; so an override must not
     * depend on {@link #getCurrentPath()} or other state of the visitor.
     *
     * @param tree the AST type supplied by the user
     * @return true if the tree is a valid type
     */
    protected boolean validateTypeOfUncached(Tree tree) {
        AnnotatedTypeMirror type;
        // It's quite annoying that there is no TypeTree.
        switch (tree.getKind()) {
            case PRIMITIVE_TYPE:
            case PARAMETERIZED_TYPE:
            case ARRAY_TYPE:
            case UNBOUNDED_WILDCARD:
            case EXTENDS_WILDCARD:
            case SUPER_WILDCARD:
            case ANNOTATED_TYPE:
            case TYPE_PARAMETER:
                type = atypeFactory.getAnnotatedTypeFromTypeTree(tree);
                break;
            case MEMBER_SELECT:
                // A qualified type, as Outer<@Anno String>.Inner, is a written type, whose
                // enclosing type arguments the type of the expression does not have.
                type =
                        TreeUtils.isTypeTree(tree)
                                ? atypeFactory.getAnnotatedTypeFromTypeTree(tree)
                                : atypeFactory.getAnnotatedType(tree);
                break;
            case METHOD:
                type = atypeFactory.getMethodReturnType((MethodTree) tree);
                if (type == null || type.getKind() == TypeKind.VOID) {
                    // Nothing to do for void methods.
                    // Note that for a constructor the AnnotatedExecutableType does
                    // not use void as return type.
                    return true;
                }
                if (TreeUtils.isConstructor((MethodTree) tree)) {
                    typeValidator.validateTargetLocation(
                            type, tree, TypeUseLocation.CONSTRUCTOR_RESULT);
                } else {
                    typeValidator.validateTargetLocation(type, tree, TypeUseLocation.RETURN);
                }
                break;
            default:
                type = atypeFactory.getAnnotatedType(tree);
        }
        return validateType(tree, type);
    }

    /**
     * Returns true if the type and corresponding type tree is a valid type, and emits an error if
     * that is not the case (e.g. '@Mutable String'). If the tree is a method or constructor, tests
     * the return type.
     *
     * <p>A type is invalid if it is ill-formed, for example if it has two qualifiers of one
     * hierarchy or a qualifier that the type system forbids at that location. The checks that
     * compare such a type with another, such as the assignment, {@code return}, enhanced {@code
     * for}, {@code new}, and cast checks, are skipped: comparing an ill-formed type is not
     * meaningful, and some comparisons assume one qualifier per hierarchy. An override that returns
     * false must therefore have reported an error. A type argument that is outside the bounds of
     * its type parameter is reported, but leaves the type valid: the type is well-formed, so the
     * other checks still apply to it.
     *
     * @param tree the type tree supplied by the user
     * @param type the type corresponding to tree
     * @return true if the type is valid
     */
    protected boolean validateType(Tree tree, AnnotatedTypeMirror type) {
        return typeValidator.isValid(type, tree);
    }

    // This is a test to ensure that all types are valid
    protected final TypeValidator typeValidator;

    protected TypeValidator createTypeValidator() {
        return new BaseTypeValidator(checker, this, atypeFactory);
    }

    // **********************************************************************
    // Random helper methods
    // **********************************************************************

    /**
     * Returns true if the expression should not be checked because of the tree referring to
     * unannotated classes, as specified in the {@code checker.skipUses} property.
     *
     * <p>It returns true if exprTree is a method invocation or a field access to a class whose
     * qualified name matches the {@code checker.skipUses} property.
     *
     * @param exprTree any expression tree
     * @return true if checker should not test exprTree
     */
    protected final boolean shouldSkipUses(ExpressionTree exprTree) {
        // System.out.printf("shouldSkipUses: %s: %s%n", exprTree.getClass(), exprTree);
        // if (atypeFactory.isUnreachable(exprTree)) {
        //     return true;
        // }
        Element elm = TreeUtils.elementFromTree(exprTree);
        return checker.shouldSkipUses(elm);
    }

    // **********************************************************************
    // Overriding to avoid visit part of the tree
    // **********************************************************************

    /** Override Compilation Unit so we won't visit package names or imports. */
    @Override
    public Void visitCompilationUnit(CompilationUnitTree identifierTree, Void p) {
        Void r = scan(identifierTree.getPackageAnnotations(), p);
        // r = reduce(scan(identifierTree.getPackageName(), p), r);
        // r = reduce(scan(identifierTree.getImports(), p), r);
        r = reduce(scan(identifierTree.getTypeDecls(), p), r);
        return r;
    }

    /**
     * Warns if {@code elt} has both an {@code @AnnotatedFor} and an {@code @UnannotatedFor} that
     * apply to this checker. The two contradict each other, and the one written first decides
     * whether {@code elt} is checked; see {@link
     * org.checkerframework.framework.type.AnnotatedTypeFactory#annotatedForPrecedesUnannotatedFor}.
     *
     * @param tree the declaration to report the warning on
     * @param elt the declaration's element, or null if it has none
     */
    private void checkConflictingAnnotatedFor(Tree tree, @Nullable Element elt) {
        if (elt == null) {
            return;
        }
        if (checker.hasApplicableAnnotatedFor(elt, false)
                && checker.hasApplicableUnannotatedFor(elt, false)
                && checker.shouldReportConflictingAnnotatedFor(elt)) {
            checker.reportWarning(tree, "conflicting.annotatedfor", elt);
        }
    }
}
