package org.checkerframework.framework.type;

// The imports from com.sun are all @jdk.Exported and therefore somewhat safe to use.
// Try to avoid using non-@jdk.Exported classes.

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Options;

import org.checkerframework.checker.initialization.qual.UnderInitialization;
import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.checkerframework.checker.signature.qual.FullyQualifiedName;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.common.reflection.DefaultReflectionResolver;
import org.checkerframework.common.reflection.MethodValAnnotatedTypeFactory;
import org.checkerframework.common.reflection.MethodValChecker;
import org.checkerframework.common.reflection.ReflectionResolver;
import org.checkerframework.common.reflection.qual.MethodVal;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.framework.qual.AnnotatedFor;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.EnsuresQualifier;
import org.checkerframework.framework.qual.EnsuresQualifierIf;
import org.checkerframework.framework.qual.FieldInvariant;
import org.checkerframework.framework.qual.FromStubFile;
import org.checkerframework.framework.qual.HasQualifierParameter;
import org.checkerframework.framework.qual.InheritedAnnotation;
import org.checkerframework.framework.qual.NoQualifierParameter;
import org.checkerframework.framework.qual.RequiresQualifier;
import org.checkerframework.framework.qual.UnannotatedFor;
import org.checkerframework.framework.stub.AnnotationFileElementTypes;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.visitor.AnnotatedTypeCombiner;
import org.checkerframework.framework.type.visitor.DoubleAnnotatedTypeScanner;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.AnnotatedTypes.TypeArguments;
import org.checkerframework.framework.util.AnnotationFormatter;
import org.checkerframework.framework.util.CheckerMain;
import org.checkerframework.framework.util.DefaultAnnotationFormatter;
import org.checkerframework.framework.util.FieldInvariants;
import org.checkerframework.framework.util.TreePathCacher;
import org.checkerframework.framework.util.defaults.QualifierDefaults;
import org.checkerframework.framework.util.typeinference8.DefaultTypeArgumentInference;
import org.checkerframework.framework.util.typeinference8.InferenceResult;
import org.checkerframework.framework.util.typeinference8.TypeArgumentInference;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.visualize.LspTypeInformationPresenter;
import org.checkerframework.framework.util.visualize.TypeInformationPresenter;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.SystemUtil;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeKindUtils;
import org.checkerframework.javacutil.TypeSystemError;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.UserError;
import org.checkerframework.javacutil.trees.DetachedVarSymbol;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.MapsP;
import org.plumelib.util.StringsPlume;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Target;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

/**
 * The methods of this class take an element or AST node, and return the annotated type as an {@link
 * AnnotatedTypeMirror}. The methods are:
 *
 * <ul>
 *   <li>{@link #getAnnotatedType(ClassTree)}
 *   <li>{@link #getAnnotatedType(MethodTree)}
 *   <li>{@link #getAnnotatedType(Tree)}
 *   <li>{@link #getAnnotatedTypeFromTypeTree(Tree)}
 *   <li>{@link #getAnnotatedType(TypeElement)}
 *   <li>{@link #getAnnotatedType(ExecutableElement)}
 *   <li>{@link #getAnnotatedType(Element)}
 *   <li>{@link #getFrozenAnnotatedType(Element)}, which returns a frozen, possibly shared type
 * </ul>
 *
 * This implementation only adds qualifiers explicitly specified by the programmer. Subclasses
 * override {@link #addComputedTypeAnnotations} to add defaults, flow-sensitive refinement, and
 * type-system-specific rules.
 *
 * <p>Unless otherwise indicated, each public method in this class returns a "fully annotated" type,
 * which is one that has an annotation in all positions.
 *
 * <p>Type system checker writers may need to subclass this class, to add default qualifiers
 * according to the type system semantics. Subclasses should especially override {@link
 * #addComputedTypeAnnotations(Element, AnnotatedTypeMirror)} and {@link
 * #addComputedTypeAnnotations(Tree, AnnotatedTypeMirror)} to handle default annotations. (Also,
 * {@link #addDefaultAnnotations(AnnotatedTypeMirror)} adds annotations, but that method is a
 * workaround for <a href="https://github.com/typetools/checker-framework/issues/979">Issue
 * 979</a>.)
 *
 * @checker_framework.manual #creating-a-checker How to write a checker plug-in
 */
public class AnnotatedTypeFactory implements AnnotationProvider {

    /** The fully-qualified name of {@link AnnotatedFor}. */
    private static final @FullyQualifiedName String ANNOTATED_FOR_NAME =
            AnnotatedFor.class.getCanonicalName();

    /**
     * The fully-qualified name of {@link AnnotatedFor.List}. A literal string rather than a class
     * literal: the type is absent from a {@code checker-qual} that predates it, and a class literal
     * would link it.
     */
    private static final @FullyQualifiedName String ANNOTATED_FOR_LIST_NAME =
            "org.checkerframework.framework.qual.AnnotatedFor.List";

    /**
     * The fully-qualified name of {@link UnannotatedFor}. A literal string rather than {@code
     * UnannotatedFor.class.getCanonicalName()}: the type is absent when the classpath resolves
     * {@code checker-qual} from upstream typetools, and a class literal would link it.
     */
    protected static final @FullyQualifiedName String UNANNOTATED_FOR_NAME =
            "org.checkerframework.framework.qual.UnannotatedFor";

    /**
     * The fully-qualified name of {@link UnannotatedFor.List}. A literal string, for the reason
     * given at {@link #UNANNOTATED_FOR_NAME}.
     */
    private static final @FullyQualifiedName String UNANNOTATED_FOR_LIST_NAME =
            "org.checkerframework.framework.qual.UnannotatedFor.List";

    /** The fully-qualified name of {@link DefaultQualifier}. */
    private static final @FullyQualifiedName String DEFAULT_QUALIFIER_NAME =
            DefaultQualifier.class.getCanonicalName();

    /** The fully-qualified name of {@link DefaultQualifier.List}. */
    private static final @FullyQualifiedName String DEFAULT_QUALIFIER_LIST_NAME =
            DefaultQualifier.List.class.getCanonicalName();

    /** If true, print verbose debugging messages about stub files. */
    private final boolean debugStubParser;

    /** The {@link Trees} instance to use for tree node path finding. */
    protected final Trees trees;

    /** Optional! The AST of the source file being operated on. */
    // TODO: when should root be null? What are the use cases?
    // None of the existing test checkers has a null root.
    // Should not be modified between calls to "visit".
    private @Nullable CompilationUnitTree root;

    /** The processing environment to use for accessing compiler internals. */
    protected final ProcessingEnvironment processingEnv;

    /** Utility class for working with {@link Element}s. */
    protected final Elements elements;

    /** Utility class for working with {@link TypeMirror}s. */
    public final Types types;

    /**
     * A TreePath to the current tree that an external "visitor" is visiting. The visitor is either
     * a subclass of {@link BaseTypeVisitor} or {@link
     * org.checkerframework.framework.flow.CFAbstractTransfer}.
     */
    private @Nullable TreePath visitorTreePath;

    // These variables cannot be static because they depend on the ProcessingEnvironment.
    /** The AnnotatedFor.value argument/element. */
    protected final ExecutableElement annotatedForValueElement;

    /**
     * The AnnotatedFor.applyToSubpackages() field/element. Null if the version of
     * {@code @AnnotatedFor} on the classpath predates this element, in which case an
     * {@code @AnnotatedFor} on a package always applies to subpackages.
     */
    protected final @Nullable ExecutableElement annotatedForApplyToSubpackagesElement;

    /**
     * The AnnotatedFor.List.value() field/element, for a location with two or more written
     * {@code @AnnotatedFor} (which javac collapses into one {@code @AnnotatedFor.List}). Null if
     * the version of {@code @AnnotatedFor} on the classpath predates the nested {@code List} type,
     * in which case {@code @AnnotatedFor} could not have been written more than once there.
     */
    protected final @Nullable ExecutableElement annotatedForListValueElement;

    /**
     * The UnannotatedFor.value argument/element. Null if {@code @UnannotatedFor} is not on the
     * classpath, which is the case for the upstream typetools {@code checker-qual}; no element can
     * then be annotated with it, so it excludes nothing.
     */
    protected final @Nullable ExecutableElement unannotatedForValueElement;

    /**
     * The UnannotatedFor.applyToSubpackages() field/element. Null under the same condition as
     * {@link #unannotatedForValueElement}.
     */
    protected final @Nullable ExecutableElement unannotatedForApplyToSubpackagesElement;

    /**
     * The UnannotatedFor.List.value() field/element, the {@code @UnannotatedFor} counterpart of
     * {@link #annotatedForListValueElement}. Null under the same condition as {@link
     * #unannotatedForValueElement}.
     */
    protected final @Nullable ExecutableElement unannotatedForListValueElement;

    /**
     * The DefaultQualifier.List.value() field/element, for a location with two or more written
     * {@code @DefaultQualifier} (which javac collapses into one {@code @DefaultQualifier.List}).
     */
    protected final ExecutableElement defaultQualifierListValueElement;

    /** The EnsuresQualifier.expression field/element. */
    protected final ExecutableElement ensuresQualifierExpressionElement;

    /** The EnsuresQualifier.List.value field/element. */
    protected final ExecutableElement ensuresQualifierListValueElement;

    /** The EnsuresQualifierIf.expression field/element. */
    protected final ExecutableElement ensuresQualifierIfExpressionElement;

    /** The EnsuresQualifierIf.result argument/element. */
    protected final ExecutableElement ensuresQualifierIfResultElement;

    /** The EnsuresQualifierIf.List.value field/element. */
    protected final ExecutableElement ensuresQualifierIfListValueElement;

    /** The FieldInvariant.field argument/element. */
    protected final ExecutableElement fieldInvariantFieldElement;

    /** The FieldInvariant.qualifier argument/element. */
    protected final ExecutableElement fieldInvariantQualifierElement;

    /** The HasQualifierParameter.value field/element. */
    protected final ExecutableElement hasQualifierParameterValueElement;

    /**
     * The HasQualifierParameter.applyToSubpackages() field/element. Null if the version of
     * {@code @HasQualifierParameter} on the classpath predates this element, in which case a
     * {@code @HasQualifierParameter} on a package always applies to subpackages.
     */
    protected final @Nullable ExecutableElement hasQualifierParameterApplyToSubpackagesElement;

    /** The MethodVal.className argument/element. */
    public final ExecutableElement methodValClassNameElement;

    /** The MethodVal.methodName argument/element. */
    public final ExecutableElement methodValMethodNameElement;

    /** The MethodVal.params argument/element. */
    public final ExecutableElement methodValParamsElement;

    /** The NoQualifierParameter.value field/element. */
    protected final ExecutableElement noQualifierParameterValueElement;

    /** The RequiresQualifier.expression field/element. */
    protected final ExecutableElement requiresQualifierExpressionElement;

    /** The RequiresQualifier.List.value field/element. */
    protected final ExecutableElement requiresQualifierListValueElement;

    /** The RequiresQualifier type. */
    protected final TypeMirror requiresQualifierTM;

    /** The RequiresQualifier.List type. */
    protected final TypeMirror requiresQualifierListTM;

    /** The EnsuresQualifier type. */
    protected final TypeMirror ensuresQualifierTM;

    /** The EnsuresQualifier.List type. */
    protected final TypeMirror ensuresQualifierListTM;

    /** The EnsuresQualifierIf type. */
    protected final TypeMirror ensuresQualifierIfTM;

    /** The EnsuresQualifierIf.List type. */
    protected final TypeMirror ensuresQualifierIfListTM;

    // ===== postInit()-initialized fields ====
    // Note: qualHierarchy and typeHierarchy are both initialized in postInit().
    // This means, they cannot be final and cannot be referred to in any subclass
    // constructor or method until after postInit is called

    /** Represent the annotation relations. */
    // This field cannot be final because it is set in `postInit()`.
    protected QualifierHierarchy qualHierarchy;

    /** Represent the type relations. */
    // This field cannot be final because it is set in `postInit()`.
    protected TypeHierarchy typeHierarchy;

    /* NO-AFU Performs whole-program inference. If null, whole-program inference is disabled. */
    /* NO-AFU
    private final @Nullable WholeProgramInference wholeProgramInference;
    */

    /** Viewpoint adapter used to perform viewpoint adaptation or null */
    protected @Nullable ViewpointAdapter viewpointAdapter;

    /**
     * This formatter is used for converting AnnotatedTypeMirrors to Strings. This formatter will be
     * used by all AnnotatedTypeMirrors created by this factory in their toString methods.
     */
    protected final AnnotatedTypeFormatter typeFormatter;

    /**
     * Annotation formatter is used to format AnnotationMirrors. It is primarily used by
     * SourceChecker when generating error messages.
     */
    private final AnnotationFormatter annotationFormatter;

    /** Holds the qualifier upper bounds for type uses. */
    protected QualifierUpperBounds qualifierUpperBounds;

    /**
     * Provides utility method to substitute arguments for their type variables. Field should be
     * final, but can only be set in postInit, because subtypes might need other state to be
     * initialized first.
     */
    protected TypeVariableSubstitutor typeVarSubstitutor;

    /** Provides utility method to infer type arguments. */
    protected TypeArgumentInference typeArgumentInference;

    /**
     * Caches the supported type qualifier classes. Call {@link #getSupportedTypeQualifiers()}
     * instead of using this field directly, as it may not have been initialized.
     */
    private @MonotonicNonNull Set<Class<? extends Annotation>> supportedQuals = null;

    /**
     * Caches the fully-qualified names of the classes in {@link #supportedQuals}. Call {@link
     * #getSupportedTypeQualifierNames()} instead of using this field directly, as it may not have
     * been initialized.
     */
    private @MonotonicNonNull Set<@CanonicalName String> supportedQualNames = null;

    /** Parses stub files and stores annotations on public elements from stub files. */
    public final AnnotationFileElementTypes stubTypes;

    /** Parses ajava files and stores annotations on public elements from ajava files. */
    public final AnnotationFileElementTypes ajavaTypes;

    /**
     * If type checking a Java file, stores annotations read from an ajava file for that class if
     * one exists. Unlike {@link #ajavaTypes}, which only stores annotations on public elements,
     * this stores annotations on all element locations such as in anonymous class bodies.
     */
    protected @Nullable AnnotationFileElementTypes currentFileAjavaTypes;

    /**
     * A cache used to store elements whose declaration annotations have already been stored by
     * calling the method {@link #getDeclAnnotations(Element)}.
     */
    private final IdentityHashMap<Element, AnnotationMirrorSet> cacheDeclAnnos;

    /** A cache for the result of {@link #isFromByteCode(Element)}, keyed by element. */
    private final IdentityHashMap<Element, Boolean> isFromByteCodeCache;

    /**
     * A set containing declaration annotations that should be inherited. A declaration annotation
     * will be inherited if it is in this set, or if it has the
     * meta-annotation @InheritedAnnotation.
     */
    private final AnnotationMirrorSet inheritedAnnotations = new AnnotationMirrorSet();

    /** The checker to use for option handling and resource management. */
    protected final BaseTypeChecker checker;

    /**
     * Scans all parts of the {@link AnnotatedTypeMirror} so that all of its fields are initialized.
     */
    private final SimpleAnnotatedTypeScanner<Void, Void> atmInitializer =
            new SimpleAnnotatedTypeScanner<>((type1, q) -> null);

    /**
     * True if all methods should be assumed to be @SideEffectFree, for the purposes of
     * org.checkerframework.dataflow analysis.
     */
    private final boolean assumeSideEffectFree;

    /**
     * True if all methods should be assumed to be @Deterministic, for the purposes of
     * org.checkerframework.dataflow analysis.
     */
    private final boolean assumeDeterministic;

    /**
     * True if all getter methods should be assumed to be @Pure, for the purposes of
     * org.checkerframework.dataflow analysis.
     */
    private final boolean assumePureGetters;

    /**
     * Whether to store into the class file the qualifiers that do not appear in the source code;
     * the result of {@link #shouldStoreInBytecode}.
     */
    private final boolean storeInBytecode;

    /** True if -AmergeStubsWithSource is enabled. */
    private final boolean mergeStubsWithSource;

    /**
     * Initializes all fields of {@code type}.
     *
     * <p>This method is for framework usage only.
     *
     * @param type annotated type mirror
     */
    public void initializeAtm(AnnotatedTypeMirror type) {
        atmInitializer.visit(type);
    }

    /** Map keys are canonical names of aliased annotations. */
    private final Map<@FullyQualifiedName String, Alias> aliases = new HashMap<>();

    /**
     * A map from the canonical name of a declaration annotation to the mapping of the canonical
     * name of a declaration annotation with the same meaning (an alias) to the annotation mirror
     * that should be used instead (an instance of the canonical declaration annotation).
     */
    // A further generalization is to do something similar to `aliases`, where we allow copying
    // elements from the alias to the canonical annotation.
    private final Map<@FullyQualifiedName String, Map<@FullyQualifiedName String, AnnotationMirror>>
            declAliases = new HashMap<>();

    /**
     * Information about one annotation alias.
     *
     * <p>The information is either an AnotationMirror that can be used directly, or information for
     * a builder (name and fields not to copy); see checkRep.
     */
    private static class Alias {
        /** The canonical annotation (or null if copyElements == true). */
        final AnnotationMirror canonical;

        /** True if elements should be copied over when translating to the canonical annotation. */
        final boolean copyElements;

        /** The canonical annotation name (or null if copyElements == false). */
        final @CanonicalName String canonicalName;

        /** Which elements should not be copied over (or null if copyElements == false). */
        final String[] ignorableElements;

        /**
         * Create an Alias with the given components.
         *
         * @param aliasName the alias name; only used for debugging
         * @param canonical the canonical annotation
         * @param copyElements true if elements should be copied over when translating to the
         *     canonical annotation
         * @param canonicalName the canonical annotation name (or null if copyElements == false)
         * @param ignorableElements elements that should not be copied over
         */
        Alias(
                String aliasName,
                AnnotationMirror canonical,
                boolean copyElements,
                @Nullable @CanonicalName String canonicalName,
                String[] ignorableElements) {
            this.canonical = canonical;
            this.copyElements = copyElements;
            this.canonicalName = canonicalName;
            this.ignorableElements = ignorableElements;
            checkRep(aliasName);
        }

        /**
         * Throw an exception if this object is malformed.
         *
         * @param aliasName the alias name; only used for diagnostic messages
         */
        void checkRep(String aliasName) {
            if (copyElements) {
                if (!(canonical == null && canonicalName != null && ignorableElements != null)) {
                    throw new BugInCF(
                            "Bad Alias for %s: [canonical=%s] copyElements=%s canonicalName=%s"
                                    + " ignorableElements=%s",
                            aliasName, canonical, copyElements, canonicalName, ignorableElements);
                }
            } else {
                if (!(canonical != null && canonicalName == null && ignorableElements == null)) {
                    throw new BugInCF(
                            "Bad Alias for %s: canonical=%s copyElements=%s [canonicalName=%s"
                                    + " ignorableElements=%s]",
                            aliasName, canonical, copyElements, canonicalName, ignorableElements);
                }
            }
        }
    }

    /** Unique ID counter; for debugging purposes. */
    private static int uidCounter = 0;

    /** Unique ID of the current object; for debugging purposes. */
    public final int uid;

    /**
     * Object that is used to resolve reflective method calls, if reflection resolution is turned
     * on.
     */
    protected ReflectionResolver reflectionResolver;

    /** Whether {@link #checker} resolves reflection. Computing it parses all options. */
    private final boolean shouldResolveReflection;

    /** This loads type annotation classes via reflective lookup. */
    protected AnnotationClassLoader loader;

    /* NO-AFU
     * Which whole-program inference output format to use, if doing whole-program inference. This
     * variable would be final, but it is not set unless WPI is enabled.
     */
    /* NO-AFU
    public WholeProgramInference.OutputFormat wpiOutputFormat;
    */

    // The following visitors have state, such as the types that they visited last.  They belong to
    // the factory, rather than being static, so that they do not keep a finished compilation in
    // memory and are not shared between concurrent compilations.

    /** Implements {@link AnnotatedTypeMirror#equals}. */
    /*package-private*/ final EqualityAtmComparer equalityComparer = new EqualityAtmComparer();

    /** Implements {@link AnnotatedTypeMirror#hashCode}. */
    /*package-private*/ final HashcodeAtmVisitor hashcodeVisitor = new HashcodeAtmVisitor();

    /** Implements {@link TypeFromTree#fromTypeTree}. */
    /*package-private*/ final TypeFromTypeTreeVisitor typeTreeVisitor =
            new TypeFromTypeTreeVisitor();

    /** The visitor that {@link AsSuperVisitor#of} returns. Null until it is first used. */
    /*package-private*/ @Nullable AsSuperVisitor asSuperVisitor = null;

    /**
     * Should results be cached? This means that ATM.deepCopy() will be called. ATM.deepCopy() used
     * to (and perhaps still does) side effect the ATM being copied. So setting this to false is not
     * equivalent to setting shouldReadCache to false.
     */
    public boolean shouldCache;

    /** Size of LRU cache if one isn't specified using the atfCacheSize option. */
    private static final int DEFAULT_CACHE_SIZE = 2048;

    /**
     * Mapping from a Tree to its annotated type; defaults have been applied.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private IdentityHashMap<Tree, AnnotatedTypeMirror> classAndMethodTreeCache;

    /**
     * Memoizes {@link #isFlowDependentParameter(Element)} for parameters. It depends only on the
     * source code of the current compilation unit, so it is cleared by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private final IdentityHashMap<Element, Boolean> flowDependentParameters =
            new IdentityHashMap<>();

    /**
     * The types that {@link #fromMember} computed for the declarations of parameters for which
     * {@link #isFlowDependentParameter} holds, while {@link
     * #canCacheFlowDependentParameterType(Element)} held for them. Such a type is valid only as
     * long as that method holds; a factory that overrides it clears this cache with {@link
     * #clearFlowDependentParameterTypes()} whenever it stops holding.
     */
    private final IdentityHashMap<Tree, AnnotatedTypeMirror> flowDependentParameterTypes =
            new IdentityHashMap<>();

    /**
     * Mapping from an expression tree to its annotated type; before defaults are applied, just what
     * the programmer wrote. The type of a flow-dependent expression (see {@link
     * #isFlowDependent(ExpressionTree)}) is only cached and used as {@link
     * #canCacheFlowDependentType(ExpressionTree)} and {@link
     * #canUseCachedFlowDependentType(ExpressionTree)} allow.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    protected IdentityHashMap<Tree, AnnotatedTypeMirror> fromExpressionTreeCache;

    /**
     * Mapping from a tree that needs type argument inference to the method or constructor whose
     * type arguments were inferred and the result of {@link #inferTypeArguments}. It is cleared
     * with {@link #fromExpressionTreeCache}. Null if {@link #shouldCache} is false.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    protected @Nullable IdentityHashMap<ExpressionTree, Pair<ExecutableElement, InferenceResult>>
            inferenceResultCache;

    /**
     * Like {@link #inferenceResultCache}, but for the results inferred while a dataflow analysis
     * computes the value of one node (see {@link #isComputingNodeValue}). The analysis state that
     * the types of expressions depend on does not change during that computation, so a result
     * inferred during it is reused within it: for example, the value of the array created for the
     * variable arguments of a call is computed from the types of all those arguments, whose
     * inference solves the same problem. The results are not reused after the computation, in which
     * the analysis state can change; {@link #clearNodeValueInferenceResults} is called when a
     * computation starts and ends. Null if {@link #shouldCache} is false.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    protected @Nullable IdentityHashMap<ExpressionTree, Pair<ExecutableElement, InferenceResult>>
            nodeValueInferenceResultCache;

    /**
     * Mapping from a member tree to its annotated type; before defaults are applied, just what the
     * programmer wrote. The declaration of a parameter for which {@link #isFlowDependentParameter}
     * holds is not cached.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    protected IdentityHashMap<Tree, AnnotatedTypeMirror> fromMemberTreeCache;

    /**
     * Mapping from a type tree to its annotated type; before defaults are applied, just what the
     * programmer wrote.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    protected IdentityHashMap<Tree, AnnotatedTypeMirror> fromTypeTreeCache;

    /**
     * Mapping from an Element to its annotated type; before defaults are applied, just what the
     * programmer wrote. A parameter for which {@link #isFlowDependentParameter} holds is not
     * cached.
     */
    private final Map<Element, AnnotatedTypeMirror> elementCache;

    /**
     * Mapping from an Element to its fully-computed annotated type: the result of {@link
     * #getFrozenAnnotatedType(Element)}, <em>after</em> {@link #addComputedTypeAnnotations(Element,
     * AnnotatedTypeMirror)} (type annotators, qualifier-parameter defaults, and qualifier
     * defaulting). Unlike {@link #elementCache} (which holds the pre-defaults type), a hit here
     * skips the entire post-{@code fromElement} pipeline, which JFR shows is dominated by the
     * defaulting walk. The declaration type of an element is flow-insensitive, except for a
     * parameter for which {@link #isFlowDependentParameter} holds, whose type is not cached, so
     * this is a pure function of the element for checkers where {@link #shouldCacheElementType}
     * holds. The type of a variable declared using {@code var} is the type of its initializer as
     * the dataflow analysis first computes it; it is removed by {@link #removeFromElementCaches}
     * when the analysis computes it again. Null when {@code !shouldCache}. Stores frozen types,
     * which {@link #getFrozenAnnotatedType(Element)} returns; {@link #getAnnotatedType(Element)}
     * returns deep copies, since callers mutate the result.
     */
    private final @Nullable Map<Element, AnnotatedTypeMirror> elementTypeCache;

    /**
     * Mapping from an Element to the source Tree of the declaration.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private IdentityHashMap<Element, Tree> elementToTreeCache;

    /**
     * Set of enclosing trees (like MethodTree/ClassTree) already scanned for variable declarations.
     *
     * <p>This field is intentionally not final; it should only be re-assigned by {@link
     * #setRoot(CompilationUnitTree)}.
     */
    private @Nullable Set<Tree> scannedEnclosingTrees;

    /**
     * Cache for the substituted method type from {@link #computeMethodTypeAsMemberOf} — the
     * method's type viewed as a member of a receiver type, before call-site type-argument
     * inference. Keyed on {@code (method element, receiver type)} (see {@link
     * MethodAsMemberOfCacheKey}). Null when {@code !shouldCache}. Not used for method types
     * containing a polymorphic qualifier, nor by checkers whose method types are call-dependent
     * (see {@link #shouldCacheMethodAsMemberOf}).
     */
    private final @Nullable Map<MethodAsMemberOfCacheKey, AnnotatedExecutableType>
            methodAsMemberOfCache;

    /**
     * Structural comparison for {@link #methodAsMemberOfCache} keys, using {@code Types.isSameType}
     * for underlying types (value equality) rather than the identity-based global {@code
     * AnnotatedTypeMirror.equals}, so structurally-equal receivers (e.g. two {@code List<String>}
     * instances) share a cache entry while distinct captures stay distinct. Lazily initialized
     * (needs {@link #types}); does NOT change the global {@code AnnotatedTypeMirror.equals}.
     */
    private @Nullable IsSameTypeAtmComparer structuralComparer;

    /** Reusable scanner for {@link #containsPolymorphicQualifier}; lazily initialized. */
    private @Nullable SimpleAnnotatedTypeScanner<Boolean, Void> polyQualifierScanner;

    /**
     * Caches, per method element, whether its declared type contains a polymorphic qualifier. Such
     * methods are not cached in {@link #methodAsMemberOfCache} because {@code
     * methodFromUsePreSubstitution} resolves their qualifiers per call from the arguments.
     */
    private final IdentityHashMap<ExecutableElement, Boolean> methodDeclaresPolyCache;

    /**
     * Cache for {@link #getDirectSupertypes}: a declared type to its direct supertypes. Keyed on
     * the type, compared structurally (see {@link DirectSupertypesCacheKey}). {@code
     * directSupertypes} is a pure function of its argument's structure and annotations (no
     * tree/arguments), so the structural key is sound. Null when {@code !shouldCache}.
     */
    private final @Nullable Map<DirectSupertypesCacheKey, List<AnnotatedDeclaredType>>
            directSupertypesCache;

    /** Mapping from a Tree to its TreePath. Shared between all instances. */
    private final TreePathCacher treePathCache;

    /** Whether to ignore type arguments from raw types. */
    public final boolean ignoreRawTypeArguments;

    /** The Object.getClass method. */
    protected final ExecutableElement objectGetClass;

    /** Maps classes representing AnnotationMirrors to their canonical names. */
    private final IdentityHashMap<Class<? extends Annotation>, @CanonicalName String>
            annotationClassNames;

    /** An annotated type of the declaration of {@link Iterable} without any annotations. */
    private AnnotatedDeclaredType iterableDeclType;

    /**
     * If the option "lspTypeInfo" is defined, this presenter will report the type information of
     * every type-checked class. This information can be visualized by an editor/IDE that supports
     * LSP.
     */
    protected final TypeInformationPresenter typeInformationPresenter;

    /**
     * Constructs a factory from the given checker.
     *
     * <p>A subclass must call postInit at the end of its constructor. postInit must be the last
     * call in the constructor or else types from stub files may not be created as expected.
     *
     * @param checker the checker to which this factory belongs
     */
    @SuppressWarnings("this-escape")
    public AnnotatedTypeFactory(BaseTypeChecker checker) {
        uid = ++uidCounter;
        this.processingEnv = checker.getProcessingEnvironment();
        this.checker = checker;
        this.assumeSideEffectFree =
                checker.getBooleanOption("assumeSideEffectFree")
                        || checker.getBooleanOption("assumePure");
        this.assumeDeterministic =
                checker.getBooleanOption("assumeDeterministic")
                        || checker.getBooleanOption("assumePure");
        this.assumePureGetters = checker.getBooleanOption("assumePureGetters");
        this.shouldResolveReflection = checker.shouldResolveReflection();

        this.trees = Trees.instance(processingEnv);
        this.elements = processingEnv.getElementUtils();
        this.types = processingEnv.getTypeUtils();

        this.stubTypes = new AnnotationFileElementTypes(this, /* isStubTypes= */ true);
        this.ajavaTypes = new AnnotationFileElementTypes(this, /* isStubTypes= */ false);
        this.currentFileAjavaTypes = null;

        this.cacheDeclAnnos = new IdentityHashMap<>();
        this.isFromByteCodeCache = new IdentityHashMap<>();
        this.methodDeclaresPolyCache = new IdentityHashMap<>();

        // get the shared instance from the checker
        this.treePathCache = checker.getTreePathCacher();

        this.shouldCache = !checker.getBooleanOption("atfDoNotCache");
        if (shouldCache) {
            int cacheSize = getCacheSize();
            this.classAndMethodTreeCache = new IdentityHashMap<>();
            this.fromExpressionTreeCache = new IdentityHashMap<>();
            this.inferenceResultCache = new IdentityHashMap<>();
            this.nodeValueInferenceResultCache = new IdentityHashMap<>();
            this.fromMemberTreeCache = new IdentityHashMap<>();
            this.fromTypeTreeCache = new IdentityHashMap<>();
            this.elementCache = MapsP.createLruCache(cacheSize);
            this.elementTypeCache = MapsP.createLruCache(cacheSize);
            this.elementToTreeCache = new IdentityHashMap<>();
            this.scannedEnclosingTrees = Collections.newSetFromMap(new IdentityHashMap<>());
            this.methodAsMemberOfCache = MapsP.createLruCache(cacheSize);
            this.directSupertypesCache = MapsP.createLruCache(cacheSize);
            this.annotationClassNames = new IdentityHashMap<>();
        } else {
            this.classAndMethodTreeCache = null;
            this.fromExpressionTreeCache = null;
            this.inferenceResultCache = null;
            this.nodeValueInferenceResultCache = null;
            this.fromMemberTreeCache = null;
            this.fromTypeTreeCache = null;
            this.elementCache = null;
            this.elementTypeCache = null;
            this.elementToTreeCache = null;
            this.scannedEnclosingTrees = null;
            this.methodAsMemberOfCache = null;
            this.directSupertypesCache = null;
            this.annotationClassNames = null;
        }

        this.typeFormatter = createAnnotatedTypeFormatter();
        this.annotationFormatter = createAnnotationFormatter();
        this.typeInformationPresenter = createTypeInformationPresenter();
        this.storeInBytecode = shouldStoreInBytecode();

        // Alias provided via -AaliasedTypeAnnos command-line option.
        // This can only be used for annotations whose attributes have the same names as in the
        // canonical annotation, e.g. this will not be usable to declare an alias @Regex(index = 5)
        // for @Regex(value = 5).
        if (checker.hasOption("aliasedTypeAnnos")) {
            String aliasesOption = checker.getOption("aliasedTypeAnnos");
            if (aliasesOption == null) {
                throw new UserError("Option -AaliasedTypeAnnos requires a value.");
            }
            // Use limit -1 so a trailing ";" produces an empty token and triggers a UserError
            // from parseAliasesFromString rather than silently being ignored.
            String[] annos = aliasesOption.split(";", -1);
            for (String alias : annos) {
                Pair<Class<? extends Annotation>, @FullyQualifiedName String[]> aliasPair =
                        parseAliasesFromString(alias);
                Class<? extends Annotation> canonical = aliasPair.first;
                checkAliasedTypeAnnoIsTypeQualifier(canonical);
                // -AaliasedTypeAnnos is one global option that every type factory in the checker
                // hierarchy processes, so a canonical qualifier that this factory does not
                // support is the normal case rather than a mistake: under the Nullness Checker,
                // the KeyFor subchecker's factory also sees the aliases written for @NonNull.
                // Skip those. Registering one would install an alias that could never resolve
                // here, which is why addAliasedTypeAnnotation rejects it as a type-system error.
                if (!isSupportedQualifier(canonical.getCanonicalName())) {
                    continue;
                }
                for (@FullyQualifiedName String a : aliasPair.second) {
                    if (isSupportedQualifier(a)) {
                        throw new UserError(
                                "-AaliasedTypeAnnos: %s cannot be an alias for %s, because %s is"
                                        + " itself a qualifier of the type system being run. An alias"
                                        + " must be an annotation from outside the type system.",
                                a, canonical.getCanonicalName(), a);
                    }
                    addAliasedTypeAnnotation(a, canonical, true);
                }
            }
        }

        // Alias provided via -AaliasedDeclAnnos command-line option.
        // This can only be used for annotations without attributes,
        // e.g. this will not be usable to declare an alias for @EnsuresNonNull(...).
        if (checker.hasOption("aliasedDeclAnnos")) {
            String aliasesOption = checker.getOption("aliasedDeclAnnos");
            if (aliasesOption == null) {
                throw new UserError("Option -AaliasedDeclAnnos requires a value.");
            }
            // Use limit -1 so a trailing ";" produces an empty token and triggers a UserError
            // from parseAliasesFromString rather than silently being ignored.
            String[] annos = aliasesOption.split(";", -1);
            for (String alias : annos) {
                Pair<Class<? extends Annotation>, @FullyQualifiedName String[]> aliasPair =
                        parseAliasesFromString(alias);
                AnnotationMirror anno = AnnotationBuilder.fromClass(elements, aliasPair.first);
                for (String a : aliasPair.second) {
                    addAliasedDeclAnnotation(a, aliasPair.first.getCanonicalName(), anno);
                }
            }
        }

        /* NO-AFU
        if (checker.hasOption("infer")) {
          checkInvalidOptionsInferSignatures();
          String inferArg = checker.getOption("infer");
          // No argument means "jaifs", for (temporary) backwards compatibility.
          if (inferArg == null) {
            inferArg = "jaifs";
          }
          switch (inferArg) {
            case "stubs":
              wpiOutputFormat = WholeProgramInference.OutputFormat.STUB;
              break;
            case "jaifs":
              wpiOutputFormat = WholeProgramInference.OutputFormat.JAIF;
              break;
            case "ajava":
              wpiOutputFormat = WholeProgramInference.OutputFormat.AJAVA;
              break;
            default:
              throw new UserError(
                  "Bad argument -Ainfer="
                      + inferArg
                      + " should be one of: -Ainfer=jaifs, -Ainfer=stubs, -Ainfer=ajava");
          }
          boolean showWpiFailedInferences = checker.getBooleanOption("showWpiFailedInferences");
          String inferOutputDirectory =
              checker.getOption("inferOutputDirectory", "build/whole-program-inference");
          boolean inferOutputOriginal = checker.getBooleanOption("inferOutputOriginal");
          if (inferOutputOriginal && wpiOutputFormat != WholeProgramInference.OutputFormat.AJAVA) {
            checker.message(
                Diagnostic.Kind.WARNING,
                "-AinferOutputOriginal only works with -Ainfer=ajava, so it is being ignored.");
          }
          if (wpiOutputFormat == WholeProgramInference.OutputFormat.AJAVA) {
            wholeProgramInference =
                new WholeProgramInferenceImplementation<AnnotatedTypeMirror>(
                    this,
                    new WholeProgramInferenceJavaParserStorage(
                        this, inferOutputDirectory, inferOutputOriginal),
                    showWpiFailedInferences);
          } else {
            wholeProgramInference =
                new WholeProgramInferenceImplementation<ATypeElement>(
                    this,
                    new WholeProgramInferenceScenesStorage(this, inferOutputDirectory),
                    showWpiFailedInferences);
          }
          if (!checker.getBooleanOption("warns")) {
            // Without -Awarns, the inference output may be incomplete, because javac halts
            // after issuing an error.
            checker.message(Diagnostic.Kind.ERROR, "Do not supply -Ainfer without -Awarns");
          }
        }
        */

        ignoreRawTypeArguments = checker.getBooleanOption("ignoreRawTypeArguments", true);

        objectGetClass = TreeUtils.getMethod("java.lang.Object", "getClass", 0, processingEnv);

        this.debugStubParser = checker.getBooleanOption("stubDebug");

        annotatedForValueElement =
                TreeUtils.getMethod(AnnotatedFor.class, "value", 0, processingEnv);
        annotatedForApplyToSubpackagesElement =
                TreeUtils.getMethodOrNull(
                        AnnotatedFor.class, "applyToSubpackages", 0, processingEnv);
        // AnnotatedFor.List is itself the newly-added type here (unlike applyToSubpackages, an
        // element on a type that already existed), so it must not be referenced as a class
        // literal before its absence is checked: evaluating "AnnotatedFor.List.class" resolves
        // (links) that nested class immediately, throwing NoClassDefFoundError -- defeating the
        // guard -- if an older checker-qual on the classpath lacks it. Using its canonical name
        // as a literal string, instead of deriving it from the class, avoids linking it here.
        annotatedForListValueElement =
                elements.getTypeElement(ANNOTATED_FOR_LIST_NAME) == null
                        ? null
                        : TreeUtils.getMethod(ANNOTATED_FOR_LIST_NAME, "value", 0, processingEnv);
        // @UnannotatedFor is EISOP-specific, so the whole annotation -- not just an element of it
        // -- is missing when the classpath resolves org.checkerframework.framework.qual from
        // upstream typetools checker-qual. TreeUtils.getMethod and getMethodOrNull both throw a
        // UserError for an absent type, so test for the type first; its name is a literal string
        // rather than a class literal, for the reason given just above.
        if (elements.getTypeElement(UNANNOTATED_FOR_NAME) == null) {
            unannotatedForValueElement = null;
            unannotatedForApplyToSubpackagesElement = null;
            unannotatedForListValueElement = null;
        } else {
            unannotatedForValueElement =
                    TreeUtils.getMethod(UNANNOTATED_FOR_NAME, "value", 0, processingEnv);
            unannotatedForApplyToSubpackagesElement =
                    TreeUtils.getMethod(
                            UNANNOTATED_FOR_NAME, "applyToSubpackages", 0, processingEnv);
            unannotatedForListValueElement =
                    elements.getTypeElement(UNANNOTATED_FOR_LIST_NAME) == null
                            ? null
                            : TreeUtils.getMethod(
                                    UNANNOTATED_FOR_LIST_NAME, "value", 0, processingEnv);
        }
        defaultQualifierListValueElement =
                TreeUtils.getMethod(DefaultQualifier.List.class, "value", 0, processingEnv);
        ensuresQualifierExpressionElement =
                TreeUtils.getMethod(EnsuresQualifier.class, "expression", 0, processingEnv);
        ensuresQualifierListValueElement =
                TreeUtils.getMethod(EnsuresQualifier.List.class, "value", 0, processingEnv);
        ensuresQualifierIfExpressionElement =
                TreeUtils.getMethod(EnsuresQualifierIf.class, "expression", 0, processingEnv);
        ensuresQualifierIfResultElement =
                TreeUtils.getMethod(EnsuresQualifierIf.class, "result", 0, processingEnv);
        ensuresQualifierIfListValueElement =
                TreeUtils.getMethod(EnsuresQualifierIf.List.class, "value", 0, processingEnv);
        fieldInvariantFieldElement =
                TreeUtils.getMethod(FieldInvariant.class, "field", 0, processingEnv);
        fieldInvariantQualifierElement =
                TreeUtils.getMethod(FieldInvariant.class, "qualifier", 0, processingEnv);
        hasQualifierParameterValueElement =
                TreeUtils.getMethod(HasQualifierParameter.class, "value", 0, processingEnv);
        hasQualifierParameterApplyToSubpackagesElement =
                TreeUtils.getMethodOrNull(
                        HasQualifierParameter.class, "applyToSubpackages", 0, processingEnv);
        methodValClassNameElement =
                TreeUtils.getMethod(MethodVal.class, "className", 0, processingEnv);
        methodValMethodNameElement =
                TreeUtils.getMethod(MethodVal.class, "methodName", 0, processingEnv);
        methodValParamsElement = TreeUtils.getMethod(MethodVal.class, "params", 0, processingEnv);
        noQualifierParameterValueElement =
                TreeUtils.getMethod(NoQualifierParameter.class, "value", 0, processingEnv);
        requiresQualifierExpressionElement =
                TreeUtils.getMethod(RequiresQualifier.class, "expression", 0, processingEnv);
        requiresQualifierListValueElement =
                TreeUtils.getMethod(RequiresQualifier.List.class, "value", 0, processingEnv);

        requiresQualifierTM =
                ElementUtils.getTypeElement(processingEnv, RequiresQualifier.class).asType();
        requiresQualifierListTM =
                ElementUtils.getTypeElement(processingEnv, RequiresQualifier.List.class).asType();
        ensuresQualifierTM =
                ElementUtils.getTypeElement(processingEnv, EnsuresQualifier.class).asType();
        ensuresQualifierListTM =
                ElementUtils.getTypeElement(processingEnv, EnsuresQualifier.List.class).asType();
        ensuresQualifierIfTM =
                ElementUtils.getTypeElement(processingEnv, EnsuresQualifierIf.class).asType();
        ensuresQualifierIfListTM =
                ElementUtils.getTypeElement(processingEnv, EnsuresQualifierIf.List.class).asType();

        mergeStubsWithSource = checker.getBooleanOption("mergeStubsWithSource");
    }

    /**
     * Parse a string in the format {@code
     * FQN.canonical.Qualifier:FQN.alias1.Qual1,FQN.alias2.Qual2} to a pair of {@code
     * (FQN.canonical.Qualifier.class, ["FQN.alias1.Qual1", "FQN.alias2.Qual2"])}.
     *
     * @param alias in the form of FQN.canonical.Qualifier:FQN.alias1.Qual1,FQN.alias2.Qual2
     * @return a pair with the first argument being the canonical qualifier class and the second
     *     argument being the list of aliases with fully qualified names
     */
    // signature is suppressed because there is no way to reason about parsed strings
    @SuppressWarnings({"unchecked", "signature"})
    private Pair<Class<? extends Annotation>, @FullyQualifiedName String[]> parseAliasesFromString(
            String alias) {
        // Use limit -1 so a trailing ":" or "," produces an empty token caught by the validation
        // below, rather than being silently dropped and causing a confusing ClassNotFoundException.
        String[] parts = alias.split(":", -1);
        if (parts.length != 2) {
            throw new UserError(
                    String.format(
                            "Alias argument must be in the form of FQN.canonical.Qualifier:FQN.alias1.Qual1,FQN.alias2.Qual2, got %s instead.",
                            alias));
        }
        Class<? extends Annotation> canonical;
        try {
            canonical = (Class<? extends Annotation>) Class.forName(parts[0].trim());
        } catch (ClassNotFoundException | ClassCastException ex) {
            throw new UserError(
                    String.format("The name %s is an invalid annotation name.", parts[0]));
        }
        // Use limit -1 so a trailing "," produces an empty token; we explicitly check for
        // empty aliases and throw a UserError rather than silently omitting them or allowing
        // empty string as an alias.
        String[] aliases = parts[1].trim().split("\\s*,\\s*", -1);
        for (String a : aliases) {
            if (a.isEmpty()) {
                throw new UserError(String.format("Empty alias found in argument: %s", alias));
            }
        }
        return Pair.of(canonical, aliases);
    }

    /**
     * Throws a {@link UserError} if {@code canonical}, named as the canonical annotation of a
     * {@code -AaliasedTypeAnnos} argument, is not a type annotation.
     *
     * <p>Unlike a canonical qualifier that this particular factory does not support, which is
     * expected because the option is global, an annotation that is not a type annotation at all
     * cannot be the canonical form of a type annotation under any checker. Naming one is therefore
     * a mistake in the option rather than an alias meant for a type system that is not running.
     *
     * @param canonical the canonical annotation class named in a {@code -AaliasedTypeAnnos}
     *     argument
     */
    private void checkAliasedTypeAnnoIsTypeQualifier(Class<? extends Annotation> canonical) {
        Target target = canonical.getAnnotation(Target.class);
        if (target == null) {
            throw new UserError(
                    "-AaliasedTypeAnnos: the canonical annotation %s is not a type annotation,"
                            + " because it has no @Target meta-annotation.",
                    canonical.getCanonicalName());
        }
        List<ElementType> badTargetValues = nonTypeUseTargets(target);
        if (!badTargetValues.isEmpty()) {
            throw new UserError(
                    "-AaliasedTypeAnnos: the canonical annotation %s is not a type annotation,"
                            + " because its @Target meta-annotation contains %s. Use"
                            + " -AaliasedDeclAnnos to alias a declaration annotation.",
                    canonical.getCanonicalName(), StringsPlume.conjunction("and", badTargetValues));
        }
    }

    /**
     * Returns the values of {@code target} that keep the annotation it appears on from being a type
     * qualifier: every value other than {@code TYPE_USE} and {@code TYPE_PARAMETER}.
     *
     * @param target the {@code @Target} meta-annotation of some annotation
     * @return the values of {@code target} that are neither TYPE_USE nor TYPE_PARAMETER; empty if
     *     there are none
     */
    private static List<ElementType> nonTypeUseTargets(Target target) {
        List<ElementType> result = new ArrayList<>(0);
        for (ElementType element : target.value()) {
            if (!(element == ElementType.TYPE_USE || element == ElementType.TYPE_PARAMETER)) {
                // if there's an ElementType with an enumerated value of something other
                // than TYPE_USE or TYPE_PARAMETER then it isn't a valid qualifier
                result.add(element);
            }
        }
        return result;
    }

    /**
     * Requires that supportedQuals is non-null and non-empty and each element is a type qualifier.
     * That is, no element has a {@code @Target} meta-annotation that contains something besides
     * TYPE_USE or TYPE_PARAMETER. ({@code @Target({})} is allowed.)
     *
     * @throws BugInCF If supportedQuals is empty or contaions a non-type qualifier
     */
    private void checkSupportedQualsAreTypeQuals() {
        if (supportedQuals == null || supportedQuals.isEmpty()) {
            throw new TypeSystemError("Found no supported qualifiers.");
        }
        for (Class<? extends Annotation> annotationClass : supportedQuals) {
            // Check @Target values
            Target target = annotationClass.getAnnotation(Target.class);
            if (target == null) {
                throw new TypeSystemError(
                        "The type qualifier "
                                + annotationClass
                                + " has no @Target meta-annotation, so it is applicable to every"
                                + " declaration context. A type qualifier must declare"
                                + " @Target({ElementType.TYPE_USE}) or"
                                + " @Target({ElementType.TYPE_USE, ElementType.TYPE_PARAMETER}).");
            }
            List<ElementType> badTargetValues = nonTypeUseTargets(target);
            if (!badTargetValues.isEmpty()) {
                String msg =
                        "The @Target meta-annotation on type qualifier "
                                + annotationClass.toString()
                                + " must not contain "
                                + StringsPlume.conjunction("or", badTargetValues)
                                + ".";
                throw new TypeSystemError(msg);
            }
        }
    }

    /* NO-AFU
     * This method is called only when {@code -Ainfer} is passed as an option. It checks if another
     * option that should not occur simultaneously with the whole-program inference is also passed
     * as argument, and aborts the process if that is the case. For example, the whole-program
     * inference process was not designed to work with conservative defaults.
     *
     * <p>Subclasses may override this method to add more options.
     */
    /* NO-AFU
    protected void checkInvalidOptionsInferSignatures() {
        // See Issue 683
        // https://github.com/typetools/checker-framework/issues/683
        if (checker.useConservativeDefault("source")
                || checker.useConservativeDefault("bytecode")) {
            throw new UserError(
                    "The option -Ainfer=... cannot be used together with conservative defaults.");
        }
    }
    */

    /**
     * Actions that logically belong in the constructor, but need to run after the subclass
     * constructor has completed. In particular, {@link AnnotationFileElementTypes#parseStubFiles()}
     * may try to do type resolution with this AnnotatedTypeFactory.
     */
    protected void postInit(
            @UnderInitialization(AnnotatedTypeFactory.class) AnnotatedTypeFactory this) {
        this.qualHierarchy = createQualifierHierarchy();
        if (qualHierarchy == null) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory with null qualifier hierarchy not supported.");
        } else if (!qualHierarchy.isValid()) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory: invalid qualifier hierarchy: %s %s ",
                    qualHierarchy.getClass(), qualHierarchy);
        }
        this.typeHierarchy = createTypeHierarchy();
        this.typeVarSubstitutor = createTypeVariableSubstitutor();
        this.typeArgumentInference = createTypeArgumentInference();
        this.viewpointAdapter = createViewpointAdapter();
        this.qualifierUpperBounds = createQualifierUpperBounds();

        // TODO: is this the best location for declaring this alias?
        addAliasedDeclAnnotation(
                org.jmlspecs.annotation.Pure.class,
                org.checkerframework.dataflow.qual.Pure.class,
                AnnotationBuilder.fromClass(
                        elements, org.checkerframework.dataflow.qual.Pure.class));

        // Accommodate the inability to write @InheritedAnnotation on these annotations.
        addInheritedAnnotation(
                AnnotationBuilder.fromClass(
                        elements, org.checkerframework.dataflow.qual.Pure.class));
        addInheritedAnnotation(
                AnnotationBuilder.fromClass(
                        elements, org.checkerframework.dataflow.qual.SideEffectFree.class));
        addInheritedAnnotation(
                AnnotationBuilder.fromClass(
                        elements, org.checkerframework.dataflow.qual.Deterministic.class));
        addInheritedAnnotation(
                AnnotationBuilder.fromClass(
                        elements, org.checkerframework.dataflow.qual.TerminatesExecution.class));

        initializeReflectionResolution();

        if (this.getClass() == AnnotatedTypeFactory.class) {
            this.parseAnnotationFiles();
        }
        TypeMirror iterableTypeMirror =
                ElementUtils.getTypeElement(processingEnv, Iterable.class).asType();
        this.iterableDeclType =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(iterableTypeMirror, this, true);
    }

    /**
     * Returns the checker associated with this factory.
     *
     * @return the checker associated with this factory
     */
    public BaseTypeChecker getChecker() {
        return checker;
    }

    /**
     * Returns the names of the annotation processors that are being run.
     *
     * @return the names of the annotation processors that are being run
     */
    @SuppressWarnings("JdkObsolete") // ClassLoader.getResources returns an Enumeration
    public List<String> getCheckerNames() {
        com.sun.tools.javac.util.Context context =
                ((JavacProcessingEnvironment) processingEnv).getContext();
        String processorArg = Options.instance(context).get("-processor");
        if (processorArg != null) {
            return SystemUtil.COMMA_SPLITTER.splitToList(processorArg);
        }
        try {
            String filename = "META-INF/services/javax.annotation.processing.Processor";
            List<String> result = new ArrayList<>();
            Enumeration<URL> urls = getClass().getClassLoader().getResources(filename);
            while (urls.hasMoreElements()) {
                URL url = urls.nextElement();
                try (BufferedReader in =
                        new BufferedReader(
                                new InputStreamReader(url.openStream(), StandardCharsets.UTF_8))) {
                    result.addAll(in.lines().collect(Collectors.toList()));
                }
            }
            return result;
        } catch (IOException e) {
            throw new BugInCF(e);
        }
    }

    /**
     * Creates {@link QualifierUpperBounds} for this type factory.
     *
     * @return a new {@link QualifierUpperBounds} for this type factory
     */
    protected QualifierUpperBounds createQualifierUpperBounds() {
        return new QualifierUpperBounds(this);
    }

    /**
     * Returns {@link QualifierUpperBounds} for this type factory.
     *
     * @return {@link QualifierUpperBounds} for this type factory
     */
    public QualifierUpperBounds getQualifierUpperBounds() {
        return qualifierUpperBounds;
    }

    /* NO-AFU
     * Returns the WholeProgramInference instance (may be null).
     *
     * @return the WholeProgramInference instance, or null
     */
    /* NO-AFU
    public @Nullable WholeProgramInference getWholeProgramInference() {
      return wholeProgramInference;
    }
    */

    /** Initialize reflection resolution. */
    protected void initializeReflectionResolution() {
        if (checker.shouldResolveReflection()) {
            boolean debug = "debug".equals(checker.getOption("resolveReflection"));

            MethodValChecker methodValChecker = checker.getSubchecker(MethodValChecker.class);
            assert methodValChecker != null
                    : "AnnotatedTypeFactory: reflection resolution was requested,"
                            + " but MethodValChecker isn't a subchecker.";
            MethodValAnnotatedTypeFactory methodValATF =
                    (MethodValAnnotatedTypeFactory) methodValChecker.getAnnotationProvider();

            reflectionResolver = new DefaultReflectionResolver(checker, methodValATF, debug);
        }
    }

    /**
     * Get the current CompilationUnitTree. It is null until the first compilation unit is handed to
     * {@link #setRoot}, which happens after this factory has been fully initialized, so a null
     * result also means that type checking has not begun yet.
     *
     * @return the current compilation unit being used, or null
     */
    public @Nullable CompilationUnitTree getRoot() {
        return root;
    }

    /**
     * Set the CompilationUnitTree that should be used.
     *
     * @param newRoot the new compilation unit to use
     */
    public void setRoot(@Nullable CompilationUnitTree newRoot) {
        /* NO-AFU
        if (newRoot != null && wholeProgramInference != null) {
          for (Tree typeDecl : newRoot.getTypeDecls()) {
            if (typeDecl.getKind() == Tree.Kind.CLASS) {
              ClassTree classTree = (ClassTree) typeDecl;
              wholeProgramInference.preprocessClassTree(classTree);
            }
          }
        }
        */

        // Drop the visitor tree path from the previous compilation unit: getPath would search that
        // unit for a tree of the new one and record in the shared treePathCache that the tree is
        // absent. A subchecker's factory, whose path only its parent sets, would otherwise keep
        // such a path.
        this.visitorTreePath = null;
        this.root = newRoot;
        // Do not clear treePathCache here. It is shared by the checkers of a compound checker, and
        // SourceChecker#setRoot clears it, through TreePathCacher#useUnit, only when the
        // compilation unit changes.

        // Test for the caches rather than shouldCache: declarationFromElement uses
        // elementToTreeCache whenever it exists.
        flowDependentParameters.clear();
        flowDependentParameterTypes.clear();
        if (elementToTreeCache != null) {
            // Clear the caches with trees because once the compilation unit changes,
            // the trees may be modified and lose type arguments.
            elementToTreeCache = new IdentityHashMap<>();
            scannedEnclosingTrees = Collections.newSetFromMap(new IdentityHashMap<>());
            fromExpressionTreeCache = new IdentityHashMap<>();
            inferenceResultCache = new IdentityHashMap<>();
            nodeValueInferenceResultCache = new IdentityHashMap<>();
            fromMemberTreeCache = new IdentityHashMap<>();
            fromTypeTreeCache = new IdentityHashMap<>();
            classAndMethodTreeCache = new IdentityHashMap<>();

            // There is no need to clear the following cache, it is limited by cache size and it
            // contents won't change between compilation units.
            // elementCache.clear();
            // elementTypeCache.clear();
            // cacheDeclAnnos.clear();
            // isFromByteCodeCache.clear();
            // methodDeclaresPolyCache.clear();
        }

        if (root != null && checker.hasOption("ajava")) {
            // Another checker that shares the control flow graph can have asked for declaration
            // annotations before the ajava file for this compilation unit was read.
            cacheDeclAnnos.clear();

            // Search for an ajava file with annotations for the current source file and the current
            // checker. It will be in a directory specified by the "ajava" option in a subdirectory
            // corresponding to this file's package. For example, a file in package a.b would be in
            // a subdirectory a/b. The filename is ClassName-checker.qualified.name.ajava. If such a
            // file exists, read its detailed annotation data, including annotations on private
            // elements.

            String packagePrefix =
                    root.getPackageName() != null
                            ? TreeUtils.nameExpressionToString(root.getPackageName()) + "."
                            : "";

            // The method getName() returns a path.
            String rootFile = root.getSourceFile().getName();
            String className = rootFile;
            // Extract the basename.
            int lastSeparator = className.lastIndexOf(File.separator);
            if (lastSeparator != -1) {
                className = className.substring(lastSeparator + 1);
            }
            // Drop the ".java" extension.
            if (className.endsWith(".java")) {
                className = className.substring(0, className.length() - ".java".length());
            }

            String qualifiedName = packagePrefix + className;

            // If the set candidateAjavaFiles has exactly one element after the loop, a specific
            // .ajava file was supplied, with no ambiguity, and can be parsed. For an explanation,
            // see the comment below about possible ambiguity.
            Set<String> candidateAjavaFiles = new HashSet<>(1);
            // All .ajava files for this class + checker combo end in this string.
            String ajavaEnding =
                    qualifiedName.replaceAll("\\.", "/")
                            + "-"
                            + checker.getClass().getCanonicalName()
                            + ".ajava";
            for (String ajavaLocation : SystemUtil.splitPaths(checker.getOption("ajava"))) {
                // ajavaLocation might either be (1) a directory, or (2) the name of a specific
                // ajava file. This code must handle both possible cases.
                // Case (1): ajavaPath is a directory
                String ajavaPath = ajavaLocation + File.separator + ajavaEnding;
                File ajavaFileInDir = new File(ajavaPath);
                if (ajavaFileInDir.exists()) {
                    // There is a candidate ajava file in one of the root directories.
                    candidateAjavaFiles.add(ajavaPath);
                } else {
                    // Check case (2): ajavaPath might be a specific .ajava file. The tricky thing
                    // about this is that the "root" is not known, so the correct .ajava file might
                    // be ambiguous. Consider the following: there are two ajava files:
                    // ~/foo/foo/Bar-checker.ajava and ~/baz/foo/Bar-checker.ajava. Which is the
                    // correct one for class foo.Bar? It depends on whether there is a foo.foo.Bar
                    // or a baz.foo.Bar elsewhere in the project. For that reason, parsing using a
                    // specific file is done at the **end** of the loop, and if there is more than
                    // one match no file is parsed for this class and a warning is issued instead.
                    // The user can disambiguate by supplying a root directory, instead of specific
                    // files.
                    if (ajavaLocation.endsWith(File.separator + ajavaEnding)) {
                        // This is a candidate ajava file. If it is the only candidate, then it
                        // might be unambiguous. If not, issue a warning.
                        candidateAjavaFiles.add(ajavaLocation);
                    }
                }
            }
            if (candidateAjavaFiles.size() == 1) {
                currentFileAjavaTypes =
                        new AnnotationFileElementTypes(this, /* isStubTypes= */ false);
                String ajavaPath = candidateAjavaFiles.toArray(new String[0])[0];
                try {
                    currentFileAjavaTypes.parseAjavaFileWithTree(ajavaPath, root);
                } catch (Exception e) {
                    throw new Error(
                            "Problem while parsing "
                                    + ajavaPath
                                    + " that corresponds to "
                                    + rootFile,
                            e);
                }
            } else if (candidateAjavaFiles.size() > 1) {
                checker.reportWarning(
                        root, "ambiguous.ajava", String.join(", ", candidateAjavaFiles));
            }
        } else {
            currentFileAjavaTypes = null;
        }
    }

    @SideEffectFree
    @Override
    public String toString() {
        return getClass().getSimpleName() + "#" + uid;
    }

    /**
     * Returns the {@link QualifierHierarchy} to be used by this checker.
     *
     * <p>The implementation builds the type qualifier hierarchy for the {@link
     * #getSupportedTypeQualifiers()} using the meta-annotations found in them. The current
     * implementation returns an instance of {@code NoElementQualifierHierarchy}.
     *
     * <p>Subclasses must override this method if their qualifiers have elements; the method must
     * return an implementation of {@link QualifierHierarchy}, such as {@link
     * ElementQualifierHierarchy}.
     *
     * @return a QualifierHierarchy for this type system
     */
    protected QualifierHierarchy createQualifierHierarchy() {
        return new NoElementQualifierHierarchy(
                this.getSupportedTypeQualifiers(),
                elements,
                (GenericAnnotatedTypeFactory<?, ?, ?, ?>) this);
    }

    /**
     * Returns the type qualifier hierarchy graph to be used by this processor.
     *
     * @see #createQualifierHierarchy()
     * @return the {@link QualifierHierarchy} for this checker
     */
    public final QualifierHierarchy getQualifierHierarchy() {
        return qualHierarchy;
    }

    /**
     * Creates the type hierarchy to be used by this factory.
     *
     * <p>Subclasses may override this method to specify new type-checking rules beyond the typical
     * Java subtyping rules.
     *
     * @return the type relations class to check type subtyping
     */
    protected TypeHierarchy createTypeHierarchy() {
        return new DefaultTypeHierarchy(
                checker,
                getQualifierHierarchy(),
                ignoreRawTypeArguments,
                checker.getBooleanOption("invariantArrays"));
    }

    /**
     * Returns the type hierarchy.
     *
     * @return the type hierarchy
     */
    public final TypeHierarchy getTypeHierarchy() {
        return typeHierarchy;
    }

    /**
     * Factory method to create a ViewpointAdapter. Subclasses should implement and instantiate a
     * ViewpointAdapter subclass if viewpoint adaptation is needed for a type system.
     *
     * @return viewpoint adapter to perform viewpoint adaptation or null
     */
    protected @Nullable ViewpointAdapter createViewpointAdapter() {
        return null;
    }

    /**
     * Returns the type of an overridden method as it should be seen for an override check against
     * the given overriding class. This computes the overridden method type via {@link
     * AnnotatedTypes#asMemberOf} and then viewpoint-adapts it to the overriding class.
     *
     * @param overriddenType the supertype that contains the overridden method
     * @param overriddenMethodElt the element of the overridden method
     * @param overriderType the type of the class declaring the overriding method
     * @return the overridden method type, with type variables substituted and viewpoint-adapted to
     *     the overriding class
     */
    public AnnotatedExecutableType overriddenMethodType(
            AnnotatedDeclaredType overriddenType,
            ExecutableElement overriddenMethodElt,
            AnnotatedDeclaredType overriderType) {
        return overriddenMethodType(
                overriddenType,
                overriddenMethodElt,
                overriderType,
                getAnnotatedType(overriddenMethodElt));
    }

    /**
     * Returns the type of an overridden method as it should be seen for an override check against
     * the given overriding class, starting from the given type of its declaration. See {@link
     * #overriddenMethodType(AnnotatedDeclaredType, ExecutableElement, AnnotatedDeclaredType)}.
     *
     * @param overriddenType the supertype that contains the overridden method
     * @param overriddenMethodElt the element of the overridden method
     * @param overriderType the type of the class declaring the overriding method
     * @param overriddenMethodDeclType the type of the declaration of the overridden method; as for
     *     any instance method, {@link AnnotatedTypes#asMemberOf} adds the defaults at the locations
     *     that have no qualifier
     * @return the overridden method type, with type variables substituted and viewpoint-adapted to
     *     the overriding class
     */
    private AnnotatedExecutableType overriddenMethodType(
            AnnotatedDeclaredType overriddenType,
            ExecutableElement overriddenMethodElt,
            AnnotatedDeclaredType overriderType,
            AnnotatedExecutableType overriddenMethodDeclType) {
        if (viewpointAdapter != null) {
            // Adapt the declared type before its type variables are substituted, as for an
            // invocation. Adapt to a use of the class: the type arguments of its declaration are
            // type variable declarations, which cannot be type variable bounds.
            viewpointAdapter.viewpointAdaptMethod(
                    overriderType.asUse(), overriddenMethodElt, overriddenMethodDeclType);
        }
        return AnnotatedTypes.asMemberOf(
                types, this, overriddenType, overriddenMethodElt, overriddenMethodDeclType);
    }

    /**
     * Returns the {@link QualifierDefaults} this factory applies, or null if it applies no
     * defaults.
     *
     * @return the {@link QualifierDefaults} this factory applies, or null
     */
    public @Nullable QualifierDefaults getQualifierDefaults() {
        return null;
    }

    /**
     * Returns true if the types of {@code elt} get the defaults for unchecked code (see {@link
     * QualifierDefaults#applyPermissiveDefaults} and {@link
     * QualifierDefaults#applyConservativeDefaults}).
     *
     * @param elt an element
     * @return true if the types of {@code elt} get the defaults for unchecked code
     */
    /*package-private*/ boolean hasUncheckedDefaults(Element elt) {
        QualifierDefaults defaults = getQualifierDefaults();
        return defaults != null
                && (defaults.applyPermissiveDefaults(elt)
                        || defaults.applyConservativeDefaults(elt));
    }

    /**
     * Returns the type of {@code overridden} as it constrains the overriding method, if the
     * overridden method is in unchecked code that gets the permissive defaults (see {@link
     * QualifierDefaults#applyPermissiveDefaults}): with the qualifiers of the overriding method at
     * the locations of its signature that have no written qualifier. Then a qualifier that only a
     * permissive default would supply, the top qualifier for a parameter or an upper bound and the
     * bottom qualifier for a return type or a lower bound, does not constrain the overrider. A
     * qualifier written at any location, such as {@code @Nullable} in {@code List<@Nullable
     * Object>}, still does. Returns {@code overridden} otherwise. For a method reference, the
     * overridden method is the method of the functional interface.
     *
     * <p>The type is computed as {@code overridden} is, but from the declaration of the method with
     * only its written qualifiers, those of the overrider filled in (see {@link
     * #fillUnwrittenLocations(Tree, AnnotatedExecutableType, AnnotatedTypeMirror,
     * AnnotatedExecutableType)}): as a member of {@code overriddenType}, which substitutes the type
     * arguments that the overrider's class gives the type variables of the overridden class, with
     * their qualifiers, and applies the defaults to the locations that are still unwritten. The
     * types of unchecked code are not stored into its elements (see {@code TypesIntoElements}), so
     * {@link #fromElement} gives the written qualifiers whether or not the class of the overridden
     * method has been type-checked already.
     *
     * @param overriderTree the declaration of the overriding method, or a method reference
     * @param overrider the type of the overriding method
     * @param overriderReturnType the return type of the overriding method; for a constructor
     *     reference, the type of the result
     * @param overriderType the type of the class that declares the overriding method, or null for a
     *     method reference
     * @param overridden the type of the overridden method, as a member of {@code overriddenType}
     * @param overriddenType the supertype or functional interface that declares the overridden
     *     method
     * @return the type of the overridden method in which its unwritten locations do not constrain
     *     the overrider, or {@code overridden}
     */
    public AnnotatedExecutableType permissiveOverriddenType(
            Tree overriderTree,
            AnnotatedExecutableType overrider,
            AnnotatedTypeMirror overriderReturnType,
            @Nullable AnnotatedDeclaredType overriderType,
            AnnotatedExecutableType overridden,
            AnnotatedDeclaredType overriddenType) {
        ExecutableElement element = overridden.getElement();
        QualifierDefaults defaults = getQualifierDefaults();
        if (defaults == null || !defaults.applyPermissiveDefaults(element)) {
            return overridden;
        }
        AnnotatedExecutableType written = fromElement(element);
        fillUnwrittenLocations(overriderTree, overrider, overriderReturnType, written);
        if (overriderType == null) {
            return AnnotatedTypes.asMemberOf(types, this, overriddenType, element, written);
        }
        return overriddenMethodType(overriddenType, element, overriderType, written);
    }

    /**
     * Gives each location of the signature of {@code written} that has no qualifier in a hierarchy
     * the qualifier of the overriding method at that location: the parameter types, the return
     * type, and the bounds of the type parameters, and for an unbound method reference the
     * receiver.
     *
     * @param overriderTree the declaration of the overriding method, or a method reference
     * @param overrider the type of the overriding method
     * @param overriderReturnType the return type of the overriding method; for a constructor
     *     reference, the type of the result
     * @param written the type of the declaration of the overridden method, with only its written
     *     qualifiers; side effected by this method
     */
    private void fillUnwrittenLocations(
            Tree overriderTree,
            AnnotatedExecutableType overrider,
            AnnotatedTypeMirror overriderReturnType,
            AnnotatedExecutableType written) {
        UnwrittenLocationFiller filler = new UnwrittenLocationFiller();
        List<AnnotatedTypeMirror> writtenParams = written.getParameterTypes();
        List<AnnotatedTypeMirror> params =
                AnnotatedTypes.overriddenParameters(overriderTree, written);
        if (params.size() < writtenParams.size()) {
            // The first parameter is the receiver of an unbound method reference.
            AnnotatedTypeMirror overriderReceiver = overrider.getReceiverType();
            if (overriderReceiver != null) {
                filler.visit(writtenParams.get(0), overriderReceiver);
            }
        }
        List<AnnotatedTypeMirror> overriderParams =
                AnnotatedTypes.overriderParameters(overriderTree, overrider, params, written);
        if (params.size() == overriderParams.size()) {
            for (int i = 0; i < params.size(); i++) {
                filler.visit(params.get(i), overriderParams.get(i));
            }
        }
        filler.visit(written.getReturnType(), overriderReturnType);
        if (!(overriderTree instanceof MemberReferenceTree)) {
            List<AnnotatedTypeVariable> writtenTypeVars = written.getTypeVariables();
            List<AnnotatedTypeVariable> overriderTypeVars = overrider.getTypeVariables();
            if (writtenTypeVars.size() == overriderTypeVars.size()) {
                for (int i = 0; i < writtenTypeVars.size(); i++) {
                    filler.visit(
                            writtenTypeVars.get(i).getUpperBound(),
                            overriderTypeVars.get(i).getUpperBound());
                    filler.visit(
                            writtenTypeVars.get(i).getLowerBound(),
                            overriderTypeVars.get(i).getLowerBound());
                }
            }
        }
    }

    /**
     * Gives each location of a type in the signature of the declaration of an overridden method
     * that has no qualifier in a hierarchy the qualifier of the corresponding type of the
     * overriding method at that location. A use of a type variable corresponds to its upper bound
     * if the other type is not a type variable: in the overridden method's type, for an override by
     * the erasure of the method or of a method of a raw supertype, and in the overrider's type, for
     * a covariant return type. Otherwise nothing is filled in at a use of a type variable of a
     * class or interface, which {@link AnnotatedTypes#asMemberOf} replaces by the type argument
     * that the overrider's class gives it, with its qualifiers. An overrider's type whose class is
     * a subclass of the other's, as for a covariant return type, is first viewed as that
     * superclass. Nothing is filled in where the two types do not have the same structure, for
     * example where the overrider's type is a raw type; the defaults apply there. The first type is
     * side effected; the second is the overrider's.
     */
    private class UnwrittenLocationFiller extends DoubleAnnotatedTypeScanner<Void> {

        /**
         * The type parameters of the overridden method's signature whose upper bound is being
         * scanned in place of a use of the type variable. The upper bound can use the type variable
         * again, as in {@code E extends Entry<E>}.
         */
        private final Set<Element> typeParametersInScan =
                Collections.newSetFromMap(new IdentityHashMap<>(2));

        /** Creates an UnwrittenLocationFiller. */
        UnwrittenLocationFiller() {}

        @Override
        protected Void scan(AnnotatedTypeMirror writtenPart, AnnotatedTypeMirror overriderPart) {
            if (overriderPart == null) {
                return null;
            }
            if (writtenPart.getKind() == TypeKind.TYPEVAR) {
                if (overriderPart.getKind() != TypeKind.TYPEVAR) {
                    // An override by the erasure of the method, or of a method of a raw
                    // supertype, which replaces the type variable by its upper bound. A use of
                    // the type variable within its own upper bound is not replaced again.
                    Element typeParameter =
                            ((TypeVariable) writtenPart.getUnderlyingType()).asElement();
                    if (!typeParametersInScan.add(typeParameter)) {
                        return null;
                    }
                    try {
                        return scan(
                                ((AnnotatedTypeVariable) writtenPart).getUpperBound(),
                                overriderPart);
                    } finally {
                        typeParametersInScan.remove(typeParameter);
                    }
                }
                if (!(((TypeVariable) writtenPart.getUnderlyingType())
                                .asElement()
                                .getEnclosingElement()
                        instanceof ExecutableElement)) {
                    return null;
                }
            }
            if (overriderPart.getKind() == TypeKind.TYPEVAR
                    && writtenPart.getKind() != TypeKind.TYPEVAR
                    && writtenPart.getKind() != TypeKind.WILDCARD) {
                // A covariant return type that is a type variable, which is checked against the
                // qualifiers of its upper bound.
                writtenPart.addMissingAnnotations(overriderPart.getEffectiveAnnotations());
                return scan(writtenPart, ((AnnotatedTypeVariable) overriderPart).getUpperBound());
            }
            if (overriderPart.getKind() != writtenPart.getKind()) {
                return null;
            }
            if (writtenPart.getKind() == TypeKind.DECLARED
                    && !((AnnotatedDeclaredType) writtenPart)
                            .getUnderlyingType()
                            .asElement()
                            .equals(
                                    ((AnnotatedDeclaredType) overriderPart)
                                            .getUnderlyingType()
                                            .asElement())) {
                if (!TypesUtils.isErasedSubtype(
                        overriderPart.getUnderlyingType(),
                        writtenPart.getUnderlyingType(),
                        types)) {
                    defaultAction(writtenPart, overriderPart);
                    return null;
                }
                // View a covariant return type as the class of the overridden method's return
                // type, so that their type arguments correspond.
                overriderPart =
                        AnnotatedTypes.asSuper(
                                AnnotatedTypeFactory.this, overriderPart, writtenPart);
            }
            return super.scan(writtenPart, overriderPart);
        }

        @Override
        protected Void defaultAction(
                AnnotatedTypeMirror writtenPart, AnnotatedTypeMirror overriderPart) {
            // The qualifiers of a wildcard are those of its bounds, which are scanned.
            if (writtenPart.getKind() != TypeKind.WILDCARD) {
                writtenPart.addMissingAnnotations(overriderPart.getAnnotations());
            }
            return null;
        }

        @Override
        public Void visitTypeVariable(
                AnnotatedTypeVariable writtenPart, AnnotatedTypeMirror overriderPart) {
            // A type variable's own qualifier is its primary qualifier; its bounds are those of
            // its declaration.
            return null;
        }
    }

    /**
     * TypeVariableSubstitutor provides a method to replace type parameters with their arguments.
     */
    protected TypeVariableSubstitutor createTypeVariableSubstitutor() {
        return new TypeVariableSubstitutor();
    }

    public TypeVariableSubstitutor getTypeVarSubstitutor() {
        return typeVarSubstitutor;
    }

    /**
     * Creates the object that infers type arguments.
     *
     * @return the object that infers type arguments
     */
    protected TypeArgumentInference createTypeArgumentInference() {
        return new DefaultTypeArgumentInference();
    }

    public TypeArgumentInference getTypeArgumentInference() {
        return typeArgumentInference;
    }

    /**
     * Infers the type arguments of {@code tree}, a method invocation, constructor invocation, or
     * member reference, with {@link #getTypeArgumentInference()}. The visitor and the computation
     * of the type of {@code tree} infer the same type arguments, so a result is cached and reused
     * when both {@link #canCacheFlowDependentType} and {@link #canUseCachedFlowDependentType} hold
     * for {@code tree}, which is when no dataflow analysis is running, and no inference problem is
     * being solved, whose partial results are not cached.
     *
     * @param tree a tree that needs type argument inference
     * @param methodType the type of the method or constructor before type argument substitution
     * @return the result of type argument inference
     */
    public InferenceResult inferTypeArguments(
            ExpressionTree tree, AnnotatedExecutableType methodType) {
        // Both conditions hold together only when no dataflow analysis is running. During an
        // analysis, the types of the arguments can differ from those after it: for example, a
        // boxed argument has the type of its boxing conversion.
        IdentityHashMap<ExpressionTree, Pair<ExecutableElement, InferenceResult>> cache;
        if (inferenceResultCache == null || isInferring() || isInferringStandalone()) {
            cache = null;
        } else if (canCacheFlowDependentType(tree) && canUseCachedFlowDependentType(tree)) {
            cache = inferenceResultCache;
        } else if (isComputingNodeValue()) {
            cache = nodeValueInferenceResultCache;
        } else {
            cache = null;
        }
        ExecutableElement element = methodType.getElement();
        if (cache != null) {
            Pair<ExecutableElement, InferenceResult> cached = cache.get(tree);
            if (cached != null && cached.first.equals(element)) {
                return cached.second.copyFor(methodType, tree);
            }
        }
        InferenceResult result = typeArgumentInference.inferTypeArgs(this, tree, methodType);
        if (cache != null) {
            InferenceResult cachedResult = result.copyFor(methodType, tree);
            cache.put(tree, Pair.of(element, cachedResult));
            cacheResultForOtherInvocations(tree, cachedResult, cache);
        }
        return result;
    }

    /**
     * Returns true if the type arguments of a poly expression are being inferred as if it were not
     * nested in another expression ({@link DefaultTypeArgumentInference#inferStandalone}). Such
     * results are not cached.
     *
     * @return true if {@link DefaultTypeArgumentInference#inferStandalone} is running
     */
    protected boolean isInferringStandalone() {
        return typeArgumentInference instanceof DefaultTypeArgumentInference
                && ((DefaultTypeArgumentInference) typeArgumentInference).isInferringStandalone();
    }

    /**
     * Returns true if a dataflow analysis is computing the value of a node, which it does from the
     * type of the node's tree. The analysis state that the types of expressions depend on does not
     * change during that computation, so the results of type argument inference during it are
     * reused within it (see {@link #nodeValueInferenceResultCache}). This implementation, which
     * performs no dataflow analysis, returns false.
     *
     * @return true if a dataflow analysis is computing the value of a node
     */
    protected boolean isComputingNodeValue() {
        return false;
    }

    /**
     * Discards the results of type argument inference reused while a dataflow analysis computes the
     * value of a node (see {@link #nodeValueInferenceResultCache}). Called when such a computation
     * starts and ends.
     */
    public void clearNodeValueInferenceResults() {
        if (nodeValueInferenceResultCache != null) {
            nodeValueInferenceResultCache.clear();
        }
    }

    /**
     * Caches {@code result}, the result of inferring the type arguments of {@code tree}, also for
     * the other invocations whose type arguments it inferred: the poly expression arguments of the
     * outermost invocation whose type arguments must be inferred to infer those of {@code tree}, if
     * {@code tree} is one of them. Inferring the type arguments of such an invocation on its own
     * solves the same problem, so the result is the same; without this, a call with many poly
     * expression arguments is inferred once per argument.
     *
     * @param tree a tree whose type arguments were inferred
     * @param result the result of inferring the type arguments of {@code tree}, as cached for it
     * @param cache the cache in which {@code result} is cached for {@code tree}
     */
    @SuppressWarnings("interning:not.interned") // comparing trees for identity
    private void cacheResultForOtherInvocations(
            ExpressionTree tree,
            InferenceResult result,
            IdentityHashMap<ExpressionTree, Pair<ExecutableElement, InferenceResult>> cache) {
        if (result.getResults().size() <= 1) {
            return;
        }
        TreePath path = getPath(tree);
        if (path == null) {
            return;
        }
        ExpressionTree outer =
                DefaultTypeArgumentInference.outerInference(tree, path.getParentPath());
        if (outer == tree) {
            // Inference for the outermost invocation itself starts from the caller's method type,
            // but inference for a nested invocation starts from the outermost invocation's type
            // without type argument inference, so their results can differ.
            return;
        }
        for (Tree other : result.getResults().keySet()) {
            if (other == tree || other == outer || cache.containsKey(other)) {
                continue;
            }
            ExecutableElement otherElement;
            if (other instanceof MethodInvocationTree) {
                otherElement = TreeUtils.elementFromUse((MethodInvocationTree) other);
            } else if (other instanceof NewClassTree
                    && ((NewClassTree) other).getClassBody() == null) {
                // The type arguments of an anonymous class created with a diamond are inferred
                // from the super constructor, but constructorFromUse uses the anonymous
                // constructor.
                otherElement = TreeUtils.elementFromUse((NewClassTree) other);
            } else {
                continue;
            }
            TreePath otherPath = getPath(other);
            if (otherPath == null
                    || DefaultTypeArgumentInference.outerInference(
                                    (ExpressionTree) other, otherPath.getParentPath())
                            != outer) {
                // Inferring the type arguments of other on its own would solve another problem.
                continue;
            }
            cache.put((ExpressionTree) other, Pair.of(otherElement, result));
        }
    }

    /** The cached value of {@link #getInferenceWorkBudget}; -1 until first computed. */
    private int inferenceWorkBudget = -1;

    /**
     * Returns the Java 8 type-argument-inference bound-incorporation work budget for this checker:
     * the value of {@code -AinferenceWorkBudget=N} if set, otherwise {@link
     * Java8InferenceContext#MAX_INCORPORATION_WORK}. Computed once and cached: the option is
     * constant for a compilation, but inference creates a {@link Java8InferenceContext} once per
     * generic invocation, so reading and parsing the option there would repeat this work on a hot
     * path.
     *
     * @return the bound-incorporation work budget for type-argument inference
     */
    public int getInferenceWorkBudget() {
        if (inferenceWorkBudget == -1) {
            // SourceChecker#initChecker has checked that the option, if given, is a positive
            // integer.
            String option = getChecker().getOption("inferenceWorkBudget");
            inferenceWorkBudget =
                    option == null
                            ? Java8InferenceContext.MAX_INCORPORATION_WORK
                            : Integer.parseInt(option);
        }
        return inferenceWorkBudget;
    }

    /**
     * Factory method to easily change what {@link AnnotationClassLoader} is created to load type
     * annotation classes. Subclasses can override this method and return a custom
     * AnnotationClassLoader subclass to customize loading logic.
     */
    protected AnnotationClassLoader createAnnotationClassLoader() {
        return new AnnotationClassLoader(checker);
    }

    /**
     * Returns a mutable set of annotation classes that are supported by a checker.
     *
     * <p>Subclasses may override this method to return a mutable set of their supported type
     * qualifiers through one of the 5 approaches shown below.
     *
     * <p>Subclasses should not call this method; they should call {@link
     * #getSupportedTypeQualifiers} instead.
     *
     * <p>By default, a checker supports all annotations located in a subdirectory called {@literal
     * qual} that's located in the same directory as the checker. Note that only annotations defined
     * with the {@code @Target({ElementType.TYPE_USE})} meta-annotation (and optionally with the
     * additional value of {@code ElementType.TYPE_PARAMETER}, but no other {@code ElementType}
     * values) are automatically considered as supported annotations.
     *
     * <p>To support a different set of annotations than those in the {@literal qual} subdirectory,
     * or that have other {@code ElementType} values, see examples below.
     *
     * <p>In total, there are 3 ways to indicate annotations that are supported by a checker:
     *
     * <ol>
     *   <li>Only support annotations located in a checker's {@literal qual} directory:
     *       <p>This is the default behavior. Simply place those annotations within the {@literal
     *       qual} directory.
     *   <li>Support annotations located in a checker's {@literal qual} directory and a list of
     *       other annotations:
     *       <p>Place those annotations within the {@literal qual} directory, and override {@link
     *       #createSupportedTypeQualifiers()} by calling {@link
     *       #getBundledTypeQualifiers(Class...)} with a varargs parameter list of the other
     *       annotations. Code example:
     *       <pre>
     * {@code @Override
     * protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
     *   return getBundledTypeQualifiers(
     *     // These annotations are in the Called Methods Checker, not the Resource Leak Checker.
     *     CalledMethods.class, CalledMethodsBottom.class, CalledMethodsPredicate.class);
     *  } }
     * </pre>
     *   <li>Support only annotations that are explicitly listed. This is common when a single
     *       directory holds qualifiers for multiple qualifier hierarchies. Override {@link
     *       #createSupportedTypeQualifiers()} and return a mutable set of the supported
     *       annotations. Code example:
     *       <pre>
     * {@code @Override
     * protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
     *      return new HashSet<Class<? extends Annotation>>(
     *              Arrays.asList(A.class, B.class));
     *  } }
     * </pre>
     *       The set of qualifiers returned by {@link #createSupportedTypeQualifiers()} must be a
     *       fresh, mutable set. The methods {@link #getBundledTypeQualifiers(Class...)} must return
     *       a fresh, mutable set.
     * </ol>
     *
     * @return the type qualifiers supported this processor, or an empty set if none
     */
    protected Set<Class<? extends Annotation>> createSupportedTypeQualifiers() {
        return getBundledTypeQualifiers();
    }

    /**
     * Loads, via reflection, all bundled qualifiers. A bundled qualifier is one that is shipped
     * with the Checker Framework, in the qual directory of a checker. Returns the bundled
     * annotations and the annotations passed as arguments.
     *
     * <p>This method can be called in the overridden versions of {@link
     * #createSupportedTypeQualifiers()} in each checker.
     *
     * @param explicitlyListedAnnotations a varargs array of explicitly listed annotation classes to
     *     be added to the returned set
     * @return a mutable set of the loaded and listed annotation classes
     */
    @SafeVarargs
    protected final Set<Class<? extends Annotation>> getBundledTypeQualifiers(
            Class<? extends Annotation>... explicitlyListedAnnotations) {
        return loadTypeAnnotationsFromQualDir(explicitlyListedAnnotations);
    }

    /**
     * Instantiates the AnnotationClassLoader and loads, by reflection, all bundled annotations --
     * those contained in the qual directory of a checker. Also includes the annotations passed as
     * arguments (e.g., ones found in a different directory than qual).
     *
     * <p>Only type qualifier annotations are loaded (as defined by {@link
     * AnnotationClassLoader#isTypeQualifierAnnotation}). Other annotation classes must be
     * explicitly listed even if they are in the same directory as the checker's qual directory.
     *
     * @param explicitlyListedAnnotations a set of explicitly listed annotation classes to be added
     *     to the returned set, for example, it is used frequently to add Bottom qualifiers
     * @return a set of annotation class instances
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    private final Set<Class<? extends Annotation>> loadTypeAnnotationsFromQualDir(
            Class<? extends Annotation>... explicitlyListedAnnotations) {
        if (loader != null) {
            loader.close();
        }
        loader = createAnnotationClassLoader();

        Set<Class<? extends Annotation>> annotations = loader.getBundledAnnotationClasses();

        // This works because this method (`loadTypeAnnotationsFromQualDir`) is called in
        // `postInit()`, but `addAliasedTypeAnnotation` is called before `postInit()`.
        annotations.removeIf(this::isAliasedTypeAnnotation);

        // Add in all explicitly listed qualifiers.
        if (explicitlyListedAnnotations != null) {
            annotations.addAll(Arrays.asList(explicitlyListedAnnotations));
        }

        return annotations;
    }

    /**
     * Creates the {@link AnnotatedTypeFormatter} used by this type factory and all {@link
     * AnnotatedTypeMirror}s it creates. The {@link AnnotatedTypeFormatter} is used in {@link
     * AnnotatedTypeMirror#toString()} and will affect the error messages printed for checkers that
     * use this type factory.
     *
     * <p>Called from the {@code AnnotatedTypeFactory} constructor, before any subclass constructor
     * body or field initializer runs, so an override must not depend on subclass state.
     *
     * @return the {@link AnnotatedTypeFormatter} to pass to all {@link AnnotatedTypeMirror}s
     */
    protected AnnotatedTypeFormatter createAnnotatedTypeFormatter() {
        boolean printVerboseGenerics = checker.getBooleanOption("printVerboseGenerics");
        return new DefaultAnnotatedTypeFormatter(
                printVerboseGenerics,
                // -AprintVerboseGenerics implies -AprintAllQualifiers
                printVerboseGenerics || checker.getBooleanOption("printAllQualifiers"));
    }

    /**
     * Returns the current {@link AnnotatedTypeFormatter}.
     *
     * @return the current {@link AnnotatedTypeFormatter}
     */
    public AnnotatedTypeFormatter getAnnotatedTypeFormatter() {
        return typeFormatter;
    }

    /**
     * Creates the {@link AnnotationFormatter} used by this type factory.
     *
     * <p>Called from the {@code AnnotatedTypeFactory} constructor, before any subclass constructor
     * body or field initializer runs, so an override must not depend on subclass state.
     *
     * @return the {@link AnnotationFormatter} used by this type factory
     */
    protected AnnotationFormatter createAnnotationFormatter() {
        return new DefaultAnnotationFormatter();
    }

    /**
     * Returns the current {@link AnnotationFormatter}.
     *
     * @return the current {@link AnnotationFormatter}
     */
    public AnnotationFormatter getAnnotationFormatter() {
        return annotationFormatter;
    }

    /**
     * Creates the {@link TypeInformationPresenter} used in {@link #postProcessClassTree(ClassTree)}
     * to output type information about the current class.
     *
     * <p>Called from the {@code AnnotatedTypeFactory} constructor, before any subclass constructor
     * body or field initializer runs, so an override must not depend on subclass state.
     *
     * @return the {@link TypeInformationPresenter} used by this type factory, or null
     */
    protected @Nullable TypeInformationPresenter createTypeInformationPresenter() {
        // TODO: look into a similar mechanism as for CFG visualization.
        if (checker.getBooleanOption("lspTypeInfo")) {
            return new LspTypeInformationPresenter(this);
        } else {
            return null;
        }
    }

    /**
     * Returns an immutable set of the classes corresponding to the type qualifiers supported by
     * this checker.
     *
     * <p>Subclasses cannot override this method; they should override {@link
     * #createSupportedTypeQualifiers createSupportedTypeQualifiers} instead.
     *
     * @see #createSupportedTypeQualifiers()
     * @return an immutable set of the supported type qualifiers, or an empty set if no qualifiers
     *     are supported
     */
    public final Set<Class<? extends Annotation>> getSupportedTypeQualifiers() {
        if (this.supportedQuals == null) {
            supportedQuals = createSupportedTypeQualifiers();
            checkSupportedQualsAreTypeQuals();
        }
        return supportedQuals;
    }

    /**
     * Returns an immutable set of the fully qualified names of the type qualifiers supported by
     * this checker.
     *
     * <p>Subclasses cannot override this method; they should override {@link
     * #createSupportedTypeQualifiers createSupportedTypeQualifiers} instead.
     *
     * @see #createSupportedTypeQualifiers()
     * @return an immutable set of the supported type qualifiers, or an empty set if no qualifiers
     *     are supported
     */
    public final Set<@CanonicalName String> getSupportedTypeQualifierNames() {
        if (this.supportedQualNames == null) {
            supportedQualNames = new HashSet<>();
            for (Class<?> clazz : getSupportedTypeQualifiers()) {
                supportedQualNames.add(clazz.getCanonicalName());
            }
            supportedQualNames = Collections.unmodifiableSet(supportedQualNames);
        }
        return supportedQualNames;
    }

    // **********************************************************************
    // Factories for annotated types that account for default qualifiers
    // **********************************************************************

    /**
     * Returns the size for LRU caches. It is either the value supplied via the {@code
     * -AatfCacheSize} option or the default cache size.
     *
     * @return cache size passed as argument to checker or DEFAULT_CACHE_SIZE
     */
    protected final int getCacheSize() {
        String option = checker.getOption("atfCacheSize");
        if (option == null) {
            return DEFAULT_CACHE_SIZE;
        }
        try {
            int parsed = Integer.parseInt(option);
            if (parsed <= 0) {
                throw new UserError("atfCacheSize must be a positive integer: " + option);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new UserError("atfCacheSize must be a positive integer: " + option);
        }
    }

    /**
     * Returns an AnnotatedTypeMirror representing the annotated type of {@code elt}. The result is
     * not shared, so the caller may modify it; {@link #getFrozenAnnotatedType(Element)} avoids a
     * copy for a caller that only reads the type.
     *
     * @param elt the element
     * @return the annotated type of {@code elt}
     */
    public AnnotatedTypeMirror getAnnotatedType(Element elt) {
        AnnotatedTypeMirror type = getOrComputeAnnotatedType(elt);
        // A frozen result of getOrComputeAnnotatedType is the shared, cached type.
        return type.isFrozen() ? type.deepCopy() : type;
    }

    /**
     * Returns the annotated type of {@code elt}, as {@link #getAnnotatedType(Element)} does, but
     * {@linkplain AnnotatedTypeMirror#freeze() frozen}. When the type is cached, the result is the
     * cached type itself, not a copy. Use this method for a type that is only read; call {@link
     * AnnotatedTypeMirror#deepCopy()} on the result before modifying it.
     *
     * <p>Freezing makes changing the primary annotations of the result or of its components throw,
     * but setters of components, such as {@code setTypeArguments} or {@code setReturnType}, are not
     * checked. This method does not call {@link #getAnnotatedType(Element)}, so an override of that
     * method does not affect the result.
     *
     * @param elt the element
     * @return the frozen annotated type of {@code elt}
     */
    public AnnotatedTypeMirror getFrozenAnnotatedType(Element elt) {
        AnnotatedTypeMirror type = getOrComputeAnnotatedType(elt);
        // Cached types are already frozen; uncached types still need freezing. freeze() is
        // idempotent.
        type.freeze();
        return type;
    }

    /**
     * Returns the annotated type of {@code elt}. When the cache of fully computed element types
     * applies, the result is the shared, frozen, cached type. Otherwise, it is a newly computed,
     * mutable type.
     *
     * @param elt the element
     * @return the annotated type of {@code elt}: shared and frozen if cached, else new and mutable
     */
    private AnnotatedTypeMirror getOrComputeAnnotatedType(Element elt) {
        if (elt == null) {
            throw new BugInCF("AnnotatedTypeFactory.getAnnotatedType: null element");
        }
        // The declaration type is flow-insensitive, except for a parameter for which
        // isFlowDependentParameter holds, which is not cached, so for checkers where
        // shouldCacheElementType() holds it is a pure function of the element; a hit skips the
        // whole fromElement + addComputedTypeAnnotations pipeline (JFR shows it is dominated by
        // the defaulting walk).
        boolean useCache = shouldCache && shouldCacheElementType();
        if (useCache) {
            AnnotatedTypeMirror cached = elementTypeCache.get(elt);
            if (cached != null) {
                return cached;
            }
        }
        // Annotations explicitly written in the source code,
        // or obtained from bytecode.
        AnnotatedTypeMirror type = fromElement(elt);
        boolean implicitEnclosingInstance = hasImplicitEnclosingInstance(type);
        addComputedTypeAnnotations(elt, type);
        if (type.getKind() == TypeKind.EXECUTABLE) {
            setEnclosingInstanceType((AnnotatedExecutableType) type, implicitEnclosingInstance);
        }
        // Do not cache a type computed while an annotation file is parsed: a fake override
        // (AnnotationFileParser#processFakeOverride, BinaryStubReader#applyFakeOverride)
        // reentrantly asks for the overridden method while its declaring class may not have been
        // processed yet, and `elementTypeCache` is never cleared between compilation units (see
        // setRoot). Reading the cache then is safe: it holds only types computed outside parsing.
        // `fromElement`'s `elementCache` applies the same guard; see `isParsingAnnotationFile`.
        if (useCache && !isParsingAnnotationFile() && !isFlowDependentParameter(elt)) {
            // The type becomes shared once it is cached.
            type.freeze();
            elementTypeCache.put(elt, type);
        }
        return type;
    }

    /**
     * Whether {@link #getAnnotatedType(Element)} results may be cached in {@link
     * #elementTypeCache}. Returns true by default. A checker whose {@link
     * #addComputedTypeAnnotations(Element, AnnotatedTypeMirror)} is not a pure function of the
     * element (i.e., it reads use-site or other mutable state when computing an element's
     * declaration type) must override this to return false.
     *
     * @return true if the fully-computed element-type cache is sound for this checker
     */
    protected boolean shouldCacheElementType() {
        return true;
    }

    /**
     * Combines two conflicting bound annotations of an intersection type, in the same qualifier
     * hierarchy, into the single annotation used to summarize that hierarchy. Called by {@link
     * AnnotatedTypeMirror.AnnotatedIntersectionType#summarizeBounds()}: for a type variable's own
     * intersection upper bound, after each bound has been independently defaulted, so a bound's
     * annotation may be explicit or defaulted; for an intersection cast target, after each bound
     * without a written qualifier got the cast operand's qualifier. Either way, this method is
     * called only when two bounds carry different annotations in one hierarchy.
     *
     * <p>By default the annotation of the bound encountered first, in source order, wins
     * (first-bound-wins): the returned summary equals {@code existingAnnotation} and {@code
     * newAnnotation} is ignored. The summary is therefore source-order dependent, but deterministic
     * for a given compilation. It is still a sound upper bound of the intersection, because it
     * equals one of the bounds' own annotations and the intersection is a subtype of each of its
     * bounds.
     *
     * <p>A checker in which every bound constrains the intersection -- for example a JSpecify-style
     * integration -- may override this to return {@code
     * qualifierHierarchy.greatestLowerBoundQualifiersOnly(existingAnnotation, newAnnotation)}. Such
     * a checker usually also overrides {@code
     * BaseTypeVisitor#checkExplicitAnnotationsOnIntersectionBounds}, whose {@code
     * explicit.annotation.ignored} warning assumes that only the first bound counts: under the
     * greatest lower bound, no written qualifier is ignored. This method decides only how the
     * per-hierarchy summary is computed; that summary is always written back onto every bound
     * (homogenization). Computing it via {@code greatestLowerBoundQualifiersOnly} additionally
     * relies on {@link QualifierHierarchy#greatestLowerBoundQualifiers} being consistent with
     * {@link QualifierHierarchy#isSubtypeQualifiers} for the qualifier hierarchy in use (see that
     * method's documentation): if a qualifier hierarchy's true subtyping relation depends on
     * something a static declarative lattice cannot express, such as a checker option, and its
     * computation of the greatest lower bound was not updated to match, the summary this method
     * returns can be a qualifier the qualifier hierarchy's own subtype check would not itself have
     * derived, producing a spurious type error where none existed before the summary was combined
     * -- not a fault of this method or of homogenization, but of that inconsistency.
     *
     * @param existingAnnotation the annotation already chosen for this hierarchy, from an earlier
     *     bound in source order
     * @param newAnnotation a conflicting annotation from a later bound in the same hierarchy
     * @param qualifierHierarchy the qualifier hierarchy that both annotations belong to
     * @return the annotation to use as the intersection's summary for this hierarchy
     */
    protected AnnotationMirror combineIntersectionBoundAnnotationsInHierarchy(
            AnnotationMirror existingAnnotation,
            AnnotationMirror newAnnotation,
            QualifierHierarchy qualifierHierarchy) {
        // Default: first-bound-wins. Keep whichever annotation was found first and ignore the
        // conflicting one.
        return existingAnnotation;
    }

    /**
     * Returns an AnnotatedTypeMirror representing the annotated type of {@code clazz}.
     *
     * @param clazz a class
     * @return the annotated type of {@code clazz}
     */
    public AnnotatedTypeMirror getAnnotatedType(Class<?> clazz) {
        return getAnnotatedType(elements.getTypeElement(clazz.getCanonicalName()));
    }

    @Override
    public @Nullable AnnotationMirror getAnnotationMirror(
            Tree tree, Class<? extends Annotation> target) {
        if (isSupportedQualifier(target)) {
            AnnotatedTypeMirror atm = getAnnotatedType(tree);
            return atm.getAnnotation(target);
        }
        return null;
    }

    /**
     * Returns an AnnotatedTypeMirror representing the annotated type of {@code tree}.
     *
     * @param tree the AST node
     * @return the annotated type of {@code tree}
     */
    public AnnotatedTypeMirror getAnnotatedType(Tree tree) {
        if (tree == null) {
            throw new BugInCF("AnnotatedTypeFactory.getAnnotatedType: null tree");
        }
        if (shouldCache) {
            AnnotatedTypeMirror cached = classAndMethodTreeCache.get(tree);
            if (cached != null) {
                // The cached (post-pipeline) type is frozen and shared without copying; callers
                // that mutate the result must deepCopy() it first.
                return cached;
            }
        }

        AnnotatedTypeMirror type;
        boolean isClassTree = TreeUtils.isClassTree(tree);
        if (isClassTree) {
            type = fromClass((ClassTree) tree);
        } else if (tree instanceof MethodTree || tree instanceof VariableTree) {
            type = fromMember(tree);
        } else if (TreeUtils.isExpressionTree(tree)) {
            tree = TreeUtils.withoutParens((ExpressionTree) tree);
            type = fromExpression((ExpressionTree) tree);
        } else {
            throw new BugInCF(
                    "AnnotatedTypeFactory.getAnnotatedType: query of annotated type for tree "
                            + tree.getKind());
        }

        // The from* result can be a shared frozen cache value (e.g. an expression whose type is a
        // class/method type served from classAndMethodTreeCache); addComputedTypeAnnotations
        // mutates the type, so copy it first when frozen.
        if (type.isFrozen()) {
            type = type.deepCopy();
        }
        boolean implicitEnclosingInstance = hasImplicitEnclosingInstance(type);
        addComputedTypeAnnotations(tree, type);
        if (type.getKind() == TypeKind.EXECUTABLE) {
            setEnclosingInstanceType((AnnotatedExecutableType) type, implicitEnclosingInstance);
        }
        if (tree instanceof TypeCastTree) {
            // javac's type of a cast is already captured (Attr#visitTypeCast). Reuse its captured
            // type variables, so that every query of the cast's type sees the same ones.
            type = applyCaptureConversion(type, TreeUtils.typeOf(tree));
        }

        if (shouldCache && (isClassTree || tree instanceof MethodTree)) {
            // Don't cache VARIABLE
            classAndMethodTreeCache.put(tree, frozenDeepCopy(type));
        } else {
            // No caching otherwise
        }

        return type;
    }

    /**
     * Called by {@link BaseTypeVisitor#visitClass(ClassTree, Void)} before the classTree is type
     * checked.
     *
     * @param classTree the class on which to perform preprocessing
     */
    public void preProcessClassTree(ClassTree classTree) {}

    /**
     * Returns whether {@link #postProcessClassTree} stores into the class file the qualifiers that
     * do not appear in the source code (defaulted types and inherited declaration annotations).
     *
     * <p>The default implementation returns true unless {@code -AstoreInBytecode=false} was
     * supplied. A checker whose computed qualifiers must never reach bytecode (for example, because
     * they are an implementation detail that no reader of the class file should depend on) can
     * override this to return false.
     *
     * <p>Called from the {@code AnnotatedTypeFactory} constructor, before any subclass constructor
     * body or field initializer runs, so an override must not depend on subclass state.
     *
     * @return whether to store computed qualifiers into the class file
     */
    protected boolean shouldStoreInBytecode() {
        return checker.getBooleanOption("storeInBytecode", true);
    }

    /**
     * Called by {@link BaseTypeVisitor#visitClass(ClassTree, Void)} after the ClassTree has been
     * type checked.
     *
     * <p>The default implementation stores the defaulted AnnotatedTypeMirrors and inherited
     * declaration annotations back into the corresponding Elements, if {@link
     * #shouldStoreInBytecode} returned true, and then runs the {@link TypeInformationPresenter}
     * returned by {@link #createTypeInformationPresenter}, if any.
     *
     * @param tree the ClassTree that has been processed
     */
    public void postProcessClassTree(ClassTree tree) {
        if (storeInBytecode) {
            TypesIntoElements.store(processingEnv, this, tree);
            DeclarationsIntoElements.store(processingEnv, this, tree);
        }

        if (typeInformationPresenter != null) {
            typeInformationPresenter.process(tree, getPath(tree));
        }

        /* NO-AFU
               if (wholeProgramInference != null) {
                   // Write out the results of whole-program inference, just once for each class.  As soon
                   // as any class is finished processing, all modified scenes are written to files, in
                   // case this was the last class to be processed.  Post-processing of subsequent classes
                   // might result in re-writing some of the scenes if new information has been written to
                   // them.
                   wholeProgramInference.writeResultsToFile(wpiOutputFormat, this.checker);
               }
        */
    }

    /**
     * Determines the annotated type from a type in tree form.
     *
     * <p>Note that we cannot decide from a Tree alone (without attribution) whether it is a type
     * use or an expression. For example, an identifier can be either a type or an expression. See
     * {@link TreeUtils#isTypeTree(Tree)}.
     *
     * @param tree the type tree
     * @return the annotated type of the type in the AST
     */
    public AnnotatedTypeMirror getAnnotatedTypeFromTypeTree(Tree tree) {
        if (tree == null) {
            throw new BugInCF("AnnotatedTypeFactory.getAnnotatedTypeFromTypeTree: null tree");
        }
        AnnotatedTypeMirror type = fromTypeTree(tree);
        addComputedTypeAnnotations(tree, type);
        return type;
    }

    /**
     * Returns the annotated type of the type tree {@code tree} in the header of {@code clazz}, as
     * {@link #getAnnotatedTypeFromTypeTree(Tree)} does. The simple names in it are looked up in the
     * body of the class that encloses {@code clazz}, and it gets the defaults of {@code clazz}.
     * Unlike the path of {@code tree}, which is known only for a tree in the compilation unit being
     * checked, this also works for the header of a class in another compilation unit. The result is
     * not cached.
     *
     * @param tree a type tree in the header of {@code clazz}
     * @param clazz a class
     * @return the annotated type of {@code tree}
     */
    /*package-private*/ AnnotatedTypeMirror getAnnotatedTypeFromHeaderTypeTree(
            Tree tree, TypeElement clazz) {
        AnnotatedTypeMirror type =
                TypeFromTree.fromTypeTree(
                        this, tree, ElementUtils.strictEnclosingTypeElement(clazz));
        // Do not use the overload for trees, which takes the defaults from the scope of the tree.
        // That is known only in the compilation unit being checked, and it is not clazz for a
        // qualified name such as Outer<String>.Inner.
        addComputedTypeAnnotations(clazz, type);
        return type;
    }

    /**
     * Returns the set of qualifiers that are the upper bounds for a use of the type.
     *
     * <p>For a specific type system, the type declaration bound is retrieved in the following
     * precedence: (1) the annotation on the type declaration bound (2) if an annotation with
     * {@code @UpperBoundFor} mentions the type or the type kind, use that annotation (3) the top
     * annotation
     *
     * @param type a type whose upper bounds to obtain
     * @return the set of qualifiers that are the upper bounds for a use of the type
     */
    public AnnotationMirrorSet getTypeDeclarationBounds(TypeMirror type) {
        return qualifierUpperBounds.getBoundQualifiers(type);
    }

    /**
     * Returns the set of qualifiers that are the upper bounds for a use of the type. If there is a
     * viewpoint adapter, the type declaration bounds are viewpoint-adapted to the use type before
     * they are returned.
     *
     * @param useType the actual type use whose upper bounds to obtain
     * @return the set of adapted qualifiers that are the upper bounds for a use of the type
     */
    public AnnotationMirrorSet getTypeDeclarationBoundsFromUse(AnnotatedDeclaredType useType) {
        AnnotationMirrorSet typeDeclarationBounds =
                getTypeDeclarationBounds(useType.getUnderlyingType());
        if (viewpointAdapter == null) {
            return typeDeclarationBounds;
        }
        AnnotatedDeclaredType boundType = useType.shallowCopy();
        boundType.replaceAnnotations(typeDeclarationBounds);
        // getTypeDeclarationBounds returns a qualifier for every hierarchy and viewpoint
        // adaptation replaces primary qualifiers without removing any, so the adapted type's
        // primary annotations are exactly the adapted bounds.
        return viewpointAdapter.viewpointAdaptType(useType, boundType).getAnnotations();
    }

    /**
     * Returns the primary qualifiers of {@code declarationBoundType}, viewpoint-adapted from the
     * viewpoint of {@code viewpointBounds}. Returns them unadapted if this type factory has no
     * viewpoint adapter.
     *
     * @param viewpointBounds the type-declaration bounds that provide the viewpoint
     * @param declarationBoundType the type whose declaration bounds to adapt
     * @return the adapted declaration bounds
     */
    public AnnotationMirrorSet getViewpointAdaptedTypeDeclarationBounds(
            AnnotationMirrorSet viewpointBounds, AnnotatedTypeMirror declarationBoundType) {
        if (viewpointAdapter == null) {
            return declarationBoundType.getAnnotations();
        }
        return viewpointAdapter.viewpointAdaptTypeDeclarationBounds(
                viewpointBounds, declarationBoundType);
    }

    /**
     * Compare the given {@code annos} with the declaration bounds of {@code type} and return the
     * appropriate qualifiers. For each qualifier in {@code annos}, if it is a subtype of the
     * declaration bound in the same hierarchy, it will be added to the result; otherwise, the
     * declaration bound will be added to the result instead.
     *
     * @param type java type that specifies the qualifier upper bound
     * @param annos a set of qualifiers to be compared with the declaration bounds of {@code type}
     * @return the modified {@code annos} after applying the rules described above
     */
    public AnnotationMirrorSet getAnnotationOrTypeDeclarationBound(
            TypeMirror type, Set<? extends AnnotationMirror> annos) {
        AnnotationMirrorSet boundAnnos = getTypeDeclarationBounds(type);
        AnnotationMirrorSet results = new AnnotationMirrorSet();

        for (AnnotationMirror anno : annos) {
            AnnotationMirror boundAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(boundAnnos, anno);
            assert boundAnno != null;

            if (!qualHierarchy.isSubtypeQualifiersOnly(anno, boundAnno)) {
                results.add(boundAnno);
            } else {
                results.add(anno);
            }
        }
        return results;
    }

    /**
     * Returns the set of qualifiers that are the upper bound for a type use if no other bound is
     * specified for the type.
     *
     * <p>This implementation returns the top qualifiers by default. Subclass may override to return
     * different qualifiers.
     *
     * @return the set of qualifiers that are the upper bound for a type use if no other bound is
     *     specified for the type
     */
    protected AnnotationMirrorSet getDefaultTypeDeclarationBounds() {
        return qualHierarchy.getTopAnnotations();
    }

    /**
     * Returns the set of qualifiers that should be applied to unannotated uses of the given
     * element, as specified by {@link org.checkerframework.framework.qual.DefaultQualifierForUse}.
     *
     * <p>This implementation always returns an empty set, because {@code @DefaultQualifierForUse}
     * is implemented by {@link
     * org.checkerframework.framework.type.typeannotator.DefaultQualifierForUseTypeAnnotator}, which
     * only a {@link GenericAnnotatedTypeFactory} creates. {@code GenericAnnotatedTypeFactory}
     * overrides this to consult that annotator.
     *
     * @param element the element
     * @return the set of default-for-use qualifiers; empty in this implementation
     */
    protected AnnotationMirrorSet getDefaultAnnosForUses(Element element) {
        return AnnotationMirrorSet.emptySet();
    }

    /**
     * Returns the type of the extends or implements clause.
     *
     * <p>The primary qualifier is either an explicit annotation on {@code clause}, or it is the
     * qualifier upper bounds for uses of the type of the clause. The type arguments, including
     * those of enclosing types, get the defaults of the class that declares the clause, as in
     * {@link #getAnnotatedTypeFromHeaderTypeTree}, which computes the supertypes of that class.
     *
     * @param clause tree that represents an extends or implements clause
     * @return the type of the extends or implements clause
     */
    public AnnotatedTypeMirror getTypeOfExtendsImplements(Tree clause) {
        AnnotatedTypeMirror fromTypeTree = fromTypeTree(clause);
        AnnotationMirrorSet bound = getTypeDeclarationBounds(fromTypeTree.getUnderlyingType());
        fromTypeTree.addMissingAnnotations(bound);
        Tree parent = parentOfExtendsImplements(clause);
        NewClassTree newClassTree = parent instanceof NewClassTree ? (NewClassTree) parent : null;
        ClassTree classTree =
                newClassTree != null ? newClassTree.getClassBody() : (ClassTree) parent;
        TypeElement classElement = TreeUtils.elementFromDeclaration(classTree);
        if (newClassTree != null
                && fromTypeTree.getKind() == TypeKind.DECLARED
                && ((AnnotatedDeclaredType) fromTypeTree).getEnclosingType() != null) {
            // In outer.new Inner() {}, the enclosing type is that of outer.
            // It is not written in the clause, so it does not get defaults.
            AnnotatedDeclaredType superclass =
                    getAnnotatedType(classElement).directSupertypes().get(0);
            ((AnnotatedDeclaredType) fromTypeTree).setEnclosingType(superclass.getEnclosingType());
        }
        // Do not use the overload for trees; see getAnnotatedTypeFromHeaderTypeTree.
        addComputedTypeAnnotations(classElement, fromTypeTree);
        if (newClassTree != null) {
            // An anonymous class's supertype is annotated by its creation expression, as in `new
            // @HERE Class() {}`. Do this after the defaulting, which would otherwise overwrite the
            // written annotation.
            for (AnnotationMirror anno : getExplicitNewClassAnnos(newClassTree)) {
                // The clause can have several annotations in one hierarchy. That is an error, which
                // is reported for the creation expression. Keep only one of them here.
                while (fromTypeTree.removeAnnotationInHierarchy(anno)) {}
                fromTypeTree.addAnnotation(anno);
            }
        }
        return fromTypeTree;
    }

    /**
     * Returns the class instance creation that {@code clause} belongs to if it is the extends or
     * implements clause of an anonymous class, and the class that declares it otherwise.
     *
     * <p>In javac's AST, the clause of an anonymous class is shared with {@code
     * NewClassTree.clazz}. Depending on traversal or cache order, the parent of the clause in its
     * path may be the {@code NewClassTree} directly or the anonymous {@code ClassTree}, whose
     * parent is the {@code NewClassTree}.
     *
     * <p>javac attaches an annotation in {@code new @HERE Class() {}} to the modifiers of the
     * anonymous class in Java 11 and lower, and to the clause itself in Java 12 and later; {@link
     * #getExplicitNewClassAnnos} reconciles the two.
     *
     * @param clause an extends or implements clause in the current compilation unit
     * @return a {@code NewClassTree} for an anonymous class, or a {@code ClassTree}
     */
    private Tree parentOfExtendsImplements(Tree clause) {
        TreePath path = getPath(clause);
        TreePath parentPath = path == null ? null : path.getParentPath();
        if (parentPath == null) {
            throw new BugInCF("No class for extends or implements clause %s", clause);
        }
        Tree parent = parentPath.getLeaf();
        if (parent instanceof ClassTree && parentPath.getParentPath() != null) {
            Tree grandparent = parentPath.getParentPath().getLeaf();
            if (grandparent instanceof NewClassTree) {
                return grandparent;
            }
        }
        return parent;
    }

    // **********************************************************************
    // Factories for annotated types that do not account for default qualifiers.
    // They only include qualifiers explicitly inserted by the user.
    // **********************************************************************

    /**
     * Creates an AnnotatedTypeMirror for {@code elt} that includes: annotations explicitly written
     * on the element and annotations from stub files. A method that the compiler generated for a
     * record gets the annotations of the {@code java.lang.Record} method that it implements; see
     * {@link #applyRecordMethodTypesToGeneratedMethod}.
     *
     * <p>Does not include default qualifiers. To obtain them, use {@link
     * #getAnnotatedType(Element)}.
     *
     * <p>Does not include fake overrides from the stub file.
     *
     * @param elt the element
     * @return AnnotatedTypeMirror of the element with explicitly-written and stub file annotations
     */
    public AnnotatedTypeMirror fromElement(Element elt) {
        if (shouldCache) {
            AnnotatedTypeMirror cached = elementCache.get(elt);
            if (cached != null) {
                return cached.deepCopy();
            }
        }
        if (elt.getKind() == ElementKind.PACKAGE) {
            return toAnnotatedType(elt.asType(), false);
        }
        AnnotatedTypeMirror type;

        // Because of a bug in Java 8, annotations on type parameters are not stored in elements, so
        // get explicit annotations from the tree. (This bug has been fixed in Java 9.)  Also, since
        // annotations computed by the AnnotatedTypeFactory are stored in the element, the
        // annotations have to be retrieved from the tree so that only explicit annotations are
        // returned.
        Tree decl = declarationFromElement(elt);

        if (decl == null) {
            // An annotation file annotates code that is not being compiled: "if file A.java is
            // being compiled, then by default any stub for class A is ignored" (the manual,
            // "Using stub classes"); -AmergeStubsWithSource, handled below, is how a user asks for
            // both. Test that by where the element is declared, not by the absence of a tree:
            // declarationFromElement returns null for a source element too, whenever `root` is
            // unset and for a member javac synthesizes and has no tree for, such as a record's
            // canonical constructor and its accessors.
            if (!ElementUtils.isElementFromSourceCode(elt)) {
                type = stubTypes.getAnnotatedTypeMirror(elt);
            } else {
                type = null;
            }
            if (type == null) {
                type = toAnnotatedType(elt.asType(), ElementUtils.isTypeDeclaration(elt));
                ElementAnnotationApplier.apply(type, elt, this);
                applyRecordMethodTypesToGeneratedMethod(elt, type);
            }
        } else if (decl instanceof ClassTree) {
            type = fromClass((ClassTree) decl);
        } else if (decl instanceof VariableTree) {
            type = fromMember(decl);
        } else if (decl instanceof MethodTree) {
            type = fromMember(decl);
        } else if (decl instanceof TypeParameterTree) {
            type = fromTypeTree(decl);
        } else {
            throw new BugInCF(
                    "AnnotatedTypeFactory.fromElement: cannot be here. decl: "
                            + decl.getKind()
                            + " elt: "
                            + elt);
        }

        type = mergeAnnotationFileAnnosIntoType(type, elt, ajavaTypes);
        if (currentFileAjavaTypes != null) {
            type = mergeAnnotationFileAnnosIntoType(type, elt, currentFileAjavaTypes);
        }

        if (mergeStubsWithSource) {
            if (debugStubParser) {
                System.out.printf("fromElement: mergeStubsIntoType(%s, %s)", type, elt);
            }
            type = mergeAnnotationFileAnnosIntoType(type, elt, stubTypes);
            if (debugStubParser) {
                System.out.printf(" => %s%n", type);
            }
        }
        // Caching is disabled if annotation files are being parsed, because calls to this
        // method before the annotation files are fully read can return incorrect results.
        if (shouldCache && !isParsingAnnotationFile() && !isFlowDependentParameter(elt)) {
            elementCache.put(elt, frozenDeepCopy(type));
        }
        return type;
    }

    /**
     * If {@code elt} is an {@code equals}, {@code hashCode}, or {@code toString} method that the
     * compiler generated for a record in checked code, gives {@code type} the annotations of the
     * type of the {@code java.lang.Record} method that it implements. Such a method has no tree, so
     * without this it would get the defaults of its record, which need not be a valid override: for
     * example, a non-null parameter for {@code equals}, which accepts null. In unchecked code, the
     * defaults for unchecked code apply instead, as to any other method.
     *
     * @param elt an element that has no declaration tree
     * @param type the type of {@code elt}; side-effected by this method
     */
    private void applyRecordMethodTypesToGeneratedMethod(Element elt, AnnotatedTypeMirror type) {
        // While an annotation file is parsed, the type of the java.lang.Record method may be
        // incomplete. The type of a method of a record from a class file that an annotation file
        // declares comes from that file; for source code, the type from an annotation file is
        // merged into the copied one afterwards.
        if (isParsingAnnotationFile()
                || elt.getKind() != ElementKind.METHOD
                || !ElementUtils.isRecordElement(elt.getEnclosingElement())
                || !isGeneratedRecordMethod((ExecutableElement) elt)
                || hasUncheckedDefaults(elt)) {
            return;
        }
        ExecutableElement method = (ExecutableElement) elt;
        TypeElement record = (TypeElement) method.getEnclosingElement();
        Element recordClass = ((DeclaredType) record.getSuperclass()).asElement();
        // An accessor never overrides a method of java.lang.Record: javac rejects a record
        // component named after a no-argument method of Object, and a component named "equals"
        // has an accessor that takes no argument.
        for (ExecutableElement recordMethod :
                ElementFilter.methodsIn(recordClass.getEnclosedElements())) {
            if (elements.overrides(method, recordMethod, record)) {
                replaceAnnotations(getAnnotatedType(recordMethod), type);
                return;
            }
        }
    }

    /**
     * Returns true if {@code method}, a method of a record, was generated by the compiler. javac
     * marks such a method in source code, but not in a class file; there, a generated method is
     * final and has no type annotations. A hand-written final method without type annotations is
     * therefore treated as generated, too.
     *
     * @param method a method of a record
     * @return true if {@code method} was generated by the compiler
     */
    private static boolean isGeneratedRecordMethod(ExecutableElement method) {
        if (ElementUtils.isElementFromSourceCode(method)) {
            return ElementUtils.isAutoGeneratedRecordMember(method);
        }
        return method.getModifiers().contains(Modifier.FINAL)
                && ((Symbol) method).getRawTypeAttributes().isEmpty();
    }

    /**
     * Returns the primary annotations on the type that {@link #fromElement(Element)} computes for
     * {@code elt}, without the defensive deep copy that {@code fromElement} makes on every cache
     * hit.
     *
     * <p>{@code fromElement} hands out a freshly deep-copied, mutable type so that callers may
     * modify it. Callers that only read an element's primary annotations do not need that copy:
     * when the type is cached, this returns the cached type's primary annotations directly. {@link
     * AnnotatedTypeMirror#getAnnotations()} already returns an unmodifiable set, and cached types
     * are never mutated, so the result is safe to read. The result must not be retained and
     * mutated.
     *
     * @param elt the element
     * @return the primary annotations {@code fromElement} would put on {@code elt}'s type; the
     *     caller must treat the result as read-only
     */
    public AnnotationMirrorSet getElementAnnotations(Element elt) {
        if (shouldCache) {
            AnnotatedTypeMirror cached = elementCache.get(elt);
            if (cached != null) {
                return cached.getAnnotations();
            }
        }
        return fromElement(elt).getAnnotations();
    }

    /**
     * Returns an AnnotatedDeclaredType with explicit annotations from the ClassTree {@code tree}.
     *
     * @param tree the class declaration
     * @return AnnotatedDeclaredType with explicit annotations from {@code tree}
     */
    private AnnotatedDeclaredType fromClass(ClassTree tree) {
        return TypeFromTree.fromClassTree(this, tree);
    }

    /**
     * Creates an AnnotatedTypeMirror for a variable or method declaration tree. The
     * AnnotatedTypeMirror contains annotations explicitly written on the tree, and possibly others
     * as described below.
     *
     * <p>If a VariableTree is a parameter to a lambda, this method also adds annotations from the
     * declared type of the functional interface and the executable type of its method.
     *
     * <p>The returned AnnotatedTypeMirror also contains explicitly written annotations from any
     * ajava file and if {@code -AmergeStubsWithSource} is passed, it also merges any explicitly
     * written annotations from stub files.
     *
     * @param tree a {@link MethodTree} or {@link VariableTree}
     * @return AnnotatedTypeMirror with explicit annotations from {@code tree}
     */
    private AnnotatedTypeMirror fromMember(Tree tree) {
        if (!(tree instanceof MethodTree || tree instanceof VariableTree)) {
            throw new BugInCF(
                    "AnnotatedTypeFactory.fromMember: not a method or variable declaration: "
                            + tree);
        }
        // The declaration type of a parameter for which isFlowDependentParameter holds can depend
        // on the dataflow store. It is never cached in fromMemberTreeCache, only in
        // flowDependentParameterTypes while it cannot change.
        Element flowDependentParameter = null;
        if (tree instanceof VariableTree) {
            Element elt = TreeUtils.elementFromDeclaration((VariableTree) tree);
            if (isFlowDependentParameter(elt)) {
                flowDependentParameter = elt;
            }
        }
        IdentityHashMap<Tree, AnnotatedTypeMirror> cache;
        if (!shouldCache) {
            cache = null;
        } else if (flowDependentParameter == null) {
            cache = fromMemberTreeCache;
        } else if (canCacheFlowDependentParameterType(flowDependentParameter)) {
            cache = flowDependentParameterTypes;
        } else {
            cache = null;
        }
        if (cache != null) {
            AnnotatedTypeMirror cached = cache.get(tree);
            if (cached != null) {
                return cached.deepCopy();
            }
        }
        AnnotatedTypeMirror result = TypeFromTree.fromMember(this, tree);

        result = mergeAnnotationFileAnnosIntoType(result, tree, ajavaTypes);
        if (currentFileAjavaTypes != null) {
            result = mergeAnnotationFileAnnosIntoType(result, tree, currentFileAjavaTypes);
        }

        if (mergeStubsWithSource) {
            if (debugStubParser) {
                System.out.printf("fromClass: mergeStubsIntoType(%s, %s)", result, tree);
            }
            result = mergeAnnotationFileAnnosIntoType(result, tree, stubTypes);
            if (debugStubParser) {
                System.out.printf(" => %s%n", result);
            }
        }

        // While type argument inference is running, the type of a lambda parameter can come from
        // the partial result of the inference of the enclosing invocation, so it is not cached in
        // flowDependentParameterTypes. Reading it there is fine: a type computed outside inference
        // is the complete one, as for the cached types of flow-dependent expressions.
        if (cache != null
                && (flowDependentParameter == null
                        || !(isInferring() || isInferringStandalone()))) {
            cache.put(tree, frozenDeepCopy(result));
        }

        return result;
    }

    /**
     * Merges types from annotation files for {@code tree} into {@code type} by taking the greatest
     * lower bound of the annotations in both.
     *
     * @param type the type to apply annotation file types to
     * @param tree the tree from which to read annotation file types
     * @param source storage for current annotation file annotations
     * @return the given type, side-effected to add the annotation file types
     */
    private AnnotatedTypeMirror mergeAnnotationFileAnnosIntoType(
            @Nullable AnnotatedTypeMirror type, Tree tree, AnnotationFileElementTypes source) {
        Element elt = TreeUtils.elementFromTree(tree);
        return mergeAnnotationFileAnnosIntoType(type, elt, source);
    }

    /**
     * A scanner used to combine annotations from two AnnotatedTypeMirrors. The scanner requires
     * {@link #qualHierarchy}, which is set in {@link #postInit()} rather than the construtor, so
     * lazily initialize this field before use.
     */
    private @MonotonicNonNull AnnotatedTypeCombiner annotatedTypeCombiner = null;

    /**
     * Merges types from annotation files for {@code elt} into {@code type} by taking the greatest
     * lower bound of the annotations in both.
     *
     * @param type the type to apply annotation file types to
     * @param elt the element from which to read annotation file types
     * @param source storage for current annotation file annotations
     * @return the type, side-effected to add the annotation file types
     */
    protected AnnotatedTypeMirror mergeAnnotationFileAnnosIntoType(
            @Nullable AnnotatedTypeMirror type, Element elt, AnnotationFileElementTypes source) {
        AnnotatedTypeMirror typeFromFile = source.getAnnotatedTypeMirror(elt);
        if (typeFromFile == null) {
            return type;
        }
        if (type == null) {
            return typeFromFile;
        }
        if (annotatedTypeCombiner == null) {
            annotatedTypeCombiner = new AnnotatedTypeCombiner(qualHierarchy);
        }
        // Must merge (rather than only take the annotation file type if it is a subtype) to support
        // WPI.
        annotatedTypeCombiner.visit(typeFromFile, type);
        return type;
    }

    /**
     * Creates an AnnotatedTypeMirror for an ExpressionTree. The AnnotatedTypeMirror contains
     * explicit annotations written on the expression and for some expressions, annotations from
     * sub-expressions that could have been explicitly written, defaulted, refined, or otherwise
     * computed. (Expressions whose type include annotations from sub-expressions are:
     * ArrayAccessTree, ConditionalExpressionTree, IdentifierTree, MemberSelectTree, and
     * MethodInvocationTree.)
     *
     * <p>For example, the AnnotatedTypeMirror returned for an array access expression is the fully
     * annotated type of the array component of the array being accessed.
     *
     * @param tree an expression
     * @return AnnotatedTypeMirror of the expressions either fully-annotated or partially annotated
     *     depending on the kind of expression
     * @see TypeFromExpressionVisitor
     */
    private AnnotatedTypeMirror fromExpression(ExpressionTree tree) {
        // The type of a flow-dependent expression is computed from the refined types of its
        // subexpressions, so caching it while those can still change would cache incorrect
        // annotations (see Issue #602).
        boolean read;
        boolean write;
        if (!shouldCache) {
            read = write = false;
        } else if (!isFlowDependent(tree)) {
            read = write = true;
        } else if (isInferring()) {
            // The expressions that are part of a running type argument inference problem are
            // typed without inferring their type arguments, so their types must not be cached.
            // A type that was cached outside inference can be used, which avoids exponential time
            // for chains of generic method calls (Issue2853).
            read = canUseCachedFlowDependentType(tree);
            write = false;
        } else {
            read = canUseCachedFlowDependentType(tree);
            write = canCacheFlowDependentType(tree);
        }
        if (read) {
            AnnotatedTypeMirror cached = fromExpressionTreeCache.get(tree);
            if (cached != null) {
                return cached.deepCopy();
            }
        }

        AnnotatedTypeMirror result = TypeFromTree.fromExpression(this, tree);

        if (write) {
            fromExpressionTreeCache.put(tree, frozenDeepCopy(result));
        }
        return result;
    }

    /**
     * Returns true if {@link TypeFromExpressionVisitor} computes the type of {@code tree} from the
     * annotated types of its subexpressions or from type argument inference, which both depend on
     * the dataflow store and on whether type argument inference is running.
     *
     * <p>An identifier that refers to a parameter whose declared type depends on the store (see
     * {@link #isFlowDependentParameter}) is flow-dependent. Other identifiers, including {@code
     * this} and {@code super}, and {@code C.this} are not flow-dependent: their types are cached on
     * the first query and reused in every later phase. A factory's {@link #getSelfType} may still
     * read the dataflow store, as the Initialization Checker's does to choose the type frame of
     * {@code this}. The type it then caches is the one computed from the store before the tree's
     * node when the transfer function of that node first queried it during the analysis of its CFG.
     * A later query, with the cache or with {@code -AatfDoNotCache}, reads the store before that
     * node as well, whether it comes from the finished analysis or from a re-run of the node's
     * block ({@code AbstractAnalysis#getStoreBefore(Tree, Map)}).
     *
     * @param tree an expression tree without enclosing parentheses
     * @return true if the type of {@code tree} that {@link #fromExpression} computes can depend on
     *     the dataflow store
     */
    private boolean isFlowDependent(ExpressionTree tree) {
        switch (tree.getKind()) {
            case IDENTIFIER:
                // The declared type of some lambda parameters depends on the store.
                Element param = TreeUtils.elementFromUse((IdentifierTree) tree);
                return param != null && isFlowDependentParameter(param);
            case METHOD_INVOCATION:
            case NEW_CLASS:
            case CONDITIONAL_EXPRESSION:
            case ARRAY_ACCESS:
                return true;
            case MEMBER_SELECT:
                // A field access uses the refined type of its receiver.
                Element elt = TreeUtils.elementFromUse((MemberSelectTree) tree);
                return elt != null && elt.getKind().isField() && !ElementUtils.isStatic(elt);
            case ASSIGNMENT:
                return isFlowDependent(
                        TreeUtils.withoutParens(((AssignmentTree) tree).getVariable()));
            default:
                return TreeUtils.isSwitchExpression(tree);
        }
    }

    /**
     * Returns true if type argument inference may be running. The expressions that are part of a
     * running inference problem are typed without inferring their type arguments, so their types
     * must not be cached. A checker with its own {@link TypeArgumentInference} never caches them.
     *
     * @return true if type argument inference may be running
     */
    /*package-private*/ boolean isInferring() {
        return !(typeArgumentInference instanceof DefaultTypeArgumentInference)
                || ((DefaultTypeArgumentInference) typeArgumentInference).isInferring();
    }

    /**
     * Removes the cached types of {@code elt}, if types are cached.
     *
     * @param elt an element
     */
    /*package-private*/ void removeFromElementCaches(Element elt) {
        if (elementCache != null) {
            elementCache.remove(elt);
        }
        if (elementTypeCache != null) {
            elementTypeCache.remove(elt);
        }
    }

    /**
     * Returns true if the declaration type of {@code param}, a parameter for which {@link
     * #isFlowDependentParameter} holds, cannot change as long as this method returns true for it,
     * so that it can be computed once and reused in the meantime. This implementation, which
     * performs no dataflow analysis, returns true.
     *
     * @param param a parameter for which {@link #isFlowDependentParameter} holds
     * @return true if the declaration type of {@code param} can be cached for now
     */
    protected boolean canCacheFlowDependentParameterType(Element param) {
        return true;
    }

    /**
     * Removes the cached declaration types of the parameters for which {@link
     * #isFlowDependentParameter} holds. See {@link #canCacheFlowDependentParameterType(Element)}.
     */
    /*package-private*/ void clearFlowDependentParameterTypes() {
        flowDependentParameterTypes.clear();
    }

    /**
     * Returns true if {@code elt} is a parameter whose declared type can depend on the dataflow
     * store: a parameter of an implicitly typed lambda that is in a loop or a {@code finally} block
     * of the method or initializer that contains it, possibly in another lambda. The type of such a
     * parameter is inferred from the invocation or assignment that encloses the lambda, whose type
     * can depend on the refined types of its subexpressions. The dataflow analysis computes those
     * types more than once: in each pass over a loop, and in each copy of a {@code finally} block,
     * one for each way of leaving the {@code try} statement. Its types are therefore not cached as
     * declared types, and an identifier that refers to it is {@linkplain #isFlowDependent
     * flow-dependent}.
     *
     * <p>Outside loops and {@code finally} blocks, the enclosing expression is typed once in each
     * analysis of the method. When the result type of a lambda changes, the method is analyzed
     * again, and {@link GenericAnnotatedTypeFactory} removes the cached types of the parameters of
     * its lambdas, so they are computed again from the new results.
     *
     * @param elt an element
     * @return true if {@code elt} is a parameter whose declared type can depend on the dataflow
     *     store
     */
    private boolean isFlowDependentParameter(Element elt) {
        if (elt.getKind() != ElementKind.PARAMETER) {
            return false;
        }
        Boolean result = flowDependentParameters.get(elt);
        if (result == null) {
            result = computeIsFlowDependentParameter(elt);
            flowDependentParameters.put(elt, result);
        }
        return result;
    }

    /**
     * Computes {@link #isFlowDependentParameter} for a parameter.
     *
     * @param param a parameter
     * @return true if {@code param} is a parameter whose declared type can depend on the dataflow
     *     store
     */
    private boolean computeIsFlowDependentParameter(Element param) {
        Tree decl = declarationFromElement(param);
        if (decl == null) {
            // A parameter that is not declared in source code is not a lambda parameter.
            return false;
        }
        TreePath path = getPath(decl);
        if (path == null || path.getParentPath() == null) {
            // The declaration is not in the current compilation unit, so it is not analyzed.
            return false;
        }
        Tree lambda = path.getParentPath().getLeaf();
        if (!(lambda instanceof LambdaExpressionTree)
                || !TreeUtils.isImplicitlyTypedLambda(lambda)) {
            return false;
        }
        Tree child = lambda;
        for (TreePath p = path.getParentPath().getParentPath(); p != null; p = p.getParentPath()) {
            Tree leaf = p.getLeaf();
            @SuppressWarnings("interning:not.interned") // Looking for the exact tree.
            boolean isFinallyBlock =
                    leaf instanceof TryTree && ((TryTree) leaf).getFinallyBlock() == child;
            if (leaf instanceof WhileLoopTree
                    || leaf instanceof DoWhileLoopTree
                    || leaf instanceof ForLoopTree
                    || leaf instanceof EnhancedForLoopTree
                    || isFinallyBlock) {
                return true;
            }
            if (leaf instanceof MethodTree || TreeUtils.isClassTree(leaf)) {
                return false;
            }
            child = leaf;
        }
        return false;
    }

    /**
     * Returns true if a cached type of the flow-dependent expression {@code tree} (see {@link
     * #isFlowDependent(ExpressionTree)}) is still correct, i.e., the refined types of the
     * expressions it was computed from have not changed since it was cached. This implementation,
     * which performs no dataflow analysis, returns true.
     *
     * <p>A factory that computes the types of expressions from another factory's dataflow results,
     * such as the Initialization Checker's from the {@code InitializationFieldAccessSubchecker}'s,
     * relies on the order of the checkers: the subchecker finishes the compilation unit before the
     * parent checker's visitor runs. It may keep this default only as long as it is not queried
     * earlier. A factory that can be queried earlier must override this method and {@link
     * #canCacheFlowDependentType(ExpressionTree)}.
     *
     * <p>{@link #isAnonymousDiamondSupertypeFinal} has the same default for the same reason.
     *
     * @param tree a flow-dependent expression
     * @return true if a cached type of {@code tree} can be used
     */
    protected boolean canUseCachedFlowDependentType(ExpressionTree tree) {
        return true;
    }

    /**
     * Returns true if the type of the flow-dependent expression {@code tree} (see {@link
     * #isFlowDependent(ExpressionTree)}) can be cached, i.e., it is computed from refined types
     * that remain correct as long as {@link #canUseCachedFlowDependentType(ExpressionTree)} holds.
     * The type of a poly expression whose type arguments are inferred together with an enclosing
     * invocation also depends on the other arguments of that invocation, not only on its own
     * subexpressions. This implementation, which performs no dataflow analysis, returns true.
     *
     * @param tree a flow-dependent expression
     * @return true if the type of {@code tree} can be cached
     */
    protected boolean canCacheFlowDependentType(ExpressionTree tree) {
        return true;
    }

    /**
     * Creates an AnnotatedTypeMirror for the tree. The AnnotatedTypeMirror contains annotations
     * explicitly written on the tree. It also adds type arguments to raw types that include
     * annotations from the element declaration of the type {@link #fromElement(Element)}.
     *
     * <p>Called on the following trees: AnnotatedTypeTree, ArrayTypeTree, ParameterizedTypeTree,
     * PrimitiveTypeTree, TypeParameterTree, WildcardTree, UnionType, IntersectionTypeTree, and
     * IdentifierTree, MemberSelectTree.
     *
     * @param tree the type tree
     * @return the (partially) annotated type of the type in the AST
     */
    /*package-private*/ final AnnotatedTypeMirror fromTypeTree(Tree tree) {
        if (shouldCache) {
            AnnotatedTypeMirror cached = fromTypeTreeCache.get(tree);
            if (cached != null) {
                return cached.deepCopy();
            }
        }

        AnnotatedTypeMirror result = TypeFromTree.fromTypeTree(this, tree);

        if (shouldCache) {
            fromTypeTreeCache.put(tree, frozenDeepCopy(result));
        }
        return result;
    }

    // **********************************************************************
    // Customization methods meant to be overridden by subclasses to include
    // defaulted annotations
    // **********************************************************************

    /**
     * Changes annotations on a type obtained from a {@link Tree}. By default, this method does
     * nothing. GenericAnnotatedTypeFactory uses this method to implement defaulting and inference
     * (flow-sensitive type refinement). Its subclasses usually override it only to customize
     * default annotations.
     *
     * <p>Subclasses that override this method should also override {@link
     * #addComputedTypeAnnotations(Element, AnnotatedTypeMirror)}.
     *
     * @param tree an AST node
     * @param type the type obtained from {@code tree}
     */
    protected void addComputedTypeAnnotations(Tree tree, AnnotatedTypeMirror type) {
        // Pass.
    }

    /**
     * Changes annotations on a type obtained from an {@link Element}. By default, this method does
     * nothing. GenericAnnotatedTypeFactory uses this method to implement defaulting.
     *
     * <p>Subclasses that override this method should also override {@link
     * #addComputedTypeAnnotations(Tree, AnnotatedTypeMirror)}.
     *
     * @param elt an element
     * @param type the type obtained from {@code elt}, or, if {@code elt} is a class, a supertype
     *     that is written in its extends or implements clause; then {@code elt} determines the
     *     defaults, but is not the element of {@code type}
     */
    protected void addComputedTypeAnnotations(Element elt, AnnotatedTypeMirror type) {
        // Pass.
    }

    /**
     * Adds default annotations to {@code type}. This method should only be used in places where the
     * correct annotations cannot be computed because of type argument of raw types. (See {@link
     * AnnotatedWildcardType#isTypeArgOfRawType()}.)
     *
     * @param type annotated type to which default annotations are added
     */
    public void addDefaultAnnotations(AnnotatedTypeMirror type) {
        // Pass.
    }

    /**
     * A callback method for the AnnotatedTypeFactory subtypes to customize directSupertypes().
     * Overriding methods should merely change the annotations on the supertypes, without adding or
     * removing new types.
     *
     * <p>The default provided implementation adds {@code type} annotations to {@code supertypes}.
     * This allows the {@code type} and its supertypes to have the qualifiers.
     *
     * @param type the type whose supertypes are desired
     * @param supertypes the supertypes as specified by the base AnnotatedTypeFactory
     */
    protected void postDirectSuperTypes(
            AnnotatedTypeMirror type, List<? extends AnnotatedTypeMirror> supertypes) {
        // Use the effective annotations here to get the correct annotations
        // for type variables and wildcards.
        AnnotationMirrorSet annotations = type.getEffectiveAnnotations();
        for (AnnotatedTypeMirror supertype : supertypes) {
            if (!annotations.equals(supertype.getEffectiveAnnotations())) {
                supertype.clearAnnotations();
                // TODO: is this correct for type variables and wildcards?
                supertype.addAnnotations(annotations);
            }
            if (viewpointAdapter != null) {
                AnnotatedTypeMirror adapted = viewpointAdapter.viewpointAdaptType(type, supertype);
                supertype.replaceAnnotations(adapted.getAnnotationsField());
                if (supertype.getKind() == TypeKind.DECLARED) {
                    AnnotatedDeclaredType superDeclared = (AnnotatedDeclaredType) supertype;
                    superDeclared.setTypeArguments(
                            ((AnnotatedDeclaredType) adapted).getTypeArguments());
                }
            }
        }
    }

    /**
     * A callback method for the AnnotatedTypeFactory subtypes to customize
     * AnnotatedTypes.asMemberOf(). Overriding methods should merely change the annotations on the
     * subtypes, without changing the types.
     *
     * @param type the annotated type of the element
     * @param owner the annotated type of the receiver of the accessing tree
     * @param element the element of the field or method
     */
    public void postAsMemberOf(
            AnnotatedTypeMirror type, AnnotatedTypeMirror owner, Element element) {
        if (element.getKind() == ElementKind.FIELD) {
            addAnnotationFromFieldInvariant(type, owner, (VariableElement) element);
        }
        addComputedTypeAnnotations(element, type);

        if (viewpointAdapter != null && type.getKind() != TypeKind.EXECUTABLE) {
            viewpointAdapter.viewpointAdaptMember(owner, element, type);
        }
    }

    /**
     * Adds the qualifier specified by a field invariant for {@code field} to {@code type}.
     *
     * @param type annotated type to which the annotation is added
     * @param accessedVia the annotated type of the receiver of the accessing tree. (Only used to
     *     get the type element of the underling type.)
     * @param field element representing the field
     */
    protected void addAnnotationFromFieldInvariant(
            AnnotatedTypeMirror type, AnnotatedTypeMirror accessedVia, VariableElement field) {
        TypeMirror declaringType = accessedVia.getUnderlyingType();
        // Find the first upper bound that isn't a wildcard or type variable
        while (declaringType.getKind() == TypeKind.WILDCARD
                || declaringType.getKind() == TypeKind.TYPEVAR) {
            if (declaringType.getKind() == TypeKind.WILDCARD) {
                declaringType = TypesUtils.wildUpperBound(declaringType, processingEnv);
            } else if (declaringType.getKind() == TypeKind.TYPEVAR) {
                declaringType = ((TypeVariable) declaringType).getUpperBound();
            }
        }
        TypeElement typeElement = TypesUtils.getTypeElement(declaringType);
        if (ElementUtils.enclosingTypeElement(field).equals(typeElement)) {
            // If the field is declared in the accessedVia class, then the field in the invariant
            // cannot be this field, even if the field has the same name.
            return;
        }

        FieldInvariants invariants = getFieldInvariants(typeElement);
        if (invariants == null) {
            return;
        }
        List<AnnotationMirror> invariantAnnos = invariants.getQualifiersFor(field.getSimpleName());
        type.replaceAnnotations(invariantAnnos);
    }

    /**
     * Returns the field invariants for the given class, as expressed by the user in {@link
     * FieldInvariant @FieldInvariant} method annotations.
     *
     * <p>Subclasses may implement their own field invariant annotations if {@link
     * FieldInvariant @FieldInvariant} is not expressive enough. They must override this method to
     * properly create AnnotationMirror and also override {@link
     * #getFieldInvariantDeclarationAnnotations()} to return their field invariants.
     *
     * @param element class for which to get invariants
     * @return field invariants for {@code element}
     */
    public @Nullable FieldInvariants getFieldInvariants(TypeElement element) {
        if (element == null) {
            return null;
        }
        AnnotationMirror fieldInvarAnno = getDeclAnnotation(element, FieldInvariant.class);
        if (fieldInvarAnno == null) {
            return null;
        }
        List<String> fields =
                AnnotationUtils.getElementValueArray(
                        fieldInvarAnno, fieldInvariantFieldElement, String.class);
        List<@CanonicalName Name> classes =
                AnnotationUtils.getElementValueClassNames(
                        fieldInvarAnno, fieldInvariantQualifierElement);
        List<AnnotationMirror> qualifiers =
                CollectionsPlume.mapList(
                        name ->
                                // Calling AnnotationBuilder.fromName (which ignores
                                // elements/fields) is acceptable because @FieldInvariant
                                // does not handle classes with elements/fields.
                                AnnotationBuilder.fromName(elements, name),
                        classes);
        if (qualifiers.size() == 1) {
            while (fields.size() > qualifiers.size()) {
                qualifiers.add(qualifiers.get(0));
            }
        }
        if (fields.size() != qualifiers.size()) {
            // The user wrote a malformed @FieldInvariant annotation, so just return a malformed
            // FieldInvariants object.  The BaseTypeVisitor will issue an error.
            return new FieldInvariants(fields, qualifiers, this);
        }

        // Only keep qualifiers that are supported by this checker.  (The other qualifiers cannot
        // be checked by this checker, so they must be ignored.)
        List<String> annotatedFields = new ArrayList<>();
        List<AnnotationMirror> supportedQualifiers = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            if (isSupportedQualifier(qualifiers.get(i))) {
                annotatedFields.add(fields.get(i));
                supportedQualifiers.add(qualifiers.get(i));
            }
        }
        if (annotatedFields.isEmpty()) {
            return null;
        }

        return new FieldInvariants(annotatedFields, supportedQualifiers, this);
    }

    /**
     * Returns the element of {@code annoTrees} that is a use of one of the field invariant
     * annotations (as specified via {@link #getFieldInvariantDeclarationAnnotations()}. If one
     * isn't found, null is returned.
     *
     * @param annoTrees list of trees to search; the result is one of the list elements, or null
     * @return the AnnotationTree that is a use of one of the field invariant annotations, or null
     *     if one isn't found
     */
    public @Nullable AnnotationTree getFieldInvariantAnnotationTree(
            @Nullable List<? extends AnnotationTree> annoTrees) {
        List<AnnotationMirror> annos = TreeUtils.annotationsFromTypeAnnotationTrees(annoTrees);
        for (int i = 0; i < annos.size(); i++) {
            for (Class<? extends Annotation> clazz : getFieldInvariantDeclarationAnnotations()) {
                if (areSameByClass(annos.get(i), clazz)) {
                    return annoTrees.get(i);
                }
            }
        }
        return null;
    }

    /** The classes of field invariant annotations. */
    private final Set<Class<? extends Annotation>> fieldInvariantDeclarationAnnotations =
            Collections.singleton(FieldInvariant.class);

    /**
     * Returns the set of classes of field invariant annotations.
     *
     * @return the set of classes of field invariant annotations
     */
    protected Set<Class<? extends Annotation>> getFieldInvariantDeclarationAnnotations() {
        return fieldInvariantDeclarationAnnotations;
    }

    /**
     * Adapt the upper bounds of the type variables of a class relative to the type instantiation.
     * In some type systems, the upper bounds depend on the instantiation of the class. For example,
     * in the Generic Universe Type system, consider a class declaration
     *
     * <pre>{@code   class C<X extends @Peer Object> }</pre>
     *
     * then the instantiation
     *
     * <pre>{@code   @Rep C<@Rep Object> }</pre>
     *
     * is legal. The upper bounds of class C have to be adapted by the main modifier.
     *
     * <p>An example of an adaptation follows. Suppose, I have a declaration:
     *
     * <pre>{@code  class MyClass<E extends List<E>>}</pre>
     *
     * And an instantiation:
     *
     * <pre>{@code  new MyClass<@NonNull String>()}</pre>
     *
     * <p>The upper bound of E adapted to the argument String, would be {@code List<@NonNull
     * String>} and the lower bound would be an AnnotatedNullType.
     *
     * <p>TODO: ensure that this method is consistently used instead of directly querying the type
     * variables.
     *
     * @param type the use of the type
     * @param element the corresponding element
     * @return the adapted bounds of the type parameters
     */
    public List<AnnotatedTypeParameterBounds> typeVariablesFromUse(
            AnnotatedDeclaredType type, TypeElement element) {
        // The declarations are only read: the substitution below copies the bounds.
        AnnotatedDeclaredType generic = getFrozenAnnotatedType(element);
        List<AnnotatedTypeMirror> targs = type.getTypeArguments();
        List<AnnotatedTypeMirror> tvars = generic.getTypeArguments();

        assert targs.size() == tvars.size()
                : "Mismatch in type argument size between " + type + " and " + generic;

        // System.err.printf("TVFU%n  type: %s%n  generic: %s%n", type, generic);

        Map<TypeVariable, AnnotatedTypeMirror> typeParamToTypeArg = new HashMap<>();

        AnnotatedDeclaredType enclosing = type;
        while (enclosing != null) {
            List<AnnotatedTypeMirror> enclosingTArgs = enclosing.getTypeArguments();
            AnnotatedDeclaredType declaredType =
                    getFrozenAnnotatedType((TypeElement) enclosing.getUnderlyingType().asElement());
            List<AnnotatedTypeMirror> enclosingTVars = declaredType.getTypeArguments();
            for (int i = 0; i < enclosingTArgs.size(); i++) {
                AnnotatedTypeVariable enclosingTVar = (AnnotatedTypeVariable) enclosingTVars.get(i);
                typeParamToTypeArg.put(enclosingTVar.getUnderlyingType(), enclosingTArgs.get(i));
            }
            enclosing = enclosing.getEnclosingType();
        }

        List<AnnotatedTypeParameterBounds> res = new ArrayList<>(tvars.size());

        for (AnnotatedTypeMirror atm : tvars) {
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) atm;
            AnnotatedTypeMirror upper =
                    typeVarSubstitutor.substitute(typeParamToTypeArg, atv.getUpperBound());
            AnnotatedTypeMirror lower =
                    typeVarSubstitutor.substitute(typeParamToTypeArg, atv.getLowerBound());
            res.add(new AnnotatedTypeParameterBounds(upper, lower));
        }

        if (viewpointAdapter != null) {
            viewpointAdapter.viewpointAdaptTypeParameterBounds(type, res);
        }
        return res;
    }

    /**
     * Returns the receiver type used to viewpoint-adapt a constructor invocation.
     *
     * @param tree a constructor invocation tree
     * @return the receiver type
     * @see #getReceiverType(ExpressionTree)
     * @see #getMethodReceiverType(MethodInvocationTree)
     */
    public AnnotatedDeclaredType getConstructorReceiverType(NewClassTree tree) {
        // Get the enclosing type of the constructor, if one exists.
        // this.new InnerClass()
        AnnotatedTypeMirror receiverType = getReceiverType(tree);

        // Get the annotations written on the new class tree.
        AnnotatedDeclaredType type =
                (AnnotatedDeclaredType) toAnnotatedType(newClassType(tree, receiverType), false);
        if (!TreeUtils.isDiamondTree(tree)) {
            if (tree.getClassBody() == null) {
                type.setTypeArguments(getExplicitNewClassClassTypeArgs(tree));
            }
        } else {
            type = getAnnotatedType(TypesUtils.getTypeElement(type.underlyingType));
            // Add explicit annotations below.
            type.clearAnnotations();
        }

        AnnotationMirrorSet explicitAnnos = getExplicitNewClassAnnos(tree);
        type.addAnnotations(explicitAnnos);

        AnnotatedDeclaredType enclosingType;
        if (receiverType == null || receiverType.getKind() == TypeKind.DECLARED) {
            enclosingType = (AnnotatedDeclaredType) receiverType;
        } else {
            // The enclosing instance has a type variable or intersection type: use its supertype
            // that is the class that declares the instantiated class.
            TypeElement declaringClass =
                    ElementUtils.strictEnclosingTypeElement(
                            TypesUtils.getTypeElement(TreeUtils.typeOf(tree.getIdentifier())));
            enclosingType =
                    AnnotatedTypes.asSuper(
                            this,
                            receiverType,
                            (AnnotatedDeclaredType)
                                    toAnnotatedType(declaringClass.asType(), false));
        }
        if (enclosingType != null && enclosingType.isFrozen()) {
            // getReceiverType may return a shared frozen cache value; it is embedded in `type` and
            // mutated by addComputedTypeAnnotations below, so copy it first.
            enclosingType = enclosingType.deepCopy();
        }
        type.setEnclosingType(enclosingType);

        // Add computed annotations to the type.
        addComputedTypeAnnotations(tree, type);

        return type;
    }

    /**
     * Returns the Java type of the class that {@code tree} instantiates. It is the type that javac
     * computed, with one exception. For a qualified inner class creation {@code e.new C()}, javac
     * computes the type of {@code C} from a type tree that it builds for the type of {@code e}. If
     * that type has an enclosing type that is a type variable or an intersection type, as the type
     * {@code U.Inner} of {@code u.new Inner()} for a {@code u} of type variable type {@code U},
     * then the type tree names the class without its enclosing type, and javac's type of {@code C}
     * is a member type of a raw type, although the type of {@code e} is not raw. For such a
     * creation, this method returns the type of the declaration of {@code C}. Its type variables
     * are substituted by the type arguments of the enclosing instance when the constructor is
     * viewed as a member of the result of {@link #getConstructorReceiverType(NewClassTree)}.
     *
     * @param tree a constructor invocation tree
     * @param receiverType the type of the enclosing instance of {@code tree}, or null if there is
     *     none
     * @return the Java type of the class that {@code tree} instantiates
     */
    private TypeMirror newClassType(NewClassTree tree, @Nullable AnnotatedTypeMirror receiverType) {
        TypeMirror type = TreeUtils.typeOf(tree);
        if (tree.getEnclosingExpression() == null
                || tree.getClassBody() != null
                || receiverType == null
                || receiverType.getKind() != TypeKind.DECLARED
                || TypesUtils.isRaw(type)
                || !TypesUtils.isRawOrMemberOfRaw(type)) {
            return type;
        }
        TypeElement instantiatedClass = TypesUtils.getTypeElement(type);
        TypeElement declaringClass = ElementUtils.strictEnclosingTypeElement(instantiatedClass);
        if (declaringClass == null) {
            return type;
        }
        // The annotated type of the enclosing instance rather than javac's type of the enclosing
        // expression, which is a member type of a raw type, too, for the second creation in
        // `u.new Inner().new Deeper().new Deepest()`.
        TypeMirror enclosingType =
                TypesUtils.asSuper(
                        receiverType.getUnderlyingType(), declaringClass.asType(), processingEnv);
        if (enclosingType == null || TypesUtils.isRawOrMemberOfRaw(enclosingType)) {
            // The enclosing instance has a raw type, or the class that declares the instantiated
            // class is a raw superclass of its type.
            return type;
        }
        return instantiatedClass.asType();
    }

    /**
     * Returns the receiver type used to viewpoint-adapt a method invocation.
     *
     * @param tree a method invocation tree
     * @return the receiver type, or null if the invocation has no receiver
     * @see #getReceiverType(ExpressionTree)
     * @see #getConstructorReceiverType(NewClassTree)
     */
    public @Nullable AnnotatedTypeMirror getMethodReceiverType(MethodInvocationTree tree) {
        AnnotatedTypeMirror receiverType;
        if (TreeUtils.isSuperConstructorCall(tree) || TreeUtils.isThisConstructorCall(tree)) {
            // super() and this() calls are viewpoint-adapted as if "this" is the receiver, also a
            // qualified superclass constructor invocation `o.super()`: its constructor is that of
            // the superclass of the type of "this", and `o` is only its enclosing instance.
            receiverType = getSelfType(tree);
        } else {
            receiverType = getReceiverType(tree);
        }
        if (receiverType != null && receiverType.getKind() == TypeKind.DECLARED) {
            receiverType = applyCaptureConversion(receiverType);
        }
        return receiverType;
    }

    /**
     * Creates and returns an AnnotatedNullType qualified with {@code annotations}.
     *
     * @param annotations the set of AnnotationMirrors to qualify the returned type with
     * @return AnnotatedNullType qualified with {@code annotations}
     */
    public AnnotatedNullType getAnnotatedNullType(Set<? extends AnnotationMirror> annotations) {
        AnnotatedTypeMirror.AnnotatedNullType nullType =
                (AnnotatedNullType)
                        toAnnotatedType(processingEnv.getTypeUtils().getNullType(), false);
        nullType.addAnnotations(annotations);
        return nullType;
    }

    // **********************************************************************
    // Utilities method for getting specific types from trees or elements
    // **********************************************************************

    /**
     * Returns the implicit receiver type of an expression tree.
     *
     * <p>The result is null for expressions that don't have a receiver, e.g. for a local variable
     * or method parameter access. The result is also null for expressions that have an explicit
     * receiver.
     *
     * <p>Clients should generally call {@link #getReceiverType}.
     *
     * @param tree the expression that might have an implicit receiver
     * @return the type of the implicit receiver. Returns null if the expression has an explicit
     *     receiver or doesn't have a receiver.
     */
    protected @Nullable AnnotatedDeclaredType getImplicitReceiverType(ExpressionTree tree) {
        assert (tree instanceof IdentifierTree
                        || tree instanceof MemberSelectTree
                        || tree instanceof MethodInvocationTree
                        || tree instanceof NewClassTree)
                : "Unexpected tree kind: " + tree.getKind();

        // Return null if the element kind has no receiver.
        Element element = TreeUtils.elementFromUse(tree);
        assert element != null : "Unexpected null element for tree: " + tree;
        if (!ElementUtils.hasReceiver(element)) {
            return null;
        }

        // Return null if the receiver is explicit.
        if (TreeUtils.getReceiverTree(tree) != null) {
            return null;
        }

        TypeElement elementOfImplicitReceiver = ElementUtils.enclosingTypeElement(element);
        if (tree instanceof NewClassTree) {
            if (elementOfImplicitReceiver.getEnclosingElement() != null) {
                elementOfImplicitReceiver =
                        ElementUtils.enclosingTypeElement(
                                elementOfImplicitReceiver.getEnclosingElement());
            } else {
                elementOfImplicitReceiver = null;
            }
            if (elementOfImplicitReceiver == null) {
                // If the typeElt does not have an enclosing class, then the NewClassTree
                // does not have an implicit receiver.
                return null;
            }

            // The enclosing instance is that of the innermost enclosing class that is a subclass
            // of the class that encloses the class that is created.
            return AnnotatedTypes.innermostEnclosingSubtype(
                    getSelfType(tree), elementOfImplicitReceiver.asType(), types);
        }

        AnnotatedDeclaredType result = getSelfType(tree);
        if (element.getKind() == ElementKind.CONSTRUCTOR) {
            // `this()` or `super()`: the object under construction.
            return result;
        }
        // The implicit receiver of a field or method is the `this` of the innermost enclosing class
        // of which it is a member.
        while (result != null
                && !ElementUtils.isMemberOf(
                        element, (TypeElement) result.getUnderlyingType().asElement())) {
            result = result.getEnclosingType();
        }
        return result;
    }

    /**
     * Returns the type of {@code this} at the location of {@code tree}. Returns {@code null} if
     * {@code tree} is in a location where {@code this} has no meaning, such as the body of a static
     * method.
     *
     * <p>The parameter is an arbitrary tree and does not have to mention "this", neither explicitly
     * nor implicitly. This method can be overridden for type-system specific behavior.
     *
     * @param tree location used to decide the type of {@code this}
     * @return the type of {@code this} at the location of {@code tree}
     */
    public @Nullable AnnotatedDeclaredType getSelfType(Tree tree) {
        if (TreeUtils.isClassTree(tree)) {
            return getSelfType(TreeUtils.elementFromDeclaration((ClassTree) tree));
        }

        Tree enclosingTree = getEnclosingClassOrMethod(tree);
        if (enclosingTree == null) {
            // tree is inside an annotation, where "this" is not allowed. So, no self type exists.
            return null;
        } else if (enclosingTree instanceof MethodTree) {
            MethodTree enclosingMethod = (MethodTree) enclosingTree;
            if (TreeUtils.isConstructor(enclosingMethod)) {
                return (AnnotatedDeclaredType) getAnnotatedType(enclosingMethod).getReturnType();
            } else {
                return getAnnotatedType(enclosingMethod).getReceiverType();
            }
        } else if (TreeUtils.isClassTree(enclosingTree)) {
            return getSelfType(TreeUtils.elementFromDeclaration((ClassTree) enclosingTree));
        }
        return null;
    }

    /**
     * Returns the type of {@code this} in {@code classElt}: the class applied to its own type
     * parameters, with the annotations that the class's defaults give it. This is the receiver that
     * a method of the class has when neither the method nor a default in its scope says otherwise,
     * and the type of {@code this} in a field initializer or an initializer block. A default that
     * only a method is in the scope of is not part of it. Its enclosing type is the type of this in
     * the enclosing class, without the defaults of {@code classElt}: a default of an inner class
     * says nothing about its enclosing instance.
     *
     * @param classElt a class
     * @return the type of {@code this} in {@code classElt}
     */
    public AnnotatedDeclaredType getSelfType(TypeElement classElt) {
        // The type of "this" is a use of the class, not its declaration. As a use, its type
        // arguments take the defaults that the class gives a use of a type variable.
        AnnotatedDeclaredType selfType = getAnnotatedType(classElt).asUse().deepCopy();
        addComputedTypeAnnotations(classElt, selfType);
        AnnotatedDeclaredType enclosing = selfType.getEnclosingType();
        if (enclosing != null) {
            selfType.setEnclosingType(
                    getSelfType((TypeElement) enclosing.getUnderlyingType().asElement()));
        }
        return selfType;
    }

    /**
     * Returns true if {@code type} is the type of a method or constructor of an inner class whose
     * enclosing instance has no written annotation. For a method, the enclosing instance is the
     * enclosing type of the receiver, as in {@code Outer<O>.Inner this}; for a constructor, it is
     * the receiver itself, as in {@code Inner(Outer<O> Outer.this)}. Call this on the type from
     * {@link #fromElement(Element)}, before defaults are added.
     *
     * @param type the type of an element or a declaration
     * @return true if {@code type} is the type of a method or constructor of an inner class whose
     *     enclosing instance has no written annotation
     */
    private static boolean hasImplicitEnclosingInstance(AnnotatedTypeMirror type) {
        if (type.getKind() != TypeKind.EXECUTABLE) {
            return false;
        }
        AnnotatedExecutableType exeType = (AnnotatedExecutableType) type;
        AnnotatedDeclaredType receiver = exeType.getReceiverType();
        if (receiver == null) {
            return false;
        }
        AnnotatedDeclaredType enclosingInstance =
                exeType.getElement().getKind() == ElementKind.CONSTRUCTOR
                        ? receiver
                        : receiver.getEnclosingType();
        if (enclosingInstance == null) {
            return false;
        }
        // A receiver is the class applied to its own type parameters, so each type argument is a
        // type variable, and an annotation on it is a primary annotation.
        for (AnnotatedDeclaredType t = enclosingInstance; t != null; t = t.getEnclosingType()) {
            if (!t.getAnnotations().isEmpty()) {
                return false;
            }
            for (AnnotatedTypeMirror typeArg : t.getTypeArguments()) {
                if (!typeArg.getAnnotations().isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Sets the type of the enclosing instance of a method or constructor of an inner class. If
     * nothing is written on it ({@code implicit}), it becomes the type of {@code this} in the
     * enclosing class, from {@link #getSelfType(TypeElement)}. The type of the enclosing instance
     * is not written in the inner class, so a default of the inner class or of the method says
     * nothing about it; without this, such a default would annotate it, as in {@code Outer<@NonNull
     * O>.Inner this} under a {@code TYPE_VARIABLE_USE} default on {@code Inner}. Then the method
     * could not be called through an {@code Outer<@Nullable String>.Inner}, and a constructor,
     * whose receiver is checked only with {@code -AcheckEnclosingExpr}, could dereference a null
     * field of the enclosing instance.
     *
     * <p>For a method, the enclosing type of the receiver becomes the enclosing class's self type.
     * For a constructor, the receiver becomes it. The enclosing type of a constructor's result,
     * which is the type of {@code Outer.this} in its body, always becomes a copy of the receiver,
     * so a written constructor receiver such as {@code Inner(Outer<@NonNull O> Outer.this)} is
     * respected in the body. Does nothing for a method or constructor without an enclosing
     * instance.
     *
     * @param exeType the type of a method or constructor, after defaults were added
     * @param implicit whether {@link #hasImplicitEnclosingInstance} held for {@code exeType} before
     *     defaults were added
     */
    private void setEnclosingInstanceType(AnnotatedExecutableType exeType, boolean implicit) {
        AnnotatedDeclaredType receiver = exeType.getReceiverType();
        if (receiver == null) {
            return;
        }
        if (exeType.getElement().getKind() == ElementKind.CONSTRUCTOR) {
            if (implicit) {
                receiver = getSelfType((TypeElement) receiver.getUnderlyingType().asElement());
                exeType.setReceiverType(receiver);
            }
            AnnotatedDeclaredType result = (AnnotatedDeclaredType) exeType.getReturnType();
            if (result.getEnclosingType() != null) {
                result.setEnclosingType(receiver.deepCopy());
            }
        } else if (implicit) {
            AnnotatedDeclaredType enclosing = receiver.getEnclosingType();
            receiver.setEnclosingType(
                    getSelfType((TypeElement) enclosing.getUnderlyingType().asElement()));
        }
    }

    /**
     * The new array expressions whose type is being computed for the target type of one of their
     * initializers, by {@link #getInitializerTargetType}.
     */
    private final Set<NewArrayTree> initializerTargetArrays =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Returns the target type of an initializer of {@code newArray}: the component type of the
     * array (JLS 10.6), without the lub of the initializers' types that {@link
     * #getAnnotatedType(Tree)} gives the array. Type argument inference of a generic initializer,
     * such as {@code new Pair<>(a, b)}, and the functional interface type of a lambda initializer
     * use it. The lub would infer every initializer again for each initializer, which is quadratic
     * in the number of initializers, and exponential where the initializers' inference asks for the
     * target type again.
     *
     * @param newArray a new array expression with initializers
     * @return the target type of an initializer of {@code newArray}
     */
    public AnnotatedTypeMirror getInitializerTargetType(NewArrayTree newArray) {
        boolean added = initializerTargetArrays.add(newArray);
        try {
            return getAnnotatedType(newArray).getComponentType();
        } finally {
            if (added) {
                initializerTargetArrays.remove(newArray);
            }
        }
    }

    /**
     * Returns true if the type of {@code newArray} is being computed by {@link
     * #getInitializerTargetType}, so it must not depend on the types of the initializers.
     *
     * @param newArray a new array expression
     * @return true if the type of {@code newArray} is being computed for the target type of one of
     *     its initializers
     */
    public boolean isComputingInitializerTargetType(NewArrayTree newArray) {
        return initializerTargetArrays.contains(newArray);
    }

    /** A set containing class, method, and annotation tree kinds. */
    private static final Set<Tree.Kind> classMethodAnnotationKinds =
            EnumSet.copyOf(TreeUtils.classTreeKinds());

    static {
        classMethodAnnotationKinds.add(Tree.Kind.METHOD);
        classMethodAnnotationKinds.add(Tree.Kind.TYPE_ANNOTATION);
        classMethodAnnotationKinds.add(Tree.Kind.ANNOTATION);
    }

    /**
     * Returns the innermost enclosing method or class tree of {@code tree}. Since artificial trees
     * are assigned to be the child node of the original tree, their enclosing trees are found the
     * same way as normal trees.
     *
     * <p>If the tree is inside an annotation, then {@code null} is returned.
     *
     * @param tree tree to whose innermost enclosing method or class to return
     * @return the innermost enclosing method or class tree of {@code tree}, or {@code null} if
     *     {@code tree} is inside an annotation
     */
    public @Nullable Tree getEnclosingClassOrMethod(Tree tree) {
        TreePath path = getPath(tree);
        Tree enclosing = TreePathUtil.enclosingOfKind(path, classMethodAnnotationKinds);
        if (enclosing != null) {
            if (enclosing.getKind() == Tree.Kind.ANNOTATION
                    || enclosing.getKind() == Tree.Kind.TYPE_ANNOTATION) {
                return null;
            }
            return enclosing;
        }

        return TreePathUtil.enclosingClass(path);
    }

    /**
     * Returns the {@link AnnotatedTypeMirror} of the enclosing type at the location of {@code tree}
     * whose class is {@code typeElement}: the one of the type of {@code this} at {@code tree},
     * which is the class that contains {@code tree} itself, and its enclosing types.
     *
     * @param typeElement class of the enclosing type to return
     * @param tree location to use
     * @return the enclosing type at the location of {@code tree} whose class is {@code typeElement}
     * @throws BugInCF if no such enclosing type exists
     */
    public AnnotatedDeclaredType getEnclosingType(TypeElement typeElement, Tree tree) {
        AnnotatedDeclaredType result =
                AnnotatedTypes.enclosingTypeOfClass(getSelfType(tree), typeElement);
        if (result == null) {
            throw new BugInCF("No enclosing type of %s is a type of %s", tree, typeElement);
        }
        return result;
    }

    /**
     * Returns the receiver type of the expression tree, which might be the type of an implicit
     * {@code this}. Returns null if the expression has no explicit or implicit receiver.
     *
     * @param expression the expression for which to determine the receiver type
     * @return the type of the receiver of expression
     * @see #getMethodReceiverType(MethodInvocationTree)
     * @see #getConstructorReceiverType(NewClassTree)
     */
    public final @Nullable AnnotatedTypeMirror getReceiverType(ExpressionTree expression) {
        AnnotatedTypeMirror receiverType;
        ExpressionTree receiver =
                expression instanceof NewClassTree
                        ? TreeUtils.getEnclosingExpression((NewClassTree) expression)
                        : TreeUtils.getReceiverTree(expression);
        if (receiver != null) {
            receiverType = getAnnotatedType(receiver);
        } else {
            Element element = TreeUtils.elementFromTree(expression);
            if (element != null && ElementUtils.hasReceiver(element)) {
                // The tree references an element that has a receiver, but the tree does not have an
                // explicit receiver. So, the tree must have an implicit receiver of "this" or
                // "Outer.this".
                receiverType = getImplicitReceiverType(expression);
            } else {
                receiverType = null;
            }
        }
        return receiverType;
    }

    /** The type for an instantiated generic method or constructor. */
    public static class ParameterizedExecutableType {
        /** The method's/constructor's type. */
        public final AnnotatedExecutableType executableType;

        /** The types of the generic type arguments. */
        public final List<AnnotatedTypeMirror> typeArgs;

        /** Create a ParameterizedExecutableType. */
        public ParameterizedExecutableType(
                AnnotatedExecutableType executableType, List<AnnotatedTypeMirror> typeArgs) {
            this.executableType = executableType;
            this.typeArgs = typeArgs;
        }

        @Override
        public String toString() {
            if (typeArgs.isEmpty()) {
                return executableType.toString();
            } else {
                StringJoiner typeArgsString = new StringJoiner(",", "<", ">");
                for (AnnotatedTypeMirror atm : typeArgs) {
                    typeArgsString.add(atm.toString());
                }
                return typeArgsString + " " + executableType.toString();
            }
        }
    }

    /**
     * Determines the type of the invoked method based on the passed method invocation tree.
     *
     * <p>The returned method type has all type variables resolved, whether based on receiver type,
     * passed type parameters if any, and method invocation parameter.
     *
     * <p>Subclasses may override this method to customize inference of types or qualifiers based on
     * method invocation parameters.
     *
     * <p>As an implementation detail, this method depends on {@link
     * AnnotatedTypes#asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror, Element)}, and
     * customization based on receiver type should be in accordance to its specification.
     *
     * <p>The return type is a pair of the type of the invoked method and the (inferred) type
     * arguments. Note that neither the explicitly passed nor the inferred type arguments are
     * guaranteed to be subtypes of the corresponding upper bounds. See method {@link
     * org.checkerframework.common.basetype.BaseTypeVisitor#checkTypeArguments} for the checks of
     * type argument well-formedness.
     *
     * <p>Note that "this" and "super" constructor invocations are also handled by this method
     * (explicit or implicit ones, at the beginning of a constructor). Method {@link
     * #constructorFromUse(NewClassTree)} is only used for a constructor invocation in a "new"
     * expression.
     *
     * @param tree the method invocation tree
     * @return the type of the invoked method and any (explict or inferred) type arguments
     */
    public final ParameterizedExecutableType methodFromUse(MethodInvocationTree tree) {
        return methodFromUse(tree, true);
    }

    /**
     * Returns the same as {@link #methodFromUse(MethodInvocationTree)}, but without inferred type
     * arguments.
     *
     * @param tree a method invocation tree
     * @return the type of the invoked method and any explicit type arguments
     */
    public ParameterizedExecutableType methodFromUseWithoutTypeArgInference(
            MethodInvocationTree tree) {
        return methodFromUse(tree, false);
    }

    /**
     * The implementation of {@link #methodFromUse(MethodInvocationTree)} and {@link
     * #methodFromUseWithoutTypeArgInference(MethodInvocationTree)}.
     *
     * @param tree a method invocation tree
     * @param inferTypeArgs true if type arguments should be inferred
     * @return the type of the invoked method, any explicit type arguments, and if {@code
     *     inferTypeArgs} is true, any inferred type arguments
     */
    protected ParameterizedExecutableType methodFromUse(
            MethodInvocationTree tree, boolean inferTypeArgs) {
        ExecutableElement methodElt = TreeUtils.elementFromUse(tree);
        AnnotatedTypeMirror receiverType = getMethodReceiverType(tree);

        ParameterizedExecutableType result =
                methodFromUse(tree, methodElt, receiverType, inferTypeArgs);
        if (shouldResolveReflection && reflectionResolver.isReflectiveMethodInvocation(tree)) {
            result = reflectionResolver.resolveReflectiveCall(this, tree, result);
        }

        AnnotatedExecutableType method = result.executableType;
        if (AnnotatedTypes.isTypeArgOfRawType(method.getReturnType())) {
            // Get the correct Java type from the tree and use it as the upper bound of the
            // wildcard.
            TypeMirror tm = TreeUtils.typeOf(tree);
            AnnotatedTypeMirror t = toAnnotatedType(tm, false);

            AnnotatedWildcardType wildcard = (AnnotatedWildcardType) method.getReturnType();
            if (ignoreRawTypeArguments) {
                // Remove the annotations so that default annotations are used instead.
                // (See call to addDefaultAnnotations below.)
                t.clearAnnotations();
            } else {
                t.replaceAnnotations(wildcard.getExtendsBound().getAnnotationsField());
            }
            wildcard.setExtendsBound(t);
            addDefaultAnnotations(wildcard);
        }

        // Store varargType before calling setParameterTypes, otherwise we may lose the varargType
        // as it is the last element of the original parameterTypes.
        method.computeVarargType();

        if (inferTypeArgs) {
            // Adapt parameters, which makes parameters and arguments be the same size for later
            // checking.
            // TODO: this should not depend on whether type arguments need to be inferred!
            List<AnnotatedTypeMirror> parameters =
                    AnnotatedTypes.adaptParameters(this, method, tree.getArguments(), tree);
            method.setParameterTypes(parameters);
        }
        return result;
    }

    /**
     * Determines the type of the invoked method based on the passed expression tree, executable
     * element, and receiver type.
     *
     * @param tree either a MethodInvocationTree or a MemberReferenceTree
     * @param methodElt the element of the referenced method
     * @param receiverType the type of the receiver
     * @return the type of the method being invoked with tree and the (inferred) type arguments
     * @see #methodFromUse(MethodInvocationTree)
     */
    public final ParameterizedExecutableType methodFromUse(
            ExpressionTree tree, ExecutableElement methodElt, AnnotatedTypeMirror receiverType) {
        return methodFromUse(tree, methodElt, receiverType, true);
    }

    /**
     * Returns the same as {@link #methodFromUse(ExpressionTree, ExecutableElement,
     * AnnotatedTypeMirror)}, but without inferred type arguments.
     *
     * @param tree either a MethodInvocationTree or a MemberReferenceTree
     * @param methodElt the element of the referenced method
     * @param receiverType the type of the receiver
     * @return the type of the method being invoked with tree without inferring type arguments
     */
    public final ParameterizedExecutableType methodFromUseWithoutTypeArgInference(
            ExpressionTree tree, ExecutableElement methodElt, AnnotatedTypeMirror receiverType) {
        return methodFromUse(tree, methodElt, receiverType, false);
    }

    /**
     * The implementation of {@link #methodFromUse(ExpressionTree, ExecutableElement,
     * AnnotatedTypeMirror)} and {@link #methodFromUseWithoutTypeArgInference(ExpressionTree,
     * ExecutableElement, AnnotatedTypeMirror)}.
     *
     * @param tree either a MethodInvocationTree or a MemberReferenceTree
     * @param methodElt the element of the referenced method
     * @param receiverType the type of the receiver
     * @param inferTypeArgs true if type arguments should be inferred
     * @return the type of the invoked method
     */
    protected ParameterizedExecutableType methodFromUse(
            ExpressionTree tree,
            ExecutableElement methodElt,
            AnnotatedTypeMirror receiverType,
            boolean inferTypeArgs) {
        // Cache the (methodElt, receiverType)-determined substitution base (fake overrides +
        // viewpoint adaptation + asMemberOf), since the same method is invoked on the same receiver
        // type at many call sites. Everything call-site-dependent -- type-argument inference,
        // polymorphic-qualifier resolution, unchecked-conversion and getClass adjustments below --
        // runs per call on a copy. Three soundness conditions: (1) do not cache a method type that
        // contains a polymorphic qualifier (its annotations are resolved per call from the
        // arguments); (2) checkers whose method types are otherwise call-dependent (e.g. Value,
        // MethodVal) opt out via shouldCacheMethodAsMemberOf; (3) do not cache a member of an
        // anonymous class created with a diamond while its inferred supertype can change (see
        // hasChangingSupertype).
        MethodAsMemberOfCacheKey cacheKey =
                (shouldCache
                                && receiverType != null
                                && shouldCacheMethodAsMemberOf()
                                && !methodDeclaresPolymorphicQualifier(methodElt)
                                && !(receiverType.getKind() == TypeKind.DECLARED
                                        && hasChangingSupertype(
                                                (AnnotatedDeclaredType) receiverType)))
                        ? new MethodAsMemberOfCacheKey(methodElt, receiverType)
                        : null;
        AnnotatedExecutableType methodType;
        AnnotatedExecutableType cachedMethodType =
                cacheKey == null ? null : methodAsMemberOfCache.get(cacheKey);
        if (cachedMethodType != null) {
            methodType = cachedMethodType.deepCopy();
        } else {
            methodType = computeMethodTypeAsMemberOf(tree, methodElt, receiverType, inferTypeArgs);
            if (cacheKey != null) {
                methodAsMemberOfCache.put(cacheKey, frozenDeepCopy(methodType));
            }
        }
        List<AnnotatedTypeMirror> typeargs = new ArrayList<>(methodElt.getTypeParameters().size());

        TypeArguments typeArguments =
                AnnotatedTypes.findTypeArguments(this, tree, methodElt, methodType, inferTypeArgs);
        Map<TypeVariable, AnnotatedTypeMirror> typeParamToTypeArg = typeArguments.typeArguments;
        if (!typeParamToTypeArg.isEmpty()) {
            for (AnnotatedTypeVariable tv : methodType.getTypeVariables()) {
                typeargs.add(typeParamToTypeArg.get(tv.getUnderlyingType()));
            }
            methodType =
                    (AnnotatedExecutableType)
                            typeVarSubstitutor.substitute(
                                    typeParamToTypeArg,
                                    methodType,
                                    typeArguments.typeArgumentsInferred);
        }

        boolean isGetClass =
                (tree instanceof MethodInvocationTree
                                && TreeUtils.isMethodInvocation(
                                        tree, objectGetClass, processingEnv))
                        || (tree instanceof MemberReferenceTree
                                && ElementUtils.isMethod(methodElt, objectGetClass, processingEnv));

        if (typeArguments.needsDefaultedReturnType && tree instanceof MethodInvocationTree) {
            // If inference did not compute a reliable return type, then the return type will not be
            // the correct Java type. To avoid crashes elsewhere in the framework, create an ATM
            // with the correct Java type and default annotations. (An error will be issued in the
            // BaseTypeVisitor.)
            TypeMirror type = TreeUtils.typeOf(tree);
            AnnotatedTypeMirror returnType = AnnotatedTypeMirror.createType(type, this, false);
            addDefaultAnnotations(returnType);
            methodType.setReturnType(returnType);
        } else if (typeArguments.uncheckedConversion && !isGetClass) {
            // The return type of getClass is computed from the receiver type below. Erasing it
            // would lose the annotations of its type argument.
            methodType.setReturnType(methodType.getReturnType().getErased());
        }

        if (isGetClass) {
            adaptGetClassReturnTypeToReceiver(methodType, receiverType, tree);
        }

        return new ParameterizedExecutableType(methodType, typeargs);
    }

    /**
     * Computes the type of {@code methodElt} as a member of {@code receiverType} (fake overrides +
     * viewpoint adaptation + {@link AnnotatedTypes#asMemberOf}), before call-site type-argument
     * inference. The result depends only on {@code methodElt} and {@code receiverType}; see {@link
     * #methodFromUse(ExpressionTree, ExecutableElement, AnnotatedTypeMirror, boolean)}.
     *
     * @param tree the invocation/reference tree (used only by {@code methodFromUsePreSubstitution})
     * @param methodElt the invoked method
     * @param receiverType the receiver type
     * @param inferTypeArgs passed through to {@code methodFromUsePreSubstitution}
     * @return the method's type as a member of {@code receiverType}
     */
    private AnnotatedExecutableType computeMethodTypeAsMemberOf(
            ExpressionTree tree,
            ExecutableElement methodElt,
            AnnotatedTypeMirror receiverType,
            boolean inferTypeArgs) {
        AnnotatedExecutableType memberTypeWithoutOverrides =
                getAnnotatedType(methodElt); // get unsubstituted type
        AnnotatedExecutableType memberTypeWithOverrides =
                applyFakeOverrides(receiverType, methodElt, memberTypeWithoutOverrides);
        memberTypeWithOverrides = applyRecordTypesToAccessors(methodElt, memberTypeWithOverrides);
        methodFromUsePreSubstitution(tree, memberTypeWithOverrides, inferTypeArgs);

        // Viewpoint-adapt the qualifiers of the declared type first; asMemberOf then substitutes
        // the receiver's type arguments for the type variables of the class, exactly once.
        if (viewpointAdapter != null) {
            viewpointAdapter.viewpointAdaptMethod(receiverType, methodElt, memberTypeWithOverrides);
        }

        return AnnotatedTypes.asMemberOf(
                types, this, receiverType, methodElt, memberTypeWithOverrides);
    }

    /**
     * Whether {@link #methodAsMemberOfCache} may be used. Returns true by default. A checker whose
     * method types are call-site-dependent in a way not captured by {@code (method, receiver)} --
     * e.g. the Value Checker (results computed from argument values) or the MethodVal/Reflection
     * Checker -- must override this to return false.
     *
     * @return true if the method-as-member-of cache is sound for this checker
     */
    protected boolean shouldCacheMethodAsMemberOf() {
        return true;
    }

    /**
     * Returns true if {@code methodElt}'s declared type contains a polymorphic qualifier. Checked
     * on the declared (pre-substitution) type rather than the result of {@link
     * #computeMethodTypeAsMemberOf}, because {@code methodFromUsePreSubstitution} may already have
     * resolved the polymorphic qualifiers to concrete ones by then. Cached per element.
     *
     * @param methodElt a method
     * @return true if the method's declared type uses a polymorphic qualifier
     */
    /*package-private*/ boolean methodDeclaresPolymorphicQualifier(ExecutableElement methodElt) {
        Boolean cached = methodDeclaresPolyCache.get(methodElt);
        if (cached != null) {
            return cached;
        }
        boolean result = containsPolymorphicQualifier(getAnnotatedType(methodElt));
        methodDeclaresPolyCache.put(methodElt, result);
        return result;
    }

    /**
     * Returns true if {@code type} contains a polymorphic qualifier anywhere.
     *
     * @param type a type
     * @return true if {@code type} contains a polymorphic qualifier
     */
    private boolean containsPolymorphicQualifier(AnnotatedTypeMirror type) {
        if (polyQualifierScanner == null) {
            QualifierHierarchy qh = getQualifierHierarchy();
            polyQualifierScanner =
                    new SimpleAnnotatedTypeScanner<>(
                            (atm, unused) -> {
                                for (AnnotationMirror anno : atm.getAnnotations()) {
                                    if (qh.isPolymorphicQualifier(anno)) {
                                        return true;
                                    }
                                }
                                return false;
                            },
                            Boolean::logicalOr,
                            false);
        }
        return polyQualifierScanner.visit(type, null);
    }

    /**
     * Returns the cache-local structural comparer (lazily created); see {@link
     * #structuralComparer}.
     *
     * @return the structural comparer
     */
    private IsSameTypeAtmComparer structuralComparer() {
        if (structuralComparer == null) {
            structuralComparer = new IsSameTypeAtmComparer(types);
        }
        return structuralComparer;
    }

    /**
     * Compares {@link AnnotatedTypeMirror}s for structural value equality using {@code
     * Types.isSameType} for underlying types (rather than the identity comparison the global {@code
     * AnnotatedTypeMirror.equals} uses) plus the same primary-annotation comparison. Used only for
     * the {@link #methodAsMemberOfCache} key.
     */
    private static final class IsSameTypeAtmComparer extends EqualityAtmComparer {
        /** For {@code isSameType}. */
        private final Types types;

        /**
         * Creates a comparer.
         *
         * @param types the Types utility
         */
        IsSameTypeAtmComparer(Types types) {
            this.types = types;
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
            return types.isSameType(type1.getUnderlyingType(), type2.getUnderlyingType())
                    && arePrimaryAnnosEqual(type1, type2);
        }
    }

    /**
     * Key for {@link #methodAsMemberOfCache}: a method element (compared by identity) and a
     * receiver type (compared structurally via {@link #structuralComparer}, hashed by {@code
     * AnnotatedTypeMirror.hashCode}, which is {@code toString}-based and consistent with {@code
     * isSameType} in the common case; a hash mismatch only costs a missed hit, never correctness).
     */
    private final class MethodAsMemberOfCacheKey {
        /** The invoked method. */
        private final ExecutableElement methodElt;

        /** The receiver type; never null. */
        private final AnnotatedTypeMirror receiverType;

        /** Precomputed hash. */
        private final int hash;

        /**
         * Creates a key.
         *
         * @param methodElt the invoked method
         * @param receiverType the (non-null) receiver type
         */
        MethodAsMemberOfCacheKey(ExecutableElement methodElt, AnnotatedTypeMirror receiverType) {
            this.methodElt = methodElt;
            this.receiverType = receiverType;
            // Manual hash (not Objects.hash) to avoid the varargs-array + Integer-boxing
            // allocations on this per-invocation hot path.
            this.hash = 31 * System.identityHashCode(methodElt) + receiverType.hashCode();
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof MethodAsMemberOfCacheKey)) {
                return false;
            }
            MethodAsMemberOfCacheKey other = (MethodAsMemberOfCacheKey) o;
            @SuppressWarnings("interning:not.interned")
            boolean res =
                    methodElt == other.methodElt
                            && structuralComparer().visit(receiverType, other.receiverType, null);
            return res;
        }
    }

    /**
     * Returns the direct supertypes of {@code type}: the result of {@link
     * SupertypeFinder#directSupertypes(AnnotatedDeclaredType)}, cached. {@code directSupertypes} is
     * a pure function of {@code type}'s structure and annotations (no tree or call arguments), so
     * the structural {@code (type)} key is sound; the same structural type's supertypes are
     * recomputed constantly while walking type hierarchies ({@code asSuper}, {@code
     * allSupertypes}). Stores and returns deep copies, since callers mutate the supertypes'
     * annotations. The exception is an anonymous class created with a diamond while its supertype,
     * which is inferred from the creation expression, can still change; see {@link
     * #hasChangingSupertype}.
     *
     * @param type a declared type
     * @return the direct supertypes of {@code type} (an unmodifiable list)
     */
    public List<AnnotatedDeclaredType> getDirectSupertypes(AnnotatedDeclaredType type) {
        DirectSupertypesCacheKey key =
                shouldCache && !hasChangingSupertype(type)
                        ? new DirectSupertypesCacheKey(type)
                        : null;
        List<AnnotatedDeclaredType> cached = key == null ? null : directSupertypesCache.get(key);
        if (cached != null) {
            return Collections.unmodifiableList(deepCopySupertypes(cached));
        }
        List<AnnotatedDeclaredType> result = SupertypeFinder.directSupertypes(type);
        if (key != null) {
            List<AnnotatedDeclaredType> masters = deepCopySupertypes(result);
            for (int i = 0, n = masters.size(); i < n; ++i) {
                masters.get(i).freeze();
            }
            directSupertypesCache.put(key, masters);
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Deep-copies a list of supertypes, so {@link #directSupertypesCache} never aliases a mutable
     * type into or out of the cache.
     *
     * @param supertypes a list of supertypes
     * @return a list of deep copies
     */
    private List<AnnotatedDeclaredType> deepCopySupertypes(List<AnnotatedDeclaredType> supertypes) {
        List<AnnotatedDeclaredType> copy = new ArrayList<>(supertypes.size());
        for (AnnotatedDeclaredType supertype : supertypes) {
            copy.add(supertype.deepCopy());
        }
        return copy;
    }

    /**
     * Returns a frozen deep copy of {@code type}, for use as a cache master. The caches store a
     * private {@code deepCopy()} of every value and hand out a fresh {@code deepCopy()} on each
     * hit, so the stored copy is never aliased; freezing it makes it effectively immutable, turning
     * any latent in-place mutation of a cached type into an immediate {@code BugInCF} rather than
     * silent corruption of the shared value.
     *
     * @param <T> the type of {@code type}
     * @param type the type to copy and freeze
     * @return a frozen deep copy of {@code type}
     */
    @SuppressWarnings({
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    private static <T extends AnnotatedTypeMirror> T frozenDeepCopy(T type) {
        @SuppressWarnings("unchecked") // deepCopy() preserves the runtime type
        T copy = (T) type.deepCopy();
        copy.freeze();
        return copy;
    }

    /**
     * Key for {@link #directSupertypesCache}: a declared type compared structurally via {@link
     * #structuralComparer} (hashed by {@code AnnotatedTypeMirror.hashCode}; a hash mismatch only
     * costs a missed hit, never correctness).
     */
    private final class DirectSupertypesCacheKey {
        /** The type whose supertypes are cached. */
        private final AnnotatedDeclaredType type;

        /** Precomputed hash. */
        private final int hash;

        /**
         * Creates a key.
         *
         * @param type the type whose supertypes are cached
         */
        DirectSupertypesCacheKey(AnnotatedDeclaredType type) {
            this.type = type;
            this.hash = type.hashCode();
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof DirectSupertypesCacheKey)) {
                return false;
            }
            return structuralComparer().visit(type, ((DirectSupertypesCacheKey) o).type, null);
        }
    }

    /**
     * Given a member and its type, returns the type with fake overrides applied to it.
     *
     * @param receiverType the type of the class that contains member (or a subtype of it)
     * @param member a type member, such as a method or field
     * @param memberType the type of {@code member}
     * @return {@code memberType}, adjusted according to fake overrides
     */
    private AnnotatedExecutableType applyFakeOverrides(
            AnnotatedTypeMirror receiverType, Element member, AnnotatedExecutableType memberType) {
        // Currently, handle only methods, not fields.  TODO: Handle fields.
        if (memberType.getKind() != TypeKind.EXECUTABLE) {
            return memberType;
        }

        AnnotationFileElementTypes afet = stubTypes;
        AnnotatedExecutableType methodType = afet.getFakeOverride(member, receiverType);
        if (methodType == null) {
            methodType = memberType;
        }
        return methodType;
    }

    /**
     * Given a method, checks if there is: a record component with the same name AND the record
     * component has an annotation AND the method has no-arguments. If so, replaces the annotations
     * on the method return type with those from the record type in the same hierarchy.
     *
     * @param member a method or constructor
     * @param memberType the type of the method/constructor; side-effected by this method
     * @return {@code memberType} with annotations replaced if applicable
     */
    private AnnotatedExecutableType applyRecordTypesToAccessors(
            ExecutableElement member, AnnotatedExecutableType memberType) {
        if (memberType.getKind() != TypeKind.EXECUTABLE) {
            throw new BugInCF(
                    "member %s has type %s of kind %s", member, memberType, memberType.getKind());
        }

        if (mergeStubsWithSource || !ElementUtils.isElementFromSourceCode(member)) {
            stubTypes.injectRecordComponentType(types, member, memberType);
        }

        return memberType;
    }

    /**
     * A callback method for the AnnotatedTypeFactory subtypes to customize the handling of the
     * declared method type before type variable substitution.
     *
     * @param tree either a method invocation or a member reference tree
     * @param type declared method type before type variable substitution
     * @param resolvePolyQuals if true, resolve polymorphic qualifiers
     */
    protected void methodFromUsePreSubstitution(
            ExpressionTree tree, AnnotatedExecutableType type, boolean resolvePolyQuals) {
        assert tree instanceof MethodInvocationTree || tree instanceof MemberReferenceTree;
    }

    /**
     * Java special-cases the return type of {@link java.lang.Class#getClass() getClass()}. Though
     * the method has a return type of {@code Class<?>}, the compiler special cases this return-type
     * and changes the bound of the type argument to the erasure of the receiver type. For example:
     *
     * <ul>
     *   <li>{@code x.getClass()} has the type {@code Class< ? extends erasure_of_x >}
     *   <li>{@code someInteger.getClass()} has the type {@code Class< ? extends Integer >}
     * </ul>
     *
     * <p>A method reference such as {@code x::getClass} or {@code Foo::getClass} returns the same
     * type as an invocation on the reference's receiver.
     *
     * @param getClassType this must be a type representing a call to Object.getClass otherwise a
     *     runtime exception will be thrown. It is modified by side effect.
     * @param receiverType the receiver type of the method invocation (not the declared receiver
     *     type)
     * @param tree a getClass method invocation or member reference tree
     */
    protected void adaptGetClassReturnTypeToReceiver(
            AnnotatedExecutableType getClassType,
            AnnotatedTypeMirror receiverType,
            ExpressionTree tree) {
        AnnotatedDeclaredType declaredReturnType =
                (AnnotatedDeclaredType) getClassType.getReturnType();
        AnnotatedWildcardType classWildcardArg =
                (AnnotatedWildcardType) declaredReturnType.getTypeArguments().get(0);
        AnnotatedTypeMirror returnType;
        if (tree instanceof MemberReferenceTree) {
            returnType =
                    getClassReturnTypeForMemberReference(
                            declaredReturnType, classWildcardArg, receiverType);
        } else {
            returnType = AnnotatedTypeMirror.createType(TreeUtils.typeOf(tree), this, false);
        }

        if (returnType == null
                || !(returnType.getKind() == TypeKind.DECLARED)
                || ((AnnotatedDeclaredType) returnType).getTypeArguments().size() != 1) {
            throw new BugInCF(
                    "Unexpected type passed to AnnotatedTypes.adaptGetClassReturnTypeToReceiver%n"
                            + "getClassType=%s%nreceiverType=%s",
                    getClassType, receiverType);
        }

        getClassType.setReturnType(returnType);

        // Usually, the only locations that will add annotations to the return type are getClass in
        // stub files defaults and propagation tree annotator.  Since getClass is final they cannot
        // come from source code.  Also, since the newBound is an erased type we have no type
        // arguments.  So, we just copy the annotations from the bound of the declared type to the
        // new bound.
        AnnotationMirrorSet newAnnos = new AnnotationMirrorSet();
        AnnotationMirrorSet receiverTypeBoundAnnos =
                getTypeDeclarationBounds(receiverType.getErased().getUnderlyingType());
        AnnotationMirrorSet wildcardBoundAnnos = classWildcardArg.getEffectiveAnnotations();
        for (AnnotationMirror receiverTypeBoundAnno : receiverTypeBoundAnnos) {
            AnnotationMirror wildcardAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(
                            wildcardBoundAnnos, receiverTypeBoundAnno);
            if (typeHierarchy.isSubtypeShallowEffective(receiverTypeBoundAnno, classWildcardArg)) {
                newAnnos.add(receiverTypeBoundAnno);
            } else {
                newAnnos.add(wildcardAnno);
            }
        }
        AnnotatedTypeMirror newTypeArg =
                ((AnnotatedDeclaredType) getClassType.getReturnType()).getTypeArguments().get(0);
        ((AnnotatedTypeVariable) newTypeArg).getUpperBound().replaceAnnotations(newAnnos);
    }

    /**
     * Returns the return type of a member reference to {@code getClass} with a receiver of type
     * {@code receiverType}: as for an invocation, the capture of {@code Class<? extends
     * erasure_of_receiver>}. An invocation's type comes from javac, and the tree annotators and
     * defaults complete its annotations. A member reference's return type is used as computed here,
     * so it is annotated like the declared {@code Class<?>}, with the erased receiver type as the
     * upper bound of the wildcard.
     *
     * @param declaredReturnType the declared return type of {@code getClass}, {@code Class<?>}
     * @param classWildcardArg the type argument of {@code declaredReturnType}
     * @param receiverType the receiver type of the member reference
     * @return the capture of {@code Class<? extends erasure_of_receiver>}
     */
    private AnnotatedTypeMirror getClassReturnTypeForMemberReference(
            AnnotatedDeclaredType declaredReturnType,
            AnnotatedWildcardType classWildcardArg,
            AnnotatedTypeMirror receiverType) {
        AnnotatedTypeMirror erasedReceiverType = receiverType.getErased();
        DeclaredType classType =
                types.getDeclaredType(
                        (TypeElement) declaredReturnType.getUnderlyingType().asElement(),
                        types.getWildcardType(erasedReceiverType.getUnderlyingType(), null));
        AnnotatedDeclaredType result =
                (AnnotatedDeclaredType) AnnotatedTypeMirror.createType(classType, this, false);
        result.addAnnotations(declaredReturnType.getAnnotations());
        AnnotatedWildcardType wildcard = (AnnotatedWildcardType) result.getTypeArguments().get(0);
        wildcard.addAnnotations(classWildcardArg.getAnnotations());
        wildcard.setExtendsBound(erasedReceiverType);
        wildcard.setSuperBound(classWildcardArg.getSuperBound().deepCopy());
        return applyCaptureConversion(result);
    }

    /**
     * Returns the element type of {@code expression}. This is usually the type of {@code
     * expression.iterator().next()}. If {@code expression} is an array, it is the component type of
     * the array.
     *
     * @param expression an expression whose type is an array or implements {@link Iterable}
     * @return the type of {@code expression.iterator().next()} or if {@code expression} is an
     *     array, the component type of the array
     */
    public AnnotatedTypeMirror getIterableElementType(ExpressionTree expression) {
        return getIterableElementType(expression, getAnnotatedType(expression));
    }

    /**
     * Returns the element type of {@code iterableType}. This is usually the type of {@code
     * expression.iterator().next()}. If {@code expression} is an array, it is the component type of
     * the array.
     *
     * @param expression an expression whose type is an array or implements {@link Iterable}
     * @param iterableType the type of the expression
     * @return the type of {@code expression.iterator().next()} or if {@code expression} is an
     *     array, the component type of the array
     */
    protected AnnotatedTypeMirror getIterableElementType(
            ExpressionTree expression, AnnotatedTypeMirror iterableType) {
        switch (iterableType.getKind()) {
            case ARRAY:
                return ((AnnotatedArrayType) iterableType).getComponentType();
            case WILDCARD:
                return getIterableElementType(
                        expression,
                        ((AnnotatedWildcardType) iterableType).getExtendsBound().deepCopy());
            case TYPEVAR:
                return getIterableElementType(
                        expression, ((AnnotatedTypeVariable) iterableType).getUpperBound());
            case UNION:
                return getIterableElementType(
                        expression,
                        AnnotatedTypes.leastUpperBound(this, (AnnotatedUnionType) iterableType));
            case DECLARED:
            case INTERSECTION:
                AnnotatedDeclaredType dt =
                        AnnotatedTypes.asSuper(this, iterableType, this.iterableDeclType);
                if (dt.getTypeArguments().isEmpty()) {
                    TypeElement e = ElementUtils.getTypeElement(processingEnv, Object.class);
                    return getAnnotatedType(e);
                } else {
                    return dt.getTypeArguments().get(0);
                }

            // TODO: Properly desugar Iterator.next(), which is needed if an annotated JDK has
            // annotations on Iterator#next.
            // The below doesn't work because methodFromUse() assumes that the expression tree
            // matches the method element.
            // TypeElement iteratorElement =
            //         ElementUtils.getTypeElement(processingEnv, Iterator.class);
            // AnnotatedTypeMirror iteratorType =
            //         AnnotatedTypeMirror.createType(iteratorElement.asType(), this, false);
            // Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
            // mapping.put(
            //         (TypeVariable) iteratorElement.getTypeParameters().get(0).asType(),
            //          typeArg);
            // iteratorType = typeVarSubstitutor.substitute(mapping, iteratorType);
            // ExecutableElement next =
            //         TreeUtils.getMethod("java.util.Iterator", "next", 0, processingEnv);
            // ParameterizedExecutableType m = methodFromUse(expression, next, iteratorType);
            // return m.executableType.getReturnType();
            default:
                throw new BugInCF(
                        "AnnotatedTypeFactory.getIterableElementType: not iterable type: "
                                + iterableType);
        }
    }

    /**
     * Determines the type of the invoked constructor based on the passed new class tree.
     *
     * <p>The returned method type has all type variables resolved, whether based on receiver type,
     * passed type parameters if any, and constructor invocation parameter.
     *
     * <p>Subclasses may override this method to customize inference of types or qualifiers based on
     * constructor invocation parameters.
     *
     * <p>As an implementation detail, this method depends on {@link
     * AnnotatedTypes#asMemberOf(Types, AnnotatedTypeFactory, AnnotatedTypeMirror, Element)}, and
     * customization based on receiver type should be in accordance with its specification.
     *
     * <p>The return type is a pair of the type of the invoked constructor and the (inferred) type
     * arguments. Note that neither the explicitly passed nor the inferred type arguments are
     * guaranteed to be subtypes of the corresponding upper bounds. See method {@link
     * org.checkerframework.common.basetype.BaseTypeVisitor#checkTypeArguments} for the checks of
     * type argument well-formedness.
     *
     * <p>Note that "this" and "super" constructor invocations are handled by method {@link
     * #methodFromUse}. This method only handles constructor invocations in a "new" expression.
     *
     * @param tree the constructor invocation tree
     * @return the annotated type of the invoked constructor (as an executable type) and the
     *     (inferred) type arguments
     */
    public ParameterizedExecutableType constructorFromUse(NewClassTree tree) {
        return constructorFromUse(tree, true);
    }

    /**
     * The same as {@link #constructorFromUse(NewClassTree)}, but no type arguments are inferred.
     *
     * @param tree the constructor invocation tree
     * @return the annotated type of the invoked constructor (as an executable type) and the
     *     explicit type arguments
     */
    public ParameterizedExecutableType constructorFromUseWithoutTypeArgInference(
            NewClassTree tree) {
        return constructorFromUse(tree, false);
    }

    /**
     * Clears any caches used exclusively during the parse phase. Subclasses may override this to
     * clear their own caches.
     */
    public void clearParsePhaseCache() {
        // Do nothing by default.
    }

    /**
     * Gets the type of the resulting constructor call of a MemberReferenceTree.
     *
     * @param memberReferenceTree MemberReferenceTree where the member is a constructor
     * @param constructorType AnnotatedExecutableType of the declaration of the constructor
     * @return AnnotatedTypeMirror of the resulting type of the constructor
     */
    public AnnotatedTypeMirror getResultingTypeOfConstructorMemberReference(
            MemberReferenceTree memberReferenceTree, AnnotatedExecutableType constructorType) {
        assert memberReferenceTree.getMode() == MemberReferenceTree.ReferenceMode.NEW;

        // As for a `new` expression (see TypeFromExpressionVisitor.visitNewClass), the result has
        // the annotations written on the expression of the member reference tree and, in every
        // other hierarchy, those of the constructor's result. For an array constructor reference,
        // such as `Object[]::new`, the constructor is javac's constructor for arrays.
        AnnotatedTypeMirror constructorReturnType =
                fromTypeTree(memberReferenceTree.getQualifierExpression());
        if (TreeUtils.needsTypeArgInference(memberReferenceTree)) {
            // If the method reference is missing type arguments, e.g. LinkedHashMap::new, then the
            // constructorReturnType will be raw.  So, use the return type from the constructor
            // instead.
            // Keep the annotations of the inferred type arguments; the primary annotations are
            // those of the expression, as for a `new` expression.
            AnnotatedTypeMirror re = constructorType.getReturnType().deepCopy();
            re.clearAnnotations();
            re.addAnnotations(constructorReturnType.getAnnotationsField());
            constructorReturnType = re;
        }

        AnnotationMirrorSet written =
                new AnnotationMirrorSet(constructorReturnType.getAnnotations());
        addComputedTypeAnnotations(
                memberReferenceTree.getQualifierExpression(), constructorReturnType);
        for (AnnotationMirror fromConstructor : constructorType.getReturnType().getAnnotations()) {
            AnnotationMirror writtenAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(written, fromConstructor);
            // A polymorphic qualifier was resolved in the constructor type.
            if (writtenAnno == null || qualHierarchy.isPolymorphicQualifier(writtenAnno)) {
                constructorReturnType.replaceAnnotation(fromConstructor);
            }
        }
        return constructorReturnType;
    }

    /**
     * The implementation of {@link #constructorFromUse(NewClassTree)} and {@link
     * #constructorFromUseWithoutTypeArgInference(NewClassTree)}.
     *
     * @param tree the constructor invocation tree
     * @param inferTypeArgs true if the type arguments should be inferred
     * @return the annotated type of the invoked constructor (as an executable type) and the type
     *     arguments
     */
    protected ParameterizedExecutableType constructorFromUse(
            NewClassTree tree, boolean inferTypeArgs) {
        AnnotatedDeclaredType type = getConstructorReceiverType(tree);
        AnnotatedDeclaredType enclosingType = type.getEnclosingType();

        ExecutableElement ctor = TreeUtils.elementFromUse(tree);
        AnnotatedExecutableType con = getAnnotatedType(ctor); // get unsubstituted type
        constructorFromUsePreSubstitution(tree, con, inferTypeArgs);

        // The type arguments inferred for the superclass of an anonymous class created with a
        // diamond, or null.
        TypeArguments anonymousDiamondTypeArgs = null;
        if (tree.getClassBody() != null) {
            // Because the anonymous constructor can't have explicit annotations on its parameters,
            // they are copied from the super constructor invoked in the anonymous constructor. To
            // do this:
            // 1. get unsubstituted type of the super constructor.
            // 2. adapt it to this call site.
            // 3. compute and store the vararg type.
            // 4. copy the parameters to the anonymous constructor, `con`.
            // 5. copy annotations on the return type to `con`.
            ExecutableElement superCtor = TreeUtils.getSuperConstructor(tree);
            AnnotatedExecutableType superCon;
            if (TreeUtils.isDiamondTree(tree)) {
                // The type arguments of the superclass are inferred as for `new C<>(args)` (JLS
                // 15.9.3), so adapt the super constructor to the generic superclass and infer them
                // from it. Adapting it to `type`, the anonymous class, would use the superclass
                // that javac inferred, whose type arguments are defaulted.
                superCon = getAnonymousDiamondSuperConstructor(tree, inferTypeArgs);
                anonymousDiamondTypeArgs =
                        AnnotatedTypes.findTypeArguments(
                                this, tree, superCtor, superCon, inferTypeArgs);
                superCon =
                        (AnnotatedExecutableType)
                                typeVarSubstitutor.substitute(
                                        anonymousDiamondTypeArgs.typeArguments,
                                        superCon,
                                        anonymousDiamondTypeArgs.typeArgumentsInferred);
                if (viewpointAdapter != null) {
                    // Viewpoint adapt the super constructor, because the return type could depend
                    // on the viewpoint and there is an LUB computation later.
                    viewpointAdapter.viewpointAdaptConstructor(type, superCtor, superCon);
                }
            } else {
                superCon = getAnnotatedType(superCtor);
                constructorFromUsePreSubstitution(tree, superCon, inferTypeArgs);
                if (viewpointAdapter != null) {
                    // Viewpoint adapt the super constructor before its type variables are
                    // substituted, because the return type could depend on the viewpoint and
                    // there is an LUB computation later.
                    viewpointAdapter.viewpointAdaptConstructor(type, superCtor, superCon);
                }
                superCon =
                        AnnotatedTypes.asMemberOf(
                                types, this, type, superCon.getElement(), superCon);
            }
            con.computeVarargType(superCon);
            if (superCon.getParameterTypes().size() == con.getParameterTypes().size()) {
                con.setParameterTypes(superCon.getParameterTypes());
            } else {
                // If the super class of the anonymous class has an enclosing type, then it is the
                // first parameter of the anonymous constructor. For example,
                // class Outer { class Inner {} }
                //  new Inner() {};
                // Then javac creates the following constructor:
                //  (.Outer x0) {
                //   x0.super();
                //   }
                // So the code below deals with this.
                // Because the anonymous constructor doesn't have annotated receiver type,
                // we copy the receiver type from the super constructor invoked in the anonymous
                // constructor
                List<AnnotatedTypeMirror> p =
                        new ArrayList<>(superCon.getParameterTypes().size() + 1);
                p.add(con.getParameterTypes().get(0));
                con.setReceiverType(superCon.getReceiverType());
                p.addAll(superCon.getParameterTypes());
                con.setParameterTypes(Collections.unmodifiableList(p));
            }
            TypeElement anonElem =
                    (TypeElement) TreeUtils.elementFromUse(tree).getEnclosingElement();
            Set<? extends AnnotationMirror> superAnnos = superCon.getReturnType().getAnnotations();
            TypeMirror superUnderlyingType = superCon.getReturnType().getUnderlyingType();
            DeclaredType anonSuperType = ElementUtils.getAnonymousSupertype(anonElem);
            if (anonSuperType != null && anonSuperType.asElement().getKind().isInterface()) {
                // When an anonymous class implements an interface, its super constructor is
                // Object.<init>(), which does not carry the interface's annotations. The bound
                // qualifiers should come from the interface, adapted to this viewpoint.
                // (An anonymous class that extends a class needs none of this: superCon's return
                // type already carries that class's annotations.)
                TypeMirror superType = anonSuperType;
                Set<? extends AnnotationMirror> bounds = getTypeDeclarationBounds(superType);
                AnnotationMirrorSet defaultUse = getDefaultAnnosForUses(anonSuperType.asElement());
                if (!defaultUse.isEmpty()) {
                    // Both constrain a use of the interface, so a use must satisfy both: take the
                    // greatest lower bound rather than letting either one alone decide.
                    bounds =
                            qualHierarchy.greatestLowerBoundsShallow(
                                    bounds, superType, defaultUse, superType);
                }
                if (viewpointAdapter != null) {
                    AnnotatedDeclaredType ifaceType =
                            (AnnotatedDeclaredType) toAnnotatedType(superType, false);
                    ifaceType.replaceAnnotations(bounds);
                    bounds = viewpointAdapter.viewpointAdaptType(type, ifaceType).getAnnotations();
                }
                superAnnos =
                        qualHierarchy.greatestLowerBoundsShallow(
                                superAnnos, superUnderlyingType, bounds, superType);
                superUnderlyingType = superType;
            }
            // A type with conflicting annotations, as in `new @A @B C() {}`, which the visitor
            // reports, keeps them.
            if (type.getAnnotations().size() == superAnnos.size()) {
                Set<? extends AnnotationMirror> lub =
                        // TODO: should we use getAnnotationsField() even though it flows to the
                        // QualifierHierarchy?
                        qualHierarchy.leastUpperBoundsShallow(
                                type.getAnnotations(),
                                type.getUnderlyingType(),
                                superAnnos,
                                superUnderlyingType);
                con.getReturnType().replaceAnnotations(lub);
            }
        } else {
            // Store varargType before calling setParameterTypes, otherwise we may lose the
            // varargType as it is the last element of the original parameterTypes.
            // AnnotatedTypes.asMemberOf handles vararg type properly, so we do not need to compute
            // vararg type again.
            con.computeVarargType();
            if (viewpointAdapter != null) {
                // Viewpoint-adapt the qualifiers of the declared type first; asMemberOf then
                // substitutes the type arguments for the type variables of the class, exactly once.
                viewpointAdapter.viewpointAdaptConstructor(type, ctor, con);
            }
            con = AnnotatedTypes.asMemberOf(types, this, type, ctor, con);
        }

        // The anonymous constructor has no type parameters, and for a diamond its parameters were
        // substituted above.
        TypeArguments typeArguments =
                anonymousDiamondTypeArgs != null
                        ? anonymousDiamondTypeArgs
                        : AnnotatedTypes.findTypeArguments(this, tree, ctor, con, inferTypeArgs);
        Map<TypeVariable, AnnotatedTypeMirror> typeParamToTypeArg =
                new HashMap<>(typeArguments.typeArguments);
        List<AnnotatedTypeMirror> typeargs;
        if (typeParamToTypeArg.isEmpty()) {
            typeargs = Collections.emptyList();
        } else {
            typeargs =
                    CollectionsPlume.mapList(
                            (AnnotatedTypeVariable tv) ->
                                    typeParamToTypeArg.get(tv.getUnderlyingType()),
                            con.getTypeVariables());
        }

        con =
                (AnnotatedExecutableType)
                        typeVarSubstitutor.substitute(
                                typeParamToTypeArg, con, typeArguments.typeArgumentsInferred);

        if (mergeStubsWithSource || !ElementUtils.isElementFromSourceCode(ctor)) {
            stubTypes.injectRecordComponentType(types, ctor, con);
        }

        if (typeArguments.needsDefaultedReturnType) {
            // If inference did not compute a reliable return type, then the return type will not be
            // the correct Java type. To avoid crashes elsewhere in the framework, create an ATM
            // with the correct Java type and default annotations. (An error will be issued in the
            // BaseTypeVisitor.)
            TypeMirror typeTM = TreeUtils.typeOf(tree);
            AnnotatedTypeMirror returnType = AnnotatedTypeMirror.createType(typeTM, this, false);
            addDefaultAnnotations(returnType);
            con.setReturnType(returnType);
        }
        if (enclosingType != null) {
            // Reset the enclosing type because it can be substituted incorrectly.
            ((AnnotatedDeclaredType) con.getReturnType()).setEnclosingType(enclosingType);
        }
        if (type.isUnderlyingTypeRaw() || TypesUtils.isRaw(TreeUtils.typeOf(tree))) {
            ((AnnotatedDeclaredType) con.getReturnType()).setIsUnderlyingTypeRaw();
        }
        if (ctor.getEnclosingElement().getKind() == ElementKind.ENUM) {
            AnnotationMirrorSet enumAnnos = getEnumConstructorQualifiers();
            con.getReturnType().replaceAnnotations(enumAnnos);
        }

        if (inferTypeArgs) {
            // Adapt parameters, which makes parameters and arguments be the same size for later
            // checking.
            // The vararg type of con has been already computed and stored when calling
            // typeVarSubstitutor.substitute.
            // TODO: this should not depend on whether type arguments need to be inferred!
            List<AnnotatedTypeMirror> parameters =
                    AnnotatedTypes.adaptParameters(this, con, tree.getArguments(), tree);
            con.setParameterTypes(parameters);
        }
        return new ParameterizedExecutableType(con, typeargs);
    }

    /**
     * Returns the annotations that should be applied to enum constructors. This implementation
     * returns an empty set. Subclasses can override to return a different set.
     *
     * @return the annotations that should be applied to enum constructors
     */
    protected AnnotationMirrorSet getEnumConstructorQualifiers() {
        return new AnnotationMirrorSet();
    }

    /**
     * Returns the annotations written on the constructed type of the constructor reference {@code
     * memberReferenceTree}, as {@code @A} in {@code @A C::new}, without defaults.
     *
     * @param memberReferenceTree a constructor reference
     * @return the annotations written on its constructed type
     */
    public AnnotationMirrorSet getExplicitConstructorReferenceAnnos(
            MemberReferenceTree memberReferenceTree) {
        return fromTypeTree(memberReferenceTree.getQualifierExpression()).getAnnotations();
    }

    /**
     * Returns the annotations explicitly written on a NewClassTree.
     *
     * <p>{@code new @HERE Class()}
     *
     * @param newClassTree a constructor invocation
     * @return the annotations explicitly written on a NewClassTree
     */
    public AnnotationMirrorSet getExplicitNewClassAnnos(NewClassTree newClassTree) {
        if (newClassTree.getClassBody() != null) {
            // In Java 12+, the annotations are on the identifier, so copy them.
            AnnotatedTypeMirror identifierType = fromTypeTree(newClassTree.getIdentifier());
            // In Java 11 and lower, if newClassTree creates an anonymous class, then annotations in
            // this location:
            //   new @HERE Class() {}
            // are not on the identifier newClassTree, but rather on the modifier newClassTree.
            // TODO: once the minimum supported JDK is 12, javac always attaches the annotation to
            // the identifier and this reconciliation (the rest of this if-block, down to and
            // including the addAnnotations call below) can be deleted.
            List<? extends AnnotationTree> annoTrees =
                    newClassTree.getClassBody().getModifiers().getAnnotations();
            // Add the annotations to an AnnotatedTypeMirror removes the annotations that are not
            // supported by this type system.
            identifierType.addAnnotations(TreeUtils.annotationsFromTypeAnnotationTrees(annoTrees));
            return identifierType.getAnnotations();
        } else {
            return fromTypeTree(newClassTree.getIdentifier()).getAnnotations();
        }
    }

    /**
     * Returns the partially-annotated explicit class type arguments of the new class tree. The
     * {@code AnnotatedTypeMirror} only include the annotations explicitly written on the explict
     * type arguments. (If {@code newClass} use a diamond operator, this method returns the empty
     * list.) For example, when called with {@code new MyClass<@HERE String>()} this method would
     * return a list containing {@code @HERE String}.
     *
     * @param newClass a new class tree
     * @return the partially annotated {@code AnnotatedTypeMirror}s for the (explicit) class type
     *     arguments of the new class tree
     */
    protected List<AnnotatedTypeMirror> getExplicitNewClassClassTypeArgs(NewClassTree newClass) {
        if (!TreeUtils.isDiamondTree(newClass)) {
            return ((AnnotatedDeclaredType) fromTypeTree(newClass.getIdentifier()))
                    .getTypeArguments();
        }
        return Collections.emptyList();
    }

    /**
     * Returns the generic supertype of the anonymous class created by {@code tree}, a diamond such
     * as {@code new C<>(args) {...}}: the declared type {@code C<T>} whose type arguments are the
     * type parameters of {@code C}, with the primary annotations and enclosing type of the
     * anonymous class's extends or implements clause.
     *
     * @param tree an anonymous class creation with a diamond
     * @return the generic supertype of the anonymous class
     */
    private AnnotatedDeclaredType getAnonymousDiamondGenericSupertype(NewClassTree tree) {
        AnnotatedDeclaredType clause =
                (AnnotatedDeclaredType) getAnnotatedTypeFromTypeTree(tree.getIdentifier());
        TypeElement superElt = (TypeElement) clause.getUnderlyingType().asElement();
        AnnotatedDeclaredType generic = getAnnotatedType(superElt).asUse();
        generic.replaceAnnotations(clause.getAnnotations());
        AnnotatedDeclaredType enclosing = clause.getEnclosingType();
        generic.setEnclosingType(enclosing == null ? null : enclosing.deepCopy());
        return generic;
    }

    /**
     * Returns the type of the superclass constructor that {@code tree}, an anonymous class creation
     * with a diamond such as {@code new C<>(args) {...}}, invokes, as a member of the generic
     * superclass {@code C<T>}. Type argument inference treats {@code tree} as {@code new C<>(args)}
     * (JLS 15.9.3), and uses this type to infer the type arguments of the superclass. Polymorphic
     * qualifiers are not resolved.
     *
     * @param tree an anonymous class creation with a diamond
     * @return the type of the invoked superclass constructor, before type argument inference
     */
    public AnnotatedExecutableType getAnonymousDiamondSuperConstructor(NewClassTree tree) {
        return getAnonymousDiamondSuperConstructor(tree, false);
    }

    /**
     * Implementation of {@link #getAnonymousDiamondSuperConstructor(NewClassTree)}.
     *
     * @param tree an anonymous class creation with a diamond
     * @param resolvePolyQuals if true, resolve polymorphic qualifiers
     * @return the type of the invoked superclass constructor, before type argument inference
     */
    private AnnotatedExecutableType getAnonymousDiamondSuperConstructor(
            NewClassTree tree, boolean resolvePolyQuals) {
        ExecutableElement superCtor = TreeUtils.getSuperConstructor(tree);
        AnnotatedExecutableType superCon = getAnnotatedType(superCtor);
        constructorFromUsePreSubstitution(tree, superCon, resolvePolyQuals);
        AnnotatedDeclaredType generic = getAnonymousDiamondGenericSupertype(tree);
        if (generic.getUnderlyingType().asElement().getKind().isInterface()) {
            // The super constructor is Object(), which does not mention the type parameters of the
            // interface. They are inferred from the target type alone.
            return superCon;
        }
        return AnnotatedTypes.asMemberOf(types, this, generic, superCtor, superCon);
    }

    /** The anonymous class creations whose superclass is being inferred. */
    private final Set<NewClassTree> anonymousDiamondSupertypesInProgress =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * The anonymous class creations for which {@link #getAnonymousDiamondSupertype} last returned
     * null, so that the supertype of the anonymous class is not the inferred one.
     */
    private final Set<NewClassTree> anonymousDiamondFallbacks =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Returns the supertype of the anonymous class created by {@code tree}, a diamond such as
     * {@code new C<>(args) {...}}, with the type arguments inferred as for {@code new C<>(args)}
     * (JLS 15.9.3). The supertype is the superclass, or the interface that the anonymous class
     * implements.
     *
     * <p>Returns null if inference does not determine the type arguments, or if this method is
     * invoked again for {@code tree} while it infers them. The caller then uses javac's supertype,
     * which has defaulted type arguments. Invariant: a supertype that is not the inferred one is
     * never cached; see {@link #hasChangingSupertype}.
     *
     * @param tree an anonymous class creation with a diamond
     * @return the inferred supertype of the anonymous class, or null
     */
    public @Nullable AnnotatedDeclaredType getAnonymousDiamondSupertype(NewClassTree tree) {
        if (!anonymousDiamondSupertypesInProgress.add(tree)) {
            anonymousDiamondFallbacks.add(tree);
            return null;
        }
        try {
            AnnotatedExecutableType superCon = getAnonymousDiamondSuperConstructor(tree, true);
            TypeArguments typeArgs =
                    AnnotatedTypes.findTypeArguments(
                            this, tree, superCon.getElement(), superCon, true);
            if (typeArgs.needsDefaultedReturnType || typeArgs.typeArguments.isEmpty()) {
                anonymousDiamondFallbacks.add(tree);
                return null;
            }
            AnnotatedDeclaredType result =
                    (AnnotatedDeclaredType)
                            typeVarSubstitutor.substitute(
                                    typeArgs.typeArguments,
                                    getAnonymousDiamondGenericSupertype(tree),
                                    typeArgs.typeArgumentsInferred);
            anonymousDiamondFallbacks.remove(tree);
            return result;
        } finally {
            anonymousDiamondSupertypesInProgress.remove(tree);
        }
    }

    /**
     * Returns true if {@code type} is an anonymous class created with a diamond, as in {@code new
     * C<>(args) {...}}, whose supertype is not yet known to be the final inferred one, so that
     * types that depend on it must not be cached. This is the case while
     *
     * <ul>
     *   <li>the inferred supertype can still change (see {@link
     *       #isAnonymousDiamondSupertypeFinal}),
     *   <li>the supertype is being inferred, so that a result computed now uses javac's supertype,
     *       or
     *   <li>the last inference did not produce a supertype, so javac's supertype is used.
     * </ul>
     *
     * Invariant: a supertype that is not the inferred one is never cached.
     *
     * @param type a declared type
     * @return true if the supertype of {@code type} must not be relied on or cached
     */
    private boolean hasChangingSupertype(AnnotatedDeclaredType type) {
        NewClassTree creation = getAnonymousDiamondCreation(type);
        return creation != null
                && (!isAnonymousDiamondSupertypeFinal(creation)
                        || anonymousDiamondSupertypesInProgress.contains(creation)
                        || anonymousDiamondFallbacks.contains(creation));
    }

    /**
     * Returns true if the supertype inferred for the anonymous class created by {@code creation}, a
     * diamond such as {@code new C<>(args) {...}}, can no longer change. It is inferred from the
     * types of the arguments and of the context, which change during dataflow analysis of the
     * enclosing method.
     *
     * <p>This implementation, which performs no dataflow analysis, returns true, like {@link
     * #canUseCachedFlowDependentType(ExpressionTree)}. {@link GenericAnnotatedTypeFactory} returns
     * true once dataflow analysis of the anonymous class has started, which is after that of the
     * enclosing method. A factory that does not keep track of the analyzed classes itself must
     * forward to the factory that does.
     *
     * @param creation an anonymous class creation with a diamond
     * @return true if the inferred supertype of the anonymous class can no longer change
     */
    public boolean isAnonymousDiamondSupertypeFinal(NewClassTree creation) {
        return true;
    }

    /**
     * Returns the class instance creation expression of {@code type}'s class if that is an
     * anonymous class created with a diamond, as in {@code new C<>(args) {...}}.
     *
     * <p>The supertype of such a class is inferred from the creation expression and its context,
     * and can change during dataflow analysis; see {@link #hasChangingSupertype}.
     *
     * @param type a declared type
     * @return the anonymous class creation with a diamond that declares {@code type}'s class, or
     *     null
     */
    public @Nullable NewClassTree getAnonymousDiamondCreation(AnnotatedDeclaredType type) {
        TypeElement elt = (TypeElement) type.getUnderlyingType().asElement();
        if (!ElementUtils.isAnonymous(elt)) {
            return null;
        }
        ClassTree classTree = trees.getTree(elt);
        TreePath path = classTree == null ? null : getPath(classTree);
        TreePath parent = path == null ? null : path.getParentPath();
        if (parent != null
                && parent.getLeaf() instanceof NewClassTree
                && TreeUtils.isDiamondTree(parent.getLeaf())) {
            return (NewClassTree) parent.getLeaf();
        }
        return null;
    }

    /**
     * A callback method for the AnnotatedTypeFactory subtypes to customize the handling of the
     * declared constructor type before type variable substitution.
     *
     * @param tree a NewClassTree from constructorFromUse()
     * @param type declared method type before type variable substitution
     * @param resolvePolyQuals if true, resolve polymorphic qualifiers
     */
    protected void constructorFromUsePreSubstitution(
            NewClassTree tree, AnnotatedExecutableType type, boolean resolvePolyQuals) {}

    /**
     * Returns the return type of the method {@code m}.
     *
     * @param m tree of a method declaration
     * @return the return type of the method
     */
    public AnnotatedTypeMirror getMethodReturnType(MethodTree m) {
        AnnotatedExecutableType methodType = getAnnotatedType(m);
        AnnotatedTypeMirror ret = methodType.getReturnType();
        // getAnnotatedType(m) may be a shared frozen cache value; callers of this method (and its
        // overrides) mutate the returned type, so hand back a mutable copy in that case.
        if (ret.isFrozen()) {
            ret = ret.deepCopy();
        }
        return ret;
    }

    /**
     * Returns the return type of the method {@code m} at the return statement {@code r}. This
     * implementation just calls {@link #getMethodReturnType(MethodTree)}, but subclasses may
     * override this method to change the type based on the return statement.
     *
     * @param m tree of a method declaration
     * @param r a return statement within method {@code m}
     * @return the return type of the method {@code m} at the return statement {@code r}
     */
    public AnnotatedTypeMirror getMethodReturnType(MethodTree m, ReturnTree r) {
        return getMethodReturnType(m);
    }

    /**
     * Returns the annotated boxed type of the given primitive type. The returned type would only
     * have the annotations on the given type.
     *
     * <p>Subclasses may override this method safely to override this behavior.
     *
     * @param type the primitive type
     * @return the boxed declared type of the passed primitive type
     */
    public AnnotatedDeclaredType getBoxedType(AnnotatedPrimitiveType type) {
        TypeElement typeElt = types.boxedClass(type.getUnderlyingType());
        AnnotatedDeclaredType dt = fromElement(typeElt).asUse();
        dt.addAnnotations(type.getAnnotationsField());
        return dt;
    }

    /**
     * Returns a primitive type: either the argument, or the result of unboxing it (which might
     * affect its annotations).
     *
     * <p>Subclasses should override {@link #getUnboxedType} rather than this method.
     *
     * @param type a type: a primitive or boxed primitive
     * @return the unboxed variant of the type
     */
    public final AnnotatedPrimitiveType applyUnboxing(AnnotatedTypeMirror type) {
        TypeMirror underlying = type.getUnderlyingType();
        if (TypesUtils.isPrimitive(underlying)) {
            return (AnnotatedPrimitiveType) type;
        } else if (TypesUtils.isBoxedPrimitive(underlying)) {
            return getUnboxedType((AnnotatedDeclaredType) type);
        } else {
            throw new BugInCF("Bad argument to applyUnboxing: " + type);
        }
    }

    /**
     * Returns the annotated primitive type of the given declared type if it is a boxed declared
     * type. Otherwise, it throws <i>IllegalArgumentException</i> exception.
     *
     * <p>In the {@code AnnotatedTypeFactory} implementation, the returned type has the same primary
     * annotations as the given type. Subclasses may override this behavior.
     *
     * @param type the declared type
     * @return the unboxed primitive type
     * @throws IllegalArgumentException if the type given has no unbox conversion
     */
    public AnnotatedPrimitiveType getUnboxedType(AnnotatedDeclaredType type)
            throws IllegalArgumentException {
        PrimitiveType primitiveType = types.unboxedType(type.getUnderlyingType());
        AnnotatedPrimitiveType pt =
                (AnnotatedPrimitiveType) AnnotatedTypeMirror.createType(primitiveType, this, false);
        pt.addAnnotations(type.getAnnotationsField());
        return pt;
    }

    /**
     * Returns AnnotatedDeclaredType with underlying type String and annotations copied from type.
     * Subclasses may change the annotations.
     *
     * @param type type to convert to String
     * @return AnnotatedTypeMirror that results from converting type to a String type
     */
    // TODO: Test that this is called in all the correct locations
    // See Issue #715
    // https://github.com/typetools/checker-framework/issues/715
    public AnnotatedDeclaredType getStringType(AnnotatedTypeMirror type) {
        TypeMirror stringTypeMirror = TypesUtils.typeFromClass(String.class, types, elements);
        AnnotatedDeclaredType stringATM =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(
                                stringTypeMirror, this, type.isDeclaration());
        stringATM.addAnnotations(type.getEffectiveAnnotations());
        return stringATM;
    }

    /**
     * Returns a widened type if applicable, otherwise returns its first argument.
     *
     * <p>Subclasses should override {@link #getWidenedAnnotations} rather than this method.
     *
     * @param exprType type to possibly widen
     * @param widenedType type to possibly widen to; its annotations are ignored
     * @return if widening is applicable, the result of converting {@code type} to the underlying
     *     type of {@code widenedType}; otherwise {@code type}
     */
    public final AnnotatedTypeMirror getWidenedType(
            AnnotatedTypeMirror exprType, AnnotatedTypeMirror widenedType) {
        TypeKind exprKind = exprType.getKind();
        TypeKind widenedKind = widenedType.getKind();

        if (!TypeKindUtils.isNumeric(widenedKind)) {
            // The target type is not a numeric primitive, so primitive widening is not applicable.
            return exprType;
        }

        AnnotatedPrimitiveType exprPrimitiveType;
        if (TypeKindUtils.isNumeric(exprKind)) {
            exprPrimitiveType = (AnnotatedPrimitiveType) exprType;
        } else if (TypesUtils.isNumericBoxed(exprType.getUnderlyingType())) {
            exprPrimitiveType = getUnboxedType((AnnotatedDeclaredType) exprType);
        } else {
            return exprType;
        }

        switch (TypeKindUtils.getPrimitiveConversionKind(
                exprPrimitiveType.getKind(), widenedType.getKind())) {
            case WIDENING:
                return getWidenedPrimitive(exprPrimitiveType, widenedType.getUnderlyingType());
            case NARROWING:
                return getNarrowedPrimitive(exprPrimitiveType, widenedType.getUnderlyingType());
            case SAME:
                return exprType;
        }
        throw new BugInCF("unhandled PrimitiveConversionKind");
    }

    /**
     * Applies widening if applicable, otherwise returns its first argument.
     *
     * <p>Subclasses should override {@link #getWidenedAnnotations} rather than this method.
     *
     * @param exprAnnos annotations to possibly widen
     * @param exprTypeMirror type to possibly widen
     * @param widenedType type to possibly widen to; its annotations are ignored
     * @return if widening is applicable, the result of converting {@code type} to the underlying
     *     type of {@code widenedType}; otherwise {@code type}
     */
    public final AnnotatedTypeMirror getWidenedType(
            AnnotationMirrorSet exprAnnos,
            TypeMirror exprTypeMirror,
            AnnotatedTypeMirror widenedType) {
        AnnotatedTypeMirror exprType = toAnnotatedType(exprTypeMirror, false);
        exprType.replaceAnnotations(exprAnnos);
        return getWidenedType(exprType, widenedType);
    }

    /**
     * Returns an AnnotatedPrimitiveType with underlying type {@code widenedTypeMirror} and with
     * annotations copied or adapted from {@code type}.
     *
     * @param type type to widen; a primitive or boxed primitive
     * @param widenedTypeMirror underlying type for the returned type mirror; a primitive or boxed
     *     primitive (same boxing as {@code type})
     * @return result of converting {@code type} to {@code widenedTypeMirror}
     */
    private AnnotatedPrimitiveType getWidenedPrimitive(
            AnnotatedPrimitiveType type, TypeMirror widenedTypeMirror) {
        AnnotatedPrimitiveType result =
                (AnnotatedPrimitiveType)
                        AnnotatedTypeMirror.createType(
                                widenedTypeMirror, this, type.isDeclaration());
        result.addAnnotations(
                // TODO: would it be safe to use type.getAnnotationsField()? Subclass could override
                // getWidenedAnnotations and modify the set.
                getWidenedAnnotations(type.getAnnotations(), type.getKind(), result.getKind()));
        return result;
    }

    /**
     * Returns annotations applicable to type {@code narrowedTypeKind}, that are copied or adapted
     * from {@code annos}.
     *
     * @param annos annotations to narrow, from a primitive or boxed primitive
     * @param typeKind primitive type to narrow
     * @param narrowedTypeKind target for the returned annotations; a primitive type that is
     *     narrower than {@code typeKind} (in the sense of JLS 5.1.3)
     * @return result of converting {@code annos} from {@code typeKind} to {@code narrowedTypeKind}
     */
    public AnnotationMirrorSet getNarrowedAnnotations(
            AnnotationMirrorSet annos, TypeKind typeKind, TypeKind narrowedTypeKind) {
        return annos;
    }

    /**
     * Returns annotations applicable to type {@code widenedTypeKind}, that are copied or adapted
     * from {@code annos}.
     *
     * @param annos annotations to widen, from a primitive or boxed primitive
     * @param typeKind primitive type to widen
     * @param widenedTypeKind target for the returned annotations; a primitive type that is wider
     *     than {@code typeKind} (in the sense of JLS 5.1.2)
     * @return result of converting {@code annos} from {@code typeKind} to {@code widenedTypeKind}
     */
    public AnnotationMirrorSet getWidenedAnnotations(
            AnnotationMirrorSet annos, TypeKind typeKind, TypeKind widenedTypeKind) {
        return annos;
    }

    /**
     * Returns the types of the two arguments to the BinaryTree. Please refer to {@link
     * #binaryTreeArgTypes(TypeMirror, AnnotatedTypeMirror, AnnotatedTypeMirror)} )} for more
     * details.
     *
     * @param tree a binary tree
     * @return the types of the two arguments
     */
    public Pair<AnnotatedTypeMirror, AnnotatedTypeMirror> binaryTreeArgTypes(BinaryTree tree) {
        return binaryTreeArgTypes(
                TreeUtils.typeOf(tree),
                getAnnotatedType(tree.getLeftOperand()),
                getAnnotatedType(tree.getRightOperand()));
    }

    /**
     * Returns the types of the two arguments to the CompoundAssignmentTree. Please refer to {@link
     * #binaryTreeArgTypes(TypeMirror, AnnotatedTypeMirror, AnnotatedTypeMirror)} ) for more
     * details.
     *
     * @param tree a compound assignment tree
     * @return the types of the two arguments
     */
    public Pair<AnnotatedTypeMirror, AnnotatedTypeMirror> compoundAssignmentTreeArgTypes(
            CompoundAssignmentTree tree) {
        return binaryTreeArgTypes(
                TreeUtils.typeOf(tree.getVariable()),
                getAnnotatedType(tree.getVariable()),
                getAnnotatedType(tree.getExpression()));
    }

    /**
     * Returns the types of the two arguments to a binary operation. There are two special cases:
     *
     * <p>1. If both operands have numeric type, widening and unboxing will be applied accordingly.
     *
     * <p>2. If we have a non-string operand in a string concatenation (i.e., result is a string),
     * we will always return a string ATM for the operand. The resulting ATM will have the original
     * annotations with the declaration bounds of string type applied. Please check {@link
     * #getAnnotationOrTypeDeclarationBound} for more details.
     *
     * @param resultType the type of the result of a binary operation
     * @param left the type of the left argument of a binary operation
     * @param right the type of the right argument of a binary operation
     * @return the types of the two arguments
     */
    protected Pair<AnnotatedTypeMirror, AnnotatedTypeMirror> binaryTreeArgTypes(
            TypeMirror resultType, AnnotatedTypeMirror left, AnnotatedTypeMirror right) {
        TypeKind widenedNumericType =
                TypeKindUtils.widenedNumericType(
                        left.getUnderlyingType(), right.getUnderlyingType());
        if (TypeKindUtils.isNumeric(widenedNumericType)) {
            TypeMirror widenedNumericTypeMirror = types.getPrimitiveType(widenedNumericType);
            AnnotatedPrimitiveType leftUnboxed = applyUnboxing(left);
            AnnotatedPrimitiveType rightUnboxed = applyUnboxing(right);
            AnnotatedPrimitiveType leftWidened =
                    (leftUnboxed.getKind() == widenedNumericType
                            ? leftUnboxed
                            : getWidenedPrimitive(leftUnboxed, widenedNumericTypeMirror));
            AnnotatedPrimitiveType rightWidened =
                    (rightUnboxed.getKind() == widenedNumericType
                            ? rightUnboxed
                            : getWidenedPrimitive(rightUnboxed, widenedNumericTypeMirror));
            return Pair.of(leftWidened, rightWidened);
        } else if (TypesUtils.isString(resultType)) {
            // the result of a binary operation is String iff it's string concatenation
            AnnotatedTypeMirror leftStringConverted = left;
            AnnotatedTypeMirror rightStringConverted = right;

            if (!TypesUtils.isString(left.getUnderlyingType())) {
                leftStringConverted = toAnnotatedType(resultType, false);
                AnnotationMirrorSet annos =
                        getAnnotationOrTypeDeclarationBound(
                                resultType, left.getEffectiveAnnotations());
                leftStringConverted.addAnnotations(annos);
            }
            if (!TypesUtils.isString(right.getUnderlyingType())) {
                rightStringConverted = toAnnotatedType(resultType, false);
                AnnotationMirrorSet annos =
                        getAnnotationOrTypeDeclarationBound(
                                resultType, right.getEffectiveAnnotations());
                rightStringConverted.addAnnotations(annos);
            }
            return Pair.of(leftStringConverted, rightStringConverted);
        }

        return Pair.of(left, right);
    }

    /**
     * Returns AnnotatedPrimitiveType with underlying type {@code narrowedTypeMirror} and with
     * annotations copied or adapted from {@code type}.
     *
     * <p>Currently this method is called only for primitives that are narrowed at assignments from
     * literal ints, for example, {@code byte b = 1;}. All other narrowing conversions happen at
     * typecasts.
     *
     * @param type type to narrow
     * @param narrowedTypeMirror underlying type for the returned type mirror
     * @return result of converting {@code type} to {@code narrowedTypeMirror}
     */
    public AnnotatedPrimitiveType getNarrowedPrimitive(
            AnnotatedPrimitiveType type, TypeMirror narrowedTypeMirror) {
        AnnotatedPrimitiveType narrowed =
                (AnnotatedPrimitiveType)
                        AnnotatedTypeMirror.createType(
                                narrowedTypeMirror, this, type.isDeclaration());
        narrowed.addAnnotations(type.getAnnotationsField());
        return narrowed;
    }

    // **********************************************************************
    // random methods wrapping #getAnnotatedType(Tree) and #fromElement(Tree)
    // with appropriate casts to reduce casts on the client side
    // **********************************************************************

    /**
     * See {@link #getAnnotatedType(Tree)}.
     *
     * @see #getAnnotatedType(Tree)
     */
    public final AnnotatedDeclaredType getAnnotatedType(ClassTree tree) {
        return (AnnotatedDeclaredType) getAnnotatedType((Tree) tree);
    }

    /**
     * See {@link #getAnnotatedType(Tree)}.
     *
     * @see #getAnnotatedType(Tree)
     */
    public final AnnotatedDeclaredType getAnnotatedType(NewClassTree tree) {
        return (AnnotatedDeclaredType) getAnnotatedType((Tree) tree);
    }

    /**
     * See {@link #getAnnotatedType(Tree)}.
     *
     * @see #getAnnotatedType(Tree)
     */
    public final AnnotatedArrayType getAnnotatedType(NewArrayTree tree) {
        return (AnnotatedArrayType) getAnnotatedType((Tree) tree);
    }

    /**
     * See {@link #getAnnotatedType(Tree)}.
     *
     * @see #getAnnotatedType(Tree)
     */
    public final AnnotatedExecutableType getAnnotatedType(MethodTree tree) {
        return (AnnotatedExecutableType) getAnnotatedType((Tree) tree);
    }

    /**
     * See {@link #getAnnotatedType(Element)}.
     *
     * @see #getAnnotatedType(Element)
     */
    public final AnnotatedDeclaredType getAnnotatedType(TypeElement elt) {
        return (AnnotatedDeclaredType) getAnnotatedType((Element) elt);
    }

    /**
     * See {@link #getAnnotatedType(Element)}.
     *
     * @see #getAnnotatedType(Element)
     */
    public final AnnotatedExecutableType getAnnotatedType(ExecutableElement elt) {
        return (AnnotatedExecutableType) getAnnotatedType((Element) elt);
    }

    /**
     * See {@link #getFrozenAnnotatedType(Element)}.
     *
     * @see #getFrozenAnnotatedType(Element)
     */
    public final AnnotatedDeclaredType getFrozenAnnotatedType(TypeElement elt) {
        return (AnnotatedDeclaredType) getFrozenAnnotatedType((Element) elt);
    }

    /**
     * See {@link #getFrozenAnnotatedType(Element)}.
     *
     * @see #getFrozenAnnotatedType(Element)
     */
    public final AnnotatedExecutableType getFrozenAnnotatedType(ExecutableElement elt) {
        return (AnnotatedExecutableType) getFrozenAnnotatedType((Element) elt);
    }

    /**
     * See {@link #fromElement(Element)}.
     *
     * @see #fromElement(Element)
     */
    public final AnnotatedDeclaredType fromElement(TypeElement elt) {
        return (AnnotatedDeclaredType) fromElement((Element) elt);
    }

    /**
     * See {@link #fromElement(Element)}.
     *
     * @see #fromElement(Element)
     */
    public final AnnotatedExecutableType fromElement(ExecutableElement elt) {
        return (AnnotatedExecutableType) fromElement((Element) elt);
    }

    // **********************************************************************
    // Helper methods for this classes
    // **********************************************************************

    /**
     * Returns true if the given annotation is a part of the type system under which this type
     * factory operates. Null is never a supported qualifier; the parameter is nullable to allow the
     * result of canonicalAnnotation to be passed in directly.
     *
     * <p>{@code am} is checked exactly as given: an alias for a supported qualifier fails this
     * check. For an annotation as written, such as one read from an {@link
     * com.sun.source.tree.AnnotationTree}, use {@link #isSupportedQualifierOrAlias} instead.
     *
     * @param am any annotation
     * @return true if that annotation is part of the type system under which this type factory
     *     operates, false otherwise
     */
    @EnsuresNonNullIf(expression = "#1", result = true)
    public boolean isSupportedQualifier(@Nullable AnnotationMirror am) {
        if (am == null) {
            return false;
        }
        return isSupportedQualifier(AnnotationUtils.annotationName(am));
    }

    /**
     * Returns true if the given class is a part of the type system under which this type factory
     * operates.
     *
     * @param clazz annotation class
     * @return true if that class is a type qualifier in the type system under which this type
     *     factory operates, false otherwise
     */
    public boolean isSupportedQualifier(Class<? extends Annotation> clazz) {
        return getSupportedTypeQualifiers().contains(clazz);
    }

    /**
     * Returns true if the given class name is a part of the type system under which this type
     * factory operates.
     *
     * @param className fully-qualified annotation class name
     * @return true if that class name is a type qualifier in the type system under which this type
     *     factory operates, false otherwise
     */
    public boolean isSupportedQualifier(String className) {
        return getSupportedTypeQualifierNames().contains(className);
    }

    /**
     * Adds the annotation {@code aliasClass} as an alias for the canonical annotation {@code
     * canonicalAnno} that will be used by the Checker Framework in the alias's place.
     *
     * <p>By specifying the alias/canonical relationship using this method, the elements of the
     * alias are not preserved when the canonical annotation to use is constructed from the alias.
     * If you want the elements to be copied over as well, use {@link
     * #addAliasedTypeAnnotation(Class, Class, boolean, String...)}.
     *
     * <p>This method must be called before {@link #postInit}.
     *
     * @param aliasClass the class of the aliased annotation
     * @param canonicalAnno the canonical annotation
     */
    protected void addAliasedTypeAnnotation(Class<?> aliasClass, AnnotationMirror canonicalAnno) {
        addAliasedTypeAnnotation(aliasClass.getCanonicalName(), canonicalAnno);
    }

    /**
     * Adds the annotation, whose fully-qualified name is given by {@code aliasName}, as an alias
     * for the canonical annotation {@code canonicalAnno} that will be used by the Checker Framework
     * in the alias's place.
     *
     * <p>Use this method if the alias class is not necessarily on the classpath at Checker
     * Framework compile and run time. Otherwise, use {@link #addAliasedTypeAnnotation(Class,
     * AnnotationMirror)} which prevents the possibility of a typo in the class name.
     *
     * @param aliasName the canonical name of the aliased annotation
     * @param canonicalAnno the canonical annotation
     */
    // aliasName is annotated as @FullyQualifiedName because there is no way to confirm that the
    // name of an external annotation is a canonical name.
    protected void addAliasedTypeAnnotation(
            @FullyQualifiedName String aliasName, AnnotationMirror canonicalAnno) {
        if (isSupportedQualifier(aliasName)) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory: alias %s should not be in type hierarchy for %s",
                    aliasName, this.getClass().getSimpleName());
        }
        if (!isSupportedQualifier(canonicalAnno)) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory: canonical annotation %s is not in type hierarchy for %s",
                    canonicalAnno, this.getClass().getSimpleName());
        }
        aliases.put(aliasName, new Alias(aliasName, canonicalAnno, false, null, null));
    }

    /**
     * Adds the annotation {@code aliasClass} as an alias for the canonical annotation {@code
     * canonicalClass} that will be used by the Checker Framework in the alias's place.
     *
     * <p>You may specify the copyElements flag to indicate whether you want the elements of the
     * alias to be copied over when the canonical annotation is constructed as a copy of {@code
     * canonicalClass}. Be careful that the framework will try to copy the elements by name
     * matching, so make sure that names and types of the elements to be copied over are exactly the
     * same as the ones in the canonical annotation. Otherwise, an 'Couldn't find element in
     * annotation' error is raised.
     *
     * <p>To facilitate the cases where some of the elements are ignored on purpose when
     * constructing the canonical annotation, this method also provides a varargs {@code
     * ignorableElements} for you to explicitly specify the ignoring rules. For example, {@code
     * org.checkerframework.checker.index.qual.IndexFor} is an alias of {@code
     * org.checkerframework.checker.index.qual.NonNegative}, but the element "value" of
     * {@code @IndexFor} should be ignored when constructing {@code @NonNegative}. In the cases
     * where all elements are ignored, we can simply use {@link #addAliasedTypeAnnotation(Class,
     * AnnotationMirror)} instead.
     *
     * @param aliasClass the class of the aliased annotation
     * @param canonicalClass the class of the canonical annotation
     * @param copyElements a flag that indicates whether you want to copy the elements over when
     *     getting the alias from the canonical annotation
     * @param ignorableElements a list of elements that can be safely dropped when the elements are
     *     being copied over
     */
    protected void addAliasedTypeAnnotation(
            Class<?> aliasClass,
            Class<?> canonicalClass,
            boolean copyElements,
            String... ignorableElements) {
        addAliasedTypeAnnotation(
                aliasClass.getCanonicalName(), canonicalClass, copyElements, ignorableElements);
    }

    /**
     * Adds the annotation, whose fully-qualified name is given by {@code aliasName}, as an alias
     * for the canonical annotation {@code canonicalAnno} that will be used by the Checker Framework
     * in the alias's place.
     *
     * <p>Use this method if the alias class is not necessarily on the classpath at Checker
     * Framework compile and run time. Otherwise, use {@link #addAliasedTypeAnnotation(Class, Class,
     * boolean, String[])} which prevents the possibility of a typo in the class name.
     *
     * @param aliasName the canonical name of the aliased class
     * @param canonicalAnno the canonical annotation
     * @param copyElements a flag that indicates whether we want to copy the elements over when
     *     getting the alias from the canonical annotation
     * @param ignorableElements a list of elements that can be safely dropped when the elements are
     *     being copied over
     */
    // aliasName is annotated as @FullyQualifiedName because there is no way to confirm that the
    // name of an external annotation is a canoncal name.
    protected void addAliasedTypeAnnotation(
            @FullyQualifiedName String aliasName,
            Class<?> canonicalAnno,
            boolean copyElements,
            String... ignorableElements) {
        // The copyElements argument disambiguates overloading.
        if (!copyElements) {
            throw new BugInCF("Do not call with false");
        }
        if (isSupportedQualifier(aliasName)) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory: alias %s should not be in type hierarchy for %s",
                    aliasName, this.getClass().getSimpleName());
        }
        if (!isSupportedQualifier(canonicalAnno.getCanonicalName())) {
            throw new TypeSystemError(
                    "AnnotatedTypeFactory: canonical annotation %s is not in type hierarchy for %s",
                    canonicalAnno.getCanonicalName(), this.getClass().getSimpleName());
        }
        aliases.put(
                aliasName,
                new Alias(
                        aliasName,
                        null,
                        copyElements,
                        canonicalAnno.getCanonicalName(),
                        ignorableElements));
    }

    /**
     * Returns true if the given annotation class is an alias for some other annotation.
     *
     * @param annoClass an annotation class
     * @return true if the given annotation class is an alias for some other annotation
     */
    public boolean isAliasedTypeAnnotation(Class<?> annoClass) {
        return aliases.containsKey(annoClass.getCanonicalName());
    }

    /**
     * Returns the canonical annotation for the passed annotation. May return its argument: that is
     * the result if the passed annotation is not an alias of a canonical one in the framework.
     *
     * <p>A canonical annotation is the internal annotation that will be used by the Checker
     * Framework in the aliased annotation's place.
     *
     * <p>Use this on an annotation as written, such as one read from an {@link
     * com.sun.source.tree.AnnotationTree}, before comparing it against a canonical annotation. If
     * the comparison is instead against this checker's supported qualifiers -- the most common case
     * -- use {@link #asSupportedQualifier} or {@link #isSupportedQualifierOrAlias} directly: {@code
     * am} may resolve to an annotation this checker does not support, which those two methods
     * filter out and this one does not.
     *
     * @param am the qualifier to canonicalize
     * @return the canonical annotation, which is {@code am} itself if {@code am} is not an alias
     */
    public AnnotationMirror canonicalAnnotation(AnnotationMirror am) {
        TypeElement elem = (TypeElement) am.getAnnotationType().asElement();
        String qualName = ElementUtils.getQualifiedName(elem);
        Alias alias = aliases.get(qualName);
        if (alias == null) {
            return am;
        }
        if (alias.copyElements) {
            AnnotationBuilder builder = new AnnotationBuilder(processingEnv, alias.canonicalName);
            builder.copyElementValuesFromAnnotation(am, alias.ignorableElements);
            return builder.build();
        } else {
            return alias.canonical;
        }
    }

    /**
     * Returns {@code writtenAnno} if it is a supported qualifier, or its canonical form if that is
     * a supported qualifier, or null if neither is.
     *
     * <p>Use this on an annotation as written when the caller needs the qualifier itself afterward,
     * not just whether one exists -- for example, to add it to a type or to build a default from
     * it. Unlike {@link #canonicalAnnotation}, which returns a value regardless of whether it is
     * actually supported, this filters to only a supported qualifier: {@code writtenAnno} might be
     * neither this checker's qualifier nor an alias for one, in which case there is nothing this
     * checker can use it for.
     *
     * @param writtenAnno an annotation as written, possibly an alias
     * @return {@code writtenAnno} or its canonical form, whichever is a supported qualifier; null
     *     if neither is
     */
    public @Nullable AnnotationMirror asSupportedQualifier(AnnotationMirror writtenAnno) {
        if (isSupportedQualifier(writtenAnno)) {
            return writtenAnno;
        }
        AnnotationMirror canonical = canonicalAnnotation(writtenAnno);
        return isSupportedQualifier(canonical) ? canonical : null;
    }

    /**
     * Returns true if {@code writtenAnno} is a supported qualifier, or an alias for one.
     *
     * <p>Use this on an annotation as written when the caller needs only the yes/no answer, such as
     * whether to report a diagnostic about it; see {@link #asSupportedQualifier} when the qualifier
     * itself is needed afterward.
     *
     * @param writtenAnno an annotation as written, possibly an alias
     * @return true if {@code writtenAnno} is a supported qualifier or an alias for one
     */
    public boolean isSupportedQualifierOrAlias(AnnotationMirror writtenAnno) {
        return asSupportedQualifier(writtenAnno) != null;
    }

    /**
     * Returns true if some annotation in {@code writtenAnnos} is {@code target}, or an alias for
     * it.
     *
     * <p>Use this rather than {@link AnnotationUtils#containsSame} when {@code writtenAnnos} holds
     * annotations as written, such as ones read from a tree.
     *
     * @param writtenAnnos annotations as written, possibly aliases
     * @param target a canonical annotation
     * @return true if some annotation in {@code writtenAnnos} stands for {@code target}
     */
    public boolean containsSameOrAlias(
            Collection<? extends AnnotationMirror> writtenAnnos, AnnotationMirror target) {
        for (AnnotationMirror writtenAnno : writtenAnnos) {
            if (AnnotationUtils.areSame(canonicalAnnotation(writtenAnno), target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Add the annotation {@code alias} as an alias for the declaration annotation {@code
     * annotation}, where the annotation mirror {@code annotationToUse} will be used instead. If
     * multiple calls are made with the same {@code annotation}, then the {@code annotationToUse}
     * must be the same.
     *
     * <p>The point of {@code annotationToUse} is that it may include elements/fields.
     *
     * @param alias the class of the alias annotation
     * @param annotationClass the class of the canonical annotation
     * @param annotationToUse the annotation mirror to use
     */
    protected void addAliasedDeclAnnotation(
            Class<? extends Annotation> alias,
            Class<? extends Annotation> annotationClass,
            AnnotationMirror annotationToUse) {
        addAliasedDeclAnnotation(
                alias.getCanonicalName(), annotationClass.getCanonicalName(), annotationToUse);
    }

    /**
     * Add the annotation {@code alias} as an alias for the declaration annotation {@code
     * annotation}, where the annotation mirror {@code annotationToUse} will be used instead. If
     * multiple calls are made with the same {@code annotation}, then the {@code annotationToUse}
     * must be the same.
     *
     * <p>The point of {@code annotationToUse} is that it may include elements/fields.
     *
     * @param alias the fully-qualified name of the alias annotation
     * @param annotationClassName the fully-qualified name of the canonical annotation
     * @param annotationToUse the annotation mirror to use
     */
    protected void addAliasedDeclAnnotation(
            @FullyQualifiedName String alias,
            @FullyQualifiedName String annotationClassName,
            AnnotationMirror annotationToUse) {
        Map<@FullyQualifiedName String, AnnotationMirror> mapping =
                declAliases.get(annotationClassName);
        if (mapping == null) {
            mapping = new HashMap<>(1);
            declAliases.put(annotationClassName, mapping);
        }
        AnnotationMirror prev = mapping.put(alias, annotationToUse);
        // There already was a mapping. Raise an error.
        if (prev != null && !AnnotationUtils.areSame(prev, annotationToUse)) {
            throw new TypeSystemError(
                    "Multiple aliases for %s: %s cannot map to %s and %s.",
                    annotationClassName, alias, prev, annotationToUse);
        }
    }

    /**
     * Adds the annotation {@code annotation} in the set of declaration annotations that should be
     * inherited. A declaration annotation will be inherited if it is in this list, or if it has the
     * meta-annotation @InheritedAnnotation. The meta-annotation @InheritedAnnotation should be used
     * instead of this method, if possible.
     */
    protected void addInheritedAnnotation(AnnotationMirror annotation) {
        inheritedAnnotations.add(annotation);
    }

    /**
     * A convenience method that converts a {@link TypeMirror} to an empty {@link
     * AnnotatedTypeMirror} using {@link AnnotatedTypeMirror#createType}.
     *
     * @param t the {@link TypeMirror}
     * @param declaration true if the result should be marked as a type declaration
     * @return an {@link AnnotatedTypeMirror} that has {@code t} as its underlying type
     */
    protected final AnnotatedTypeMirror toAnnotatedType(TypeMirror t, boolean declaration) {
        return AnnotatedTypeMirror.createType(t, this, declaration);
    }

    /**
     * Determines an empty annotated type of the given tree. In other words, finds the {@link
     * TypeMirror} for the tree and converts that into an {@link AnnotatedTypeMirror}, but does not
     * add any annotations to the result.
     *
     * <p>Most users will want to use {@link #getAnnotatedType(Tree)} instead; this method is mostly
     * for internal use.
     *
     * @param tree the tree to analyze
     * @return the type of {@code tree}, without any annotations
     */
    protected final AnnotatedTypeMirror type(Tree tree) {
        boolean isDeclaration = TreeUtils.isClassTree(tree);

        // Attempt to obtain the type via JCTree.
        if (TreeUtils.typeOf(tree) != null) {
            AnnotatedTypeMirror result = toAnnotatedType(TreeUtils.typeOf(tree), isDeclaration);
            return result;
        }

        // Attempt to obtain the type via TreePath (slower).
        TreePath path = this.getPath(tree);
        assert path != null
                : "No path or type in tree: " + tree + " [" + tree.getClass().getSimpleName() + "]";

        TypeMirror t = trees.getTypeMirror(path);
        assert validType(t) : "Invalid type " + t + " for tree " + t;

        AnnotatedTypeMirror result = toAnnotatedType(t, isDeclaration);
        return result;
    }

    /**
     * Returns the declaration tree of {@code target} if it is a class or method on the current
     * visitor path, or null otherwise. This is a cheap (path-walking) alternative to {@link
     * Trees#getTree(Element)}, which scans the enclosing class for a member. It is used to obtain
     * the enclosing method/class tree of a queried element during flow analysis, when the visitor
     * path is set to a tree inside that method.
     *
     * @param target a class or method element, compared by reference against the path's symbols
     * @return the declaration tree of {@code target} if found on the current visitor path, else
     *     null
     */
    private @Nullable Tree declarationTreeFromVisitorPath(@FindDistinct @Nullable Element target) {
        if (target == null) {
            return null;
        }
        for (TreePath path = getVisitorTreePath(); path != null; path = path.getParentPath()) {
            Tree leaf = path.getLeaf();
            com.sun.tools.javac.code.Symbol leafSym;
            if (leaf instanceof com.sun.tools.javac.tree.JCTree.JCMethodDecl) {
                leafSym = ((com.sun.tools.javac.tree.JCTree.JCMethodDecl) leaf).sym;
            } else if (leaf instanceof com.sun.tools.javac.tree.JCTree.JCClassDecl) {
                leafSym = ((com.sun.tools.javac.tree.JCTree.JCClassDecl) leaf).sym;
            } else {
                continue;
            }
            if (leafSym == target) {
                return leaf;
            }
        }
        return null;
    }

    /**
     * Gets the declaration tree for the element, if the source is available.
     *
     * <p>TODO: would be nice to move this to InternalUtils/TreeUtils.
     *
     * @param elt an element
     * @return the tree declaration of the element if found
     */
    public final @Nullable Tree declarationFromElement(Element elt) {
        // if root is null, we cannot find any declaration
        if (root == null) {
            return null;
        }
        // The declaration of an element does not depend on the types computed so far, so use the
        // cache even while shouldCache is temporarily false, as in getAnnotatedTypeLhs. Otherwise
        // each such query for a local variable scans the enclosing method again. The cache is null
        // only if -AatfDoNotCache is given, so then useCache is false.
        boolean useCache = elementToTreeCache != null;
        if (useCache && elementToTreeCache.containsKey(elt)) {
            return elementToTreeCache.get(elt);
        }

        // Check for new declarations, outside of the AST.
        if (elt instanceof DetachedVarSymbol) {
            return ((DetachedVarSymbol) elt).getDeclaration();
        }

        // TODO: handle type parameter declarations?
        Tree fromElt;
        // Prevent calling declarationFor on elements we know we don't have the tree for.

        switch (ElementUtils.getKindRecordAsClass(elt)) {
            case CLASS: // Including RECORD
            case ENUM:
            case INTERFACE:
            case ANNOTATION_TYPE:
            case FIELD:
            case ENUM_CONSTANT:
            case METHOD:
            case CONSTRUCTOR:
                fromElt = trees.getTree(elt);
                break;
            case TYPE_PARAMETER:
                // TreeInfo.declarationFor does not match type parameters, so it scans the whole
                // compilation unit only to return null. Skip that scan.
                fromElt = null;
                break;
            default:
                // The remaining kinds with a declaration tree are variables (local variables,
                // parameters, resource and exception parameters), whose declaration is inside the
                // enclosing method/class. Scan only that enclosing subtree rather than the whole
                // compilation unit -- TreeInfo.declarationFor(sym, root) was ~13% of the compile.
                // trees.getTree on the enclosing *method* is cheap (position-based, the path the
                // method case above uses), unlike trees.getTree on a local, which itself scans.
                // Fall back to the whole compilation unit if the enclosing tree is unavailable or
                // does not contain the declaration.
                Element enclosing = elt.getEnclosingElement();
                Tree enclosingTree = null;
                while (enclosing != null && enclosing.getKind() != ElementKind.PACKAGE) {
                    // Prefer the enclosing method/class tree from the current visitor path
                    // (cheap, just walking the path), since trees.getTree on a member scans the
                    // enclosing class for it.
                    enclosingTree = declarationTreeFromVisitorPath(enclosing);
                    if (enclosingTree == null) {
                        enclosingTree = trees.getTree(enclosing);
                    }
                    if (enclosingTree != null) {
                        break;
                    }
                    enclosing = enclosing.getEnclosingElement();
                }
                if (useCache && enclosingTree != null && scannedEnclosingTrees.add(enclosingTree)) {
                    new DeclarationScanner().scan(enclosingTree, null);
                }
                fromElt = useCache ? elementToTreeCache.get(elt) : null;
                if (fromElt == null && enclosingTree != null) {
                    fromElt =
                            com.sun.tools.javac.tree.TreeInfo.declarationFor(
                                    (com.sun.tools.javac.code.Symbol) elt,
                                    (com.sun.tools.javac.tree.JCTree) enclosingTree);
                }
                // Trees#getTree finds no tree for a class that javac has desugared, nor for its
                // members. So there is often no enclosing tree for a parameter of another
                // compilation unit. Do not scan this compilation unit for it.
                if (fromElt == null && mayBeDeclaredInRoot(elt)) {
                    fromElt =
                            com.sun.tools.javac.tree.TreeInfo.declarationFor(
                                    (com.sun.tools.javac.code.Symbol) elt,
                                    (com.sun.tools.javac.tree.JCTree) root);
                }
                break;
        }
        if (useCache) {
            elementToTreeCache.put(elt, fromElt);
        }
        return fromElt;
    }

    /**
     * Returns false if the current compilation unit cannot contain the declaration of an element,
     * because the element is in a class of another compilation unit.
     *
     * @param elt an element
     * @return false if {@code elt} is in a class that the current compilation unit does not declare
     */
    private boolean mayBeDeclaredInRoot(Element elt) {
        TypeElement outermostClass = null;
        for (Element e = elt; e != null; e = e.getEnclosingElement()) {
            if (e instanceof TypeElement) {
                outermostClass = (TypeElement) e;
            }
        }
        if (outermostClass == null) {
            // The element is not in a class, such as a package.
            return true;
        }
        for (Tree typeDecl : root.getTypeDecls()) {
            if (typeDecl instanceof ClassTree
                    && outermostClass.equals(
                            TreeUtils.elementFromDeclaration((ClassTree) typeDecl))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code tree} is within a constructor.
     *
     * @param tree the tree that might be within a constructor
     * @return true if {@code tree} is within a constructor
     */
    protected final boolean isWithinConstructor(Tree tree) {
        MethodTree enclosingMethod = TreePathUtil.enclosingMethod(getPath(tree));
        return enclosingMethod != null && TreeUtils.isConstructor(enclosingMethod);
    }

    /**
     * Sets the path to the tree that an external "visitor" is visiting. The visitor is either a
     * subclass of {@link BaseTypeVisitor} or {@link
     * org.checkerframework.framework.flow.CFAbstractTransfer}.
     *
     * @param visitorTreePath path to the current tree that an external "visitor" is visiting
     */
    public void setVisitorTreePath(@Nullable TreePath visitorTreePath) {
        this.visitorTreePath = visitorTreePath;
    }

    /**
     * Returns the path to the tree that an external "visitor" is visiting. The type factory does
     * not update this value as it computes the types of any tree or element needed compute the type
     * of the tree being visited. Therefore this path may not be the path to the tree whose type is
     * being computed. This method should not be used directly. Use {@link #getPath(Tree)} instead.
     *
     * <p>This method is used to save the previous tree path and to give a hint to {@link
     * #getPath(Tree)} on where to look for a tree rather than searching starting at the root.
     *
     * @return the path to the tree that an external "visitor" is visiting
     */
    public @Nullable TreePath getVisitorTreePath() {
        return visitorTreePath;
    }

    /**
     * Gets the path for the given {@link Tree} under the current root by checking from the
     * visitor's current path, and using {@link Trees#getPath(CompilationUnitTree, Tree)} (which is
     * much slower) only if {@code tree} is not found on the current path.
     *
     * <p>Note that the given Tree has to be within the current compilation unit, otherwise null
     * will be returned.
     *
     * <p>Within a subclass of BaseTypeVisitor, use {@code getCurrentPath()} rather than this
     * method.
     *
     * @param tree the {@link Tree} to get the path for
     * @return the path for {@code tree} under the current root. Returns null if {@code tree} is not
     *     within the current compilation unit.
     */
    public final @Nullable TreePath getPath(@FindDistinct Tree tree) {
        assert root != null
                : "AnnotatedTypeFactory.getPath("
                        + tree.getKind()
                        + "): root needs to be set when used on trees; factory: "
                        + this.getClass().getSimpleName();

        if (tree == null) {
            return null;
        }

        TreePath cached = treePathCache.getCachedPath(tree);
        if (cached != null) {
            return cached;
        }
        if (treePathCache.isCached(tree)) {
            // tree was previously searched for and not found in the compilation unit.
            return null;
        }

        TreePath currentPath = visitorTreePath;
        if (currentPath == null) {
            return treePathCache.getPath(root, tree);
        }

        // This method uses multiple heuristics to avoid calling
        // TreePath.getPath()

        // If the current path you are visiting is for this tree we are done
        if (currentPath.getLeaf() == tree) {
            treePathCache.addPath(tree, currentPath);
            return currentPath;
        }

        // When running on Daikon, we noticed that a lot of calls happened
        // within a small subtree containing the tree we are currently visiting

        // When testing on Daikon, two steps resulted in the best performance
        if (currentPath.getParentPath() != null) {
            currentPath = currentPath.getParentPath();
            treePathCache.addPath(currentPath.getLeaf(), currentPath);
            if (currentPath.getLeaf() == tree) {
                return currentPath;
            }
            if (currentPath.getParentPath() != null) {
                currentPath = currentPath.getParentPath();
                treePathCache.addPath(currentPath.getLeaf(), currentPath);
                if (currentPath.getLeaf() == tree) {
                    return currentPath;
                }
            }
        }

        // Climb the current path till we see that tree.
        // Works when getPath called on the enclosing method, enclosing class.
        // Doing this before starting an AST scan avoids traversing the compilation unit for
        // ancestors.
        TreePath current = currentPath;
        while (current != null) {
            treePathCache.addPath(current.getLeaf(), current);
            if (current.getLeaf() == tree) {
                return current;
            }
            current = current.getParentPath();
        }

        // The target is not on the visitor path. Search from the visitor path's leaf outward
        // (getPath(TreePath, Tree) expands leaf-first, then to ancestors, then the whole unit), so
        // a target nested under the visited tree -- the common case -- is found locally instead of
        // rescanning the whole compilation unit. Using the original visitorTreePath (not a
        // climbed-up ancestor) keeps that start point as tight as possible.
        return treePathCache.getPath(visitorTreePath, tree);
    }

    /**
     * Set the tree path for the given artificial tree.
     *
     * <p>See {@code
     * org.checkerframework.framework.flow.CFCFGBuilder.CFCFGTranslationPhaseOne.handleArtificialTree(Tree)}.
     *
     * @param tree the artificial {@link Tree} to set the path for
     * @param path the {@link TreePath} for the artificial tree
     */
    public final void setPathForArtificialTree(Tree tree, TreePath path) {
        treePathCache.addArtificialPath(tree, path);
    }

    /**
     * Assert that the type is a type of valid type mirror, i.e. not an ERROR or OTHER type.
     *
     * @param type an annotated type
     * @return true if the type is a valid annotated type, false otherwise
     */
    /*package-private*/ static final boolean validAnnotatedType(AnnotatedTypeMirror type) {
        if (type == null) {
            return false;
        }
        return validType(type.getUnderlyingType());
    }

    /**
     * Used for asserting that a type is valid for converting to an annotated type.
     *
     * @return true if {@code type} can be converted to an annotated type, false otherwise
     */
    private static boolean validType(TypeMirror type) {
        if (type == null) {
            return false;
        }
        switch (type.getKind()) {
            case ERROR:
            case OTHER:
            case PACKAGE:
                return false;
            default:
                return true;
        }
    }

    /**
     * Parses all annotation files in the following order:
     *
     * <ol>
     *   <li>Stub files, see {@link AnnotationFileElementTypes#parseStubFiles()};
     *   <li>Ajava files, see {@link AnnotationFileElementTypes#parseAjavaFiles()}.
     * </ol>
     *
     * <p>If a type is annotated with a qualifier from the same hierarchy in more than one stub
     * file, the qualifier in the last stub file is applied.
     *
     * <p>The annotations are stored by side-effecting {@link #stubTypes} and {@link #ajavaTypes}.
     */
    protected void parseAnnotationFiles() {
        stubTypes.parseStubFiles();
        ajavaTypes.parseAjavaFiles();
    }

    /**
     * Returns true if any annotation file (stub or ajava) is currently being parsed.
     *
     * <p>While an annotation file is being parsed, calls into the type factory can return
     * incomplete results, so caches that store such results must not be populated. This method
     * centralizes the check that guards those caches.
     *
     * @return true if a stub or ajava file is currently being parsed
     */
    public boolean isParsingAnnotationFile() {
        return stubTypes.isParsing()
                || ajavaTypes.isParsing()
                || (currentFileAjavaTypes != null && currentFileAjavaTypes.isParsing());
    }

    /**
     * Returns all of the declaration annotations whose name equals the passed annotation class (or
     * is an alias for it) including annotations:
     *
     * <ul>
     *   <li>on the element
     *   <li>written in stubfiles
     *   <li>inherited from overridden methods, (see {@link InheritedAnnotation})
     *   <li>inherited from superclasses or super interfaces (see {@link Inherited})
     * </ul>
     *
     * @see #getDeclAnnotationNoAliases
     * @param elt the element to retrieve the declaration annotation from
     * @param annoClass annotation class
     * @return the annotation mirror for annoClass
     */
    @Override
    public final AnnotationMirror getDeclAnnotation(
            Element elt, Class<? extends Annotation> annoClass) {
        AnnotationMirror result = getDeclAnnotation(elt, annoClass, true);
        return result;
    }

    /**
     * Returns the annotation mirror used to annotate this element, whose name equals the passed
     * annotation class. Looks in the same places specified by {@link #getDeclAnnotation(Element,
     * Class)}. Returns null if none exists. Does not check for aliases of the annotation class.
     *
     * <p>Call this method from a checker that needs to alias annotations for one purpose and not
     * for another. For example, in the Lock Checker, {@code @LockingFree} and
     * {@code @ReleasesNoLocks} are both aliases of {@code @SideEffectFree} since they are all
     * considered side-effect-free with regard to the set of locks held before and after the method
     * call. However, a {@code synchronized} block is permitted inside a {@code @ReleasesNoLocks}
     * method but not inside a {@code @LockingFree} or {@code @SideEffectFree} method.
     *
     * @see #getDeclAnnotation
     * @param elt the element to retrieve the declaration annotation from
     * @param annoClass annotation class
     * @return the annotation mirror for annoClass
     */
    public final @Nullable AnnotationMirror getDeclAnnotationNoAliases(
            Element elt, Class<? extends Annotation> annoClass) {
        return getDeclAnnotation(elt, annoClass, false);
    }

    /**
     * Returns true if the element appears in a stub file (Currently only works for methods,
     * constructors, and fields).
     */
    public boolean isFromStubFile(Element element) {
        return this.getDeclAnnotation(element, FromStubFile.class) != null;
    }

    /**
     * Returns true if the element is from bytecode -- that is, it is not being compiled -- and did
     * not appear in a stub file.
     *
     * <p>"Not being compiled" is decided by where the element is declared ({@link
     * ElementUtils#isElementFromSourceCode}), not by whether a classfile happens to exist for it
     * ({@link ElementUtils#isElementFromByteCode}, which is true even when the element is also
     * being compiled from source), and not by whether a tree happens to be available for it ({@link
     * #declarationFromElement}, which returns null for a source element too: whenever {@code root}
     * is unset, and for a member javac synthesizes and has no tree for, such as a record's
     * canonical constructor and its accessors).
     *
     * @param element an element
     * @return true if the element is from bytecode and did not appear in a stub file
     */
    public boolean isFromByteCode(Element element) {
        Boolean cached = isFromByteCodeCache.get(element);
        if (cached != null) {
            return cached;
        }
        boolean result = !isFromStubFile(element) && !ElementUtils.isElementFromSourceCode(element);
        // Do not cache a result computed while an annotation file is being parsed: isFromStubFile
        // depends on the element's @FromStubFile declaration annotation, which cacheDeclAnnos
        // (backing getDeclAnnotations) itself does not cache while parsing, for the same reason --
        // a fake override or other reentrant lookup can query this element before its own
        // declaring class's stub info has been fully attached. See getDeclAnnotations's identical
        // guard and GenericAnnotatedTypeFactory#parsePhasePrimaryDefaultsCache's Javadoc ("Standard
        // factory caches are disabled during parsing to prevent caching partially loaded stub
        // annotations").
        if (!isParsingAnnotationFile()) {
            isFromByteCodeCache.put(element, result);
        }
        return result;
    }

    /**
     * Returns true if redundancy between a stub file and bytecode should be reported.
     *
     * <p>For most type systems the default behavior of returning true is correct. For subcheckers,
     * redundancy in one of the type hierarchies can be ok. Such implementations should return
     * false.
     *
     * @return true if to warn about redundancy between a stub file and bytecode
     */
    public boolean shouldWarnIfStubRedundantWithBytecode() {
        return true;
    }

    /**
     * Returns the actual annotation mirror used to annotate this element, whose name equals the
     * passed annotation class (or is an alias for it). Looks in the same places specified by {@link
     * #getDeclAnnotation(Element, Class)}. Returns null if none exists. May return the canonical
     * annotation that annotationName is an alias for.
     *
     * <p>This is the private implementation of the same-named, public method.
     *
     * <p>An option is provided to not check for aliases of annotations. For example, an annotated
     * type factory may use aliasing for a pair of annotations for convenience while needing in some
     * cases to determine a strict ordering between them, such as when determining whether the
     * annotations on an overrider method are more specific than the annotations of an overridden
     * method.
     *
     * @param elt the element to retrieve the annotation from
     * @param annoClass the class of the annotation to retrieve
     * @param checkAliases if true, the metnhod may return an annotation mirror for an alias of the
     *     requested annotation class name
     * @return the annotation mirror for the requested annotation, or null if not found
     */
    private @Nullable AnnotationMirror getDeclAnnotation(
            Element elt, Class<? extends Annotation> annoClass, boolean checkAliases) {
        @CanonicalName String name;
        if (shouldCache) {
            @SuppressWarnings("nullness") // assume getCanonicalName returns non-null
            @CanonicalName String cached =
                    annotationClassNames.computeIfAbsent(annoClass, Class::getCanonicalName);
            name = cached;
        } else {
            name = annoClass.getCanonicalName();
        }
        return getDeclAnnotation(elt, name, checkAliases);
    }

    /**
     * Returns the actual annotation mirror used to annotate this element, whose name equals the
     * passed canonical annotation name (or is an alias for it). Returns null if none exists. May
     * return the canonical annotation that annotationName is an alias for.
     *
     * <p>An option is provided not to check for aliases of annotations. For example, an annotated
     * type factory may use aliasing for a pair of annotations for convenience while needing in some
     * cases to determine a strict ordering between them, such as when determining whether the
     * annotations on an overrider method are more specific than the annotations of an overridden
     * method.
     *
     * @param elt the element to retrieve the annotation from
     * @param annoName the canonical annotation name to retrieve
     * @param checkAliases whether to return an annotation mirror for an alias of the requested
     *     annotation class name
     * @return the annotation mirror for the requested annotation, or null if not found
     */
    private AnnotationMirror getDeclAnnotation(
            Element elt, @FullyQualifiedName String annoName, boolean checkAliases) {
        AnnotationMirrorSet declAnnos = getDeclAnnotations(elt);

        // Iterate by index rather than via an Iterator: getDeclAnnotation is a hot path and was a
        // notable AnnotationMirrorSet iterator-allocation site in JFR traces.
        for (int i = 0, n = declAnnos.size(); i < n; ++i) {
            AnnotationMirror am = declAnnos.get(i);
            if (AnnotationUtils.areSameByName(am, annoName)) {
                return am;
            }
        }
        if (!checkAliases) {
            return null;
        }
        // Look through aliases.
        Map<@FullyQualifiedName String, AnnotationMirror> aliases = declAliases.get(annoName);
        if (aliases == null) {
            return null;
        }
        for (int i = 0, n = declAnnos.size(); i < n; ++i) {
            AnnotationMirror am = declAnnos.get(i);
            AnnotationMirror match = aliases.get(AnnotationUtils.annotationName(am));
            if (match != null) {
                return match;
            }
        }

        // Not found.
        return null;
    }

    /**
     * Returns all of the declaration annotations on this element including annotations:
     *
     * <ul>
     *   <li>on the element
     *   <li>written in stubfiles
     *   <li>inherited from overridden methods, (see {@link InheritedAnnotation})
     *   <li>inherited from superclasses or super interfaces (see {@link Inherited})
     * </ul>
     *
     * <p>This method returns the actual annotations not their aliases. {@link
     * #getDeclAnnotation(Element, Class)} returns aliases.
     *
     * @param elt the element for which to determine annotations
     * @return all of the declaration annotations on this element, written in stub files, or
     *     inherited
     */
    public AnnotationMirrorSet getDeclAnnotations(Element elt) {
        AnnotationMirrorSet cachedValue = cacheDeclAnnos.get(elt);
        if (cachedValue != null) {
            // Found in cache, return result.
            return cachedValue;
        }

        AnnotationMirrorSet results = new AnnotationMirrorSet();
        // Retrieving the annotations from the element.
        // This includes annotations inherited from superclasses, but not superinterfaces or
        // overridden methods.
        List<? extends AnnotationMirror> fromEle;
        try {
            fromEle = elements.getAllAnnotationMirrors(elt);
        } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
            // The failed completion left the unreadable class's symbol erroneous, so the second
            // walk stops where the first one threw and returns what every readable superclass
            // contributed.
            try {
                fromEle = elements.getAllAnnotationMirrors(elt);
            } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf2) {
                fromEle = elt.getAnnotationMirrors();
            }
            reportCompletionFailure(elt, cf);
        }
        for (AnnotationMirror annotation : fromEle) {
            try {
                results.add(annotation);
            } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
                // If a CompletionFailure occurs, issue a warning.
                checker.reportWarning(
                        annotation.getAnnotationType().asElement(),
                        "annotation.not.completed",
                        ElementUtils.getQualifiedName(elt),
                        annotation);
            }
        }

        // Add annotations from annotation files.
        if (mergeStubsWithSource || !ElementUtils.isElementFromSourceCode(elt)) {
            results.addAll(stubTypes.getDeclAnnotations(elt));
        }
        results.addAll(ajavaTypes.getDeclAnnotations(elt));
        if (currentFileAjavaTypes != null) {
            results.addAll(currentFileAjavaTypes.getDeclAnnotations(elt));
        }

        if (elt.getKind() == ElementKind.METHOD) {
            // Retrieve the annotations from the overridden method's element.
            inheritOverriddenDeclAnnos((ExecutableElement) elt, results);
        } else if (ElementUtils.isTypeDeclaration(elt)) {
            inheritOverriddenDeclAnnosFromTypeDecl(elt.asType(), results);
        }

        // Add the element and its annotations to the cache.
        if (!isParsingAnnotationFile()) {
            cacheDeclAnnos.put(elt, results);
        }
        return results;
    }

    /**
     * Issues a warning that a class file that was needed to compute {@code elt}'s declaration
     * annotations could not be read.
     *
     * @param elt the element whose declaration annotations are incomplete
     * @param completionFailure the failure to read a class file
     */
    private void reportCompletionFailure(
            Element elt, com.sun.tools.javac.code.Symbol.CompletionFailure completionFailure) {
        String eltName = ElementUtils.getQualifiedName(elt);
        try {
            checker.reportWarning(
                    elt, "class.not.completed", eltName, completionFailure.getMessage());
        } catch (com.sun.tools.javac.code.Symbol.CompletionFailure nested) {
            // Deciding whether the warning is suppressed reads the annotations of `elt` and of its
            // enclosing elements, which can fail to read a class file too.
            checker.message(
                    Diagnostic.Kind.WARNING,
                    // Keep this in sync with the class.not.completed message in
                    // messages.properties.
                    "Cannot read a class file that is needed by %s: %s. "
                            + "Make sure your classpath is set correctly.",
                    eltName,
                    completionFailure.getMessage());
        }
    }

    /**
     * Adds into {@code results} the inherited declaration annotations found in all elements of the
     * super types of {@code typeMirror}. (Both superclasses and superinterfaces.)
     *
     * @param typeMirror type
     * @param results the set of AnnotationMirrors to which this method adds declarations
     *     annotations
     */
    private void inheritOverriddenDeclAnnosFromTypeDecl(
            TypeMirror typeMirror, AnnotationMirrorSet results) {
        List<? extends TypeMirror> superTypes = types.directSupertypes(typeMirror);
        for (TypeMirror superType : superTypes) {
            TypeElement elt = TypesUtils.getTypeElement(superType);
            if (elt == null) {
                continue;
            }
            AnnotationMirrorSet superAnnos = getDeclAnnotations(elt);
            for (AnnotationMirror annotation : superAnnos) {
                List<? extends AnnotationMirror> annotationsOnAnnotation;
                try {
                    annotationsOnAnnotation =
                            annotation.getAnnotationType().asElement().getAnnotationMirrors();
                } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
                    // Fix for Issue 348: If a CompletionFailure occurs, issue a warning.
                    checker.reportWarning(
                            annotation.getAnnotationType().asElement(),
                            "annotation.not.completed",
                            ElementUtils.getQualifiedName(elt),
                            annotation);
                    continue;
                }
                if (containsSameByClass(annotationsOnAnnotation, Inherited.class)
                        || AnnotationUtils.containsSameByName(inheritedAnnotations, annotation)) {
                    addOrMerge(results, annotation);
                }
            }
        }
    }

    /**
     * Adds into {@code results} the declaration annotations found in all elements that the method
     * element {@code elt} overrides.
     *
     * @param elt method element
     * @param results {@code elt} local declaration annotations. The ones found in stub files and in
     *     the element itself.
     */
    private void inheritOverriddenDeclAnnos(ExecutableElement elt, AnnotationMirrorSet results) {
        // Do not use AnnotatedTypes#overriddenMethods: the annotated type of a source class can be
        // computed only when the current compilation unit is set, but a CFG that several checkers
        // share is built, using the declaration annotations, before it is set for all of them.
        TypeElement enclosingType = (TypeElement) elt.getEnclosingElement();
        List<ExecutableElement> overriddenMethods = new ArrayList<>(2);
        for (TypeElement superType : ElementUtils.getSuperTypes(enclosingType, elements)) {
            for (ExecutableElement superElt :
                    ElementFilter.methodsIn(
                            ElementUtils.getEnclosedElementsByName(
                                    superType, elt.getSimpleName()))) {
                if (elements.overrides(elt, superElt, superType)) {
                    overriddenMethods.add(superElt);
                    break;
                }
            }
        }
        while (!overriddenMethods.isEmpty()) {
            ExecutableElement superElt = removeMostSpecific(overriddenMethods);
            inheritDeclAnnosFromOverridden(elt, superElt, results);
        }
    }

    /**
     * Removes and returns the first method in a list, or, if a subtype of its class declares
     * another method in the list, that method. So a method is returned only after all methods in
     * subtypes of its class, and the order is otherwise unchanged.
     *
     * @param methods a non-empty list of methods that are declared in different types; is
     *     side-effected by this method
     * @return the removed method
     */
    private ExecutableElement removeMostSpecific(List<ExecutableElement> methods) {
        int result = 0;
        // A skipped method is not declared in a subtype of the class of `result`, so it is not
        // declared in a subtype of any later `result` either, and one pass is enough.
        for (int i = 1; i < methods.size(); i++) {
            if (isDeclaredInSubtype(methods.get(i), methods.get(result))) {
                result = i;
            }
        }
        return methods.remove(result);
    }

    /**
     * Returns true if a method is declared in a subtype of the type that declares another method.
     *
     * @param method1 a method
     * @param method2 a method
     * @return true if {@code method1} is declared in a subtype of the type that declares {@code
     *     method2}
     */
    private boolean isDeclaredInSubtype(ExecutableElement method1, ExecutableElement method2) {
        return types.isSubtype(
                types.erasure(method1.getEnclosingElement().asType()),
                types.erasure(method2.getEnclosingElement().asType()));
    }

    /**
     * Adds into {@code results} the declaration annotations that a method inherits from a method
     * that it overrides.
     *
     * @param elt method element
     * @param superElt a method that {@code elt} overrides
     * @param results the declaration annotations of {@code elt}
     */
    private void inheritDeclAnnosFromOverridden(
            ExecutableElement elt, ExecutableElement superElt, AnnotationMirrorSet results) {
        for (AnnotationMirror annotation : getDeclAnnotations(superElt)) {
            List<? extends AnnotationMirror> annotationsOnAnnotation;
            try {
                annotationsOnAnnotation =
                        annotation.getAnnotationType().asElement().getAnnotationMirrors();
            } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
                // Fix for Issue 348: If a CompletionFailure occurs, issue a warning.
                checker.reportWarning(
                        annotation.getAnnotationType().asElement(),
                        "annotation.not.completed",
                        ElementUtils.getQualifiedName(elt),
                        annotation);
                continue;
            }
            if (containsSameByClass(annotationsOnAnnotation, InheritedAnnotation.class)
                    || AnnotationUtils.containsSameByName(inheritedAnnotations, annotation)) {
                addOrMerge(results, annotation);
            }
        }
    }

    /**
     * Adds a declaration annotation to a set, unless the set contains one with the same name.
     *
     * @param results the set to add to
     * @param annotation the annotation to add
     */
    private void addOrMerge(AnnotationMirrorSet results, AnnotationMirror annotation) {
        if (AnnotationUtils.containsSameByName(results, annotation)) {
            /*
             * TODO: feature request: figure out a way to merge multiple annotations
             * of the same kind. For some annotations this might mean merging some
             * arrays, for others it might mean converting a single annotation into a
             * container annotation. We should define a protected method for subclasses
             * to adapt the behavior.
             * For now, do nothing and just take the first, most concrete, annotation.
            AnnotationMirror prev = null;
            for (AnnotationMirror an : results) {
                if (AnnotationUtils.areSameByName(an, annotation)) {
                    prev = an;
                    break;
                }
            }
            results.remove(prev);
            AnnotationMirror merged = ...;
            results.add(merged);
            */
        } else {
            results.add(annotation);
        }
    }

    /**
     * Returns a list of all declaration annotations used to annotate the element, which have a
     * meta-annotation (i.e., an annotation on that annotation) with class {@code
     * metaAnnotationClass}.
     *
     * @param element the element for which to determine annotations
     * @param metaAnnotationClass the class of the meta-annotation that needs to be present
     * @return a list of pairs {@code (anno, metaAnno)} where {@code anno} is the annotation mirror
     *     at {@code element}, and {@code metaAnno} is the annotation mirror (of type {@code
     *     metaAnnotationClass}) used to meta-annotate the declaration of {@code anno}
     */
    public List<Pair<AnnotationMirror, AnnotationMirror>> getDeclAnnotationWithMetaAnnotation(
            Element element, Class<? extends Annotation> metaAnnotationClass) {
        List<Pair<AnnotationMirror, AnnotationMirror>> result = new ArrayList<>();
        AnnotationMirrorSet annotationMirrors = getDeclAnnotations(element);

        for (AnnotationMirror candidate : annotationMirrors) {
            List<? extends AnnotationMirror> metaAnnotationsOnAnnotation;
            try {
                metaAnnotationsOnAnnotation =
                        candidate.getAnnotationType().asElement().getAnnotationMirrors();
            } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
                // Fix for Issue 309: If a CompletionFailure occurs, issue a warning.
                // I didn't find a nicer alternative to check whether the Symbol can be completed.
                // The completer field of a Symbol might be non-null also in successful cases.
                // Issue a warning (exception only happens once) and continue.
                checker.reportWarning(
                        candidate.getAnnotationType().asElement(),
                        "annotation.not.completed",
                        ElementUtils.getQualifiedName(element),
                        candidate);
                continue;
            }
            // First call copier, if exception, continue normal modula laws.
            for (AnnotationMirror ma : metaAnnotationsOnAnnotation) {
                if (areSameByClass(ma, metaAnnotationClass)) {
                    // This candidate has the right kind of meta-annotation.
                    // It might be a real contract, or a list of contracts.
                    if (isListForRepeatedAnnotation(candidate)) {
                        @SuppressWarnings("deprecation") // concrete annotation class is not known
                        List<AnnotationMirror> wrappedCandidates =
                                AnnotationUtils.getElementValueArray(
                                        candidate, "value", AnnotationMirror.class, false);
                        for (AnnotationMirror wrappedCandidate : wrappedCandidates) {
                            result.add(Pair.of(wrappedCandidate, ma));
                        }
                    } else {
                        result.add(Pair.of(candidate, ma));
                    }
                }
            }
        }
        return result;
    }

    /** Cache for {@link #isListForRepeatedAnnotation}. */
    private final Map<DeclaredType, Boolean> isListForRepeatedAnnotationCache = new HashMap<>();

    /**
     * Returns true if the given annotation is a wrapper for multiple repeated annotations.
     *
     * @param a an annotation that might be a wrapper
     * @return true if the argument is a wrapper for multiple repeated annotations
     */
    private boolean isListForRepeatedAnnotation(AnnotationMirror a) {
        DeclaredType annotationType = a.getAnnotationType();
        Boolean resultObject = isListForRepeatedAnnotationCache.get(annotationType);
        if (resultObject != null) {
            return resultObject;
        }
        boolean result = isListForRepeatedAnnotationImplementation(annotationType);
        isListForRepeatedAnnotationCache.put(annotationType, result);
        return result;
    }

    /**
     * Returns true if the annotation is a wrapper for multiple repeated annotations.
     *
     * @param annotationType the declaration of the annotation to test
     * @return true if the annotation is a wrapper for multiple repeated annotations
     */
    private boolean isListForRepeatedAnnotationImplementation(DeclaredType annotationType) {
        TypeMirror enclosingType = annotationType.getEnclosingType();
        if (enclosingType == null) {
            return false;
        }
        if (!annotationType.asElement().getSimpleName().contentEquals("List")) {
            return false;
        }
        List<? extends Element> annoElements = annotationType.asElement().getEnclosedElements();
        if (annoElements.size() != 1) {
            return false;
        }
        // TODO: should check that the type of the single element is: "array of enclosingType".
        return true;
    }

    /**
     * Returns a list of all annotations used to annotate this element, which have a meta-annotation
     * (i.e., an annotation on that annotation) with class {@code metaAnnotationClass}.
     *
     * @param element the element at which to look for annotations
     * @param metaAnnotationClass the class of the meta-annotation that needs to be present
     * @return a list of pairs {@code (anno, metaAnno)} where {@code anno} is the annotation mirror
     *     at {@code element}, and {@code metaAnno} is the annotation mirror used to annotate {@code
     *     anno}.
     */
    public List<Pair<AnnotationMirror, AnnotationMirror>> getAnnotationWithMetaAnnotation(
            Element element, Class<? extends Annotation> metaAnnotationClass) {
        AnnotationMirrorSet annotationMirrors = new AnnotationMirrorSet();
        // Consider real annotations.
        annotationMirrors.addAll(getAnnotatedType(element).getAnnotationsField());
        // Consider declaration annotations
        annotationMirrors.addAll(getDeclAnnotations(element));

        List<Pair<AnnotationMirror, AnnotationMirror>> result = new ArrayList<>();

        // Go through all annotations found.
        for (AnnotationMirror annotation : annotationMirrors) {
            List<? extends AnnotationMirror> annotationsOnAnnotation =
                    annotation.getAnnotationType().asElement().getAnnotationMirrors();
            for (AnnotationMirror a : annotationsOnAnnotation) {
                if (areSameByClass(a, metaAnnotationClass)) {
                    result.add(Pair.of(annotation, a));
                }
            }
        }
        return result;
    }

    /**
     * Returns true if the {@code annotatedTypeMirror} has a qualifier parameter.
     *
     * @param annotatedTypeMirror the type to check
     * @param top the top of the hierarchy to check
     * @return true if the type has a qualifier parameter
     */
    public boolean hasQualifierParameterInHierarchy(
            AnnotatedTypeMirror annotatedTypeMirror, AnnotationMirror top) {
        return AnnotationUtils.containsSame(
                getQualifierParameterHierarchies(annotatedTypeMirror), top);
    }

    /**
     * Returns true if the {@code element} has a qualifier parameter.
     *
     * @param element element to check
     * @param top the top of the hierarchy to check
     * @return true if the type has a qualifier parameter
     */
    public boolean hasQualifierParameterInHierarchy(
            @Nullable Element element, AnnotationMirror top) {
        if (element == null) {
            return false;
        }
        return AnnotationUtils.containsSame(getQualifierParameterHierarchies(element), top);
    }

    /**
     * Returns true if the {@code HasQualifierParameter} annotation was explicitly written on {@code
     * element} for the hierarchy given by {@code top}.
     *
     * @param element the Element to check
     * @param top the top qualifier for the hierarchy to check
     * @return true if the class given by {@code element} has been explicitly annotated with {@code
     *     HasQualifierParameter} for the given hierarchy
     */
    public boolean hasExplicitQualifierParameterInHierarchy(Element element, AnnotationMirror top) {
        return AnnotationUtils.containsSame(
                getSupportedAnnotationsInElementAnnotation(
                        element, HasQualifierParameter.class, hasQualifierParameterValueElement),
                top);
    }

    /**
     * Returns true if the {@code NoQualifierParameter} annotation was explicitly written on {@code
     * element} for the hierarchy given by {@code top}.
     *
     * @param element the Element to check
     * @param top the top qualifier for the hierarchy to check
     * @return true if the class given by {@code element} has been explicitly annotated with {@code
     *     NoQualifierParameter} for the given hierarchy
     */
    public boolean hasExplicitNoQualifierParameterInHierarchy(
            Element element, AnnotationMirror top) {
        return AnnotationUtils.containsSame(
                getSupportedAnnotationsInElementAnnotation(
                        element, NoQualifierParameter.class, noQualifierParameterValueElement),
                top);
    }

    /**
     * Returns the set of top annotations representing all the hierarchies for which this type has a
     * qualifier parameter.
     *
     * @param annotatedType the type to check
     * @return the set of top annotations representing all the hierarchies for which this type has a
     *     qualifier parameter
     */
    public AnnotationMirrorSet getQualifierParameterHierarchies(AnnotatedTypeMirror annotatedType) {
        while (annotatedType.getKind() == TypeKind.TYPEVAR
                || annotatedType.getKind() == TypeKind.WILDCARD) {
            if (annotatedType.getKind() == TypeKind.TYPEVAR) {
                annotatedType = ((AnnotatedTypeVariable) annotatedType).getUpperBound();
            } else if (annotatedType.getKind() == TypeKind.WILDCARD) {
                annotatedType = ((AnnotatedWildcardType) annotatedType).getSuperBound();
            }
        }

        if (annotatedType.getKind() != TypeKind.DECLARED) {
            return AnnotationMirrorSet.emptySet();
        }

        AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) annotatedType;
        Element element = declaredType.getUnderlyingType().asElement();
        if (element == null) {
            return AnnotationMirrorSet.emptySet();
        }
        return getQualifierParameterHierarchies(element);
    }

    /**
     * Returns the set of top annotations representing all the hierarchies for which this element
     * has a qualifier parameter.
     *
     * @param element the Element to check
     * @return the set of top annotations representing all the hierarchies for which this element
     *     has a qualifier parameter
     */
    public AnnotationMirrorSet getQualifierParameterHierarchies(Element element) {
        if (!ElementUtils.isTypeDeclaration(element)) {
            return AnnotationMirrorSet.emptySet();
        }

        AnnotationMirrorSet found = new AnnotationMirrorSet();
        found.addAll(
                getSupportedAnnotationsInElementAnnotation(
                        element, HasQualifierParameter.class, hasQualifierParameterValueElement));
        AnnotationMirrorSet hasQualifierParameterTops = new AnnotationMirrorSet();
        PackageElement packageElement = ElementUtils.enclosingPackage(element);
        // Traverse all packages containing this element.  The element's own package always
        // applies; an enclosing package applies only if its annotation applies to subpackages.
        boolean isOwnPackage = true;
        while (packageElement != null) {
            AnnotationMirror hasQualifierParameter =
                    getDeclAnnotation(packageElement, HasQualifierParameter.class);
            if (hasQualifierParameter != null
                    && (isOwnPackage
                            || AnnotationUtils.appliesToSubpackages(
                                    hasQualifierParameter,
                                    hasQualifierParameterApplyToSubpackagesElement))) {
                hasQualifierParameterTops.addAll(
                        getSupportedAnnotationsInAnnotation(
                                hasQualifierParameter, hasQualifierParameterValueElement));
            }
            packageElement = ElementUtils.parentPackage(packageElement, elements);
            isOwnPackage = false;
        }

        AnnotationMirrorSet noQualifierParamClasses =
                getSupportedAnnotationsInElementAnnotation(
                        element, NoQualifierParameter.class, noQualifierParameterValueElement);
        for (AnnotationMirror anno : hasQualifierParameterTops) {
            if (!AnnotationUtils.containsSame(noQualifierParamClasses, anno)) {
                found.add(anno);
            }
        }

        return found;
    }

    /**
     * Returns a set of supported annotation mirrors corresponding to the annotation classes listed
     * in the value element of an annotation with class {@code annoClass} on {@code element}.
     *
     * @param element the Element to check
     * @param annoClass the class for an annotation that's written on elements, whose value element
     *     is a list of annotation classes. It is always HasQualifierParameter or
     *     NoQualifierParameter
     * @param valueElement the {@code value} field/element of an annotation with class {@code
     *     annoClass}
     * @return the set of supported annotations with classes listed in the value element of an
     *     annotation with class {@code annoClass} on the {@code element}. Returns an empty set if
     *     {@code annoClass} is not written on {@code element} or {@code element} is null.
     */
    private AnnotationMirrorSet getSupportedAnnotationsInElementAnnotation(
            @Nullable Element element,
            Class<? extends Annotation> annoClass,
            ExecutableElement valueElement) {
        if (element == null) {
            return AnnotationMirrorSet.emptySet();
        }
        // TODO: caching
        AnnotationMirror annotation = getDeclAnnotation(element, annoClass);
        if (annotation == null) {
            return AnnotationMirrorSet.emptySet();
        }
        return getSupportedAnnotationsInAnnotation(annotation, valueElement);
    }

    /**
     * Returns the supported annotation mirrors named by {@code valueElement} of {@code annotation}.
     * The same as {@link #getSupportedAnnotationsInElementAnnotation}, for a caller that already
     * holds the annotation.
     *
     * @param annotation an annotation whose {@code valueElement} names annotation classes
     * @param valueElement the element of {@code annotation} whose value is a list of classes
     * @return the supported annotations named by {@code valueElement}
     */
    private AnnotationMirrorSet getSupportedAnnotationsInAnnotation(
            AnnotationMirror annotation, ExecutableElement valueElement) {
        AnnotationMirrorSet found = new AnnotationMirrorSet();
        List<@CanonicalName Name> qualClasses =
                AnnotationUtils.getElementValueClassNames(annotation, valueElement);
        for (Name qual : qualClasses) {
            AnnotationMirror annotationMirror = AnnotationBuilder.fromName(elements, qual);
            if (isSupportedQualifier(annotationMirror)) {
                found.add(annotationMirror);
            }
        }
        return found;
    }

    /**
     * A scanner that replaces annotations in one type with annotations from another. Used by {@link
     * #replaceAnnotations(AnnotatedTypeMirror, AnnotatedTypeMirror)} and {@link
     * #replaceAnnotations(AnnotatedTypeMirror, AnnotatedTypeMirror, AnnotationMirror)}.
     */
    private final AnnotatedTypeReplacer annotatedTypeReplacer = new AnnotatedTypeReplacer();

    /**
     * Replaces or adds all annotations from {@code from} to {@code to}. Annotations from {@code
     * from} will be used everywhere they exist, but annotations in {@code to} will be kept anywhere
     * that {@code from} is unannotated.
     *
     * @param from the annotated type mirror from which to take new annotations
     * @param to the annotated type mirror to which the annotations will be added
     */
    public void replaceAnnotations(AnnotatedTypeMirror from, AnnotatedTypeMirror to) {
        annotatedTypeReplacer.visit(from, to);
    }

    /**
     * Replaces or adds annotations in {@code top}'s hierarchy from {@code from} to {@code to}.
     * Annotations from {@code from} will be used everywhere they exist, but annotations in {@code
     * to} will be kept anywhere that {@code from} is unannotated.
     *
     * @param from the annotated type mirror from which to take new annotations
     * @param to the annotated type mirror to which the annotations will be added
     * @param top the top type of the hierarchy whose annotations will be added
     */
    public void replaceAnnotations(
            AnnotatedTypeMirror from, AnnotatedTypeMirror to, AnnotationMirror top) {
        annotatedTypeReplacer.setTop(top);
        annotatedTypeReplacer.visit(from, to);
        annotatedTypeReplacer.setTop(null);
    }

    /** The implementation of the visitor for #containsCapturedTypes. */
    private final SimpleAnnotatedTypeScanner<Boolean, Void> containsCapturedTypes =
            new SimpleAnnotatedTypeScanner<>(
                    (type, p) -> TypesUtils.isCapturedTypeVariable(type.getUnderlyingType()),
                    Boolean::logicalOr,
                    false);

    /**
     * Returns true if {@code type} contains any captured type variables.
     *
     * @param type type to check
     * @return true if {@code type} contains any captured type variables
     */
    public boolean containsCapturedTypes(AnnotatedTypeMirror type) {
        return containsCapturedTypes.visit(type);
    }

    /**
     * Returns the function type that this member reference targets.
     *
     * <p>The function type is the type of the single method declared in the functional interface
     * adapted as if it were invoked using the functional interface as the receiver expression.
     *
     * <p>The target type of a member reference is the type to which it is assigned or casted.
     *
     * @param tree member reference tree
     * @return the function type that this method reference targets
     */
    public AnnotatedExecutableType getFunctionTypeFromTree(MemberReferenceTree tree) {
        return getFnInterfaceFromTree(tree).second;
    }

    /**
     * Returns the function type that this lambda targets.
     *
     * <p>The function type is the type of the single method declared in the functional interface
     * adapted as if it were invoked using the functional interface as the receiver expression.
     *
     * <p>The target type of a lambda is the type to which it is assigned or casted.
     *
     * @param tree lambda expression tree
     * @return the function type that this lambda targets
     */
    public AnnotatedExecutableType getFunctionTypeFromTree(LambdaExpressionTree tree) {
        return getFnInterfaceFromTree(tree).second;
    }

    /**
     * Returns the functional interface and the function type that this lambda or member references
     * targets.
     *
     * <p>The function type is the type of the single method declared in the functional interface
     * adapted as if it were invoked using the functional interface as the receiver expression.
     *
     * <p>The target type of a lambda or a method reference is the type to which it is assigned or
     * casted.
     *
     * @param tree lambda expression tree or member reference tree
     * @return the functional interface and the function type that this method reference or lambda
     *     targets
     */
    public Pair<AnnotatedTypeMirror, AnnotatedExecutableType> getFnInterfaceFromTree(Tree tree) {
        // Functional interface
        // This is the target type of `tree`.
        AnnotatedTypeMirror functionalInterfaceType = getFunctionalInterfaceType(tree);
        TypeMirror javaType = TreeUtils.typeOf(tree);
        if (AnnotatedTypes.isTypeArgOfRawType(functionalInterfaceType)
                && javaType.getKind() == TypeKind.DECLARED) {
            // The target is a type argument of a raw type, such as the return type of the function
            // type of a raw functional interface type, for a lambda returned by a lambda.  The Java
            // target type is the erasure of the type argument's bound, a raw functional interface
            // type.  Use it, as for a lambda whose target type is written as a raw type.
            AnnotatedTypeMirror rawType = toAnnotatedType(javaType, false);
            rawType.addAnnotations(functionalInterfaceType.getEffectiveAnnotations());
            functionalInterfaceType = rawType;
        }
        if (functionalInterfaceType.getKind() == TypeKind.DECLARED) {
            functionalInterfaceType =
                    makeGroundTargetType(
                            (AnnotatedDeclaredType) functionalInterfaceType,
                            (DeclaredType) javaType);
        }

        // Functional method
        ExecutableElement fnElement = TreeUtils.findFunction(tree, processingEnv);

        // Function type
        AnnotatedExecutableType functionType =
                AnnotatedTypes.asMemberOf(types, this, functionalInterfaceType, fnElement);
        return Pair.of(functionalInterfaceType, functionType);
    }

    /**
     * Returns the AnnotatedDeclaredType for the FunctionalInterface from assignment context of the
     * method reference or lambda expression which may be a variable assignment, a method call, or a
     * cast.
     *
     * <p>The assignment context is not always correct, so we must search up the AST. It will
     * recursively search for lambdas nested in lambdas.
     *
     * @param tree the lambda or method reference, or a parenthesized, conditional, or switch
     *     expression that has it as a result
     * @return the functional interface type or a type argument from a raw type
     */
    private AnnotatedTypeMirror getFunctionalInterfaceType(Tree tree) {
        TreePath parentPath = getPath(tree).getParentPath();
        Tree parentTree = parentPath.getLeaf();
        switch (parentTree.getKind()) {
            case PARENTHESIZED:
                return getFunctionalInterfaceType(parentTree);

            case TYPE_CAST:
                TypeCastTree cast = (TypeCastTree) parentTree;
                assertIsFunctionalInterface(
                        trees.getTypeMirror(getPath(cast.getType())), parentTree, tree);
                AnnotatedTypeMirror castATM = getAnnotatedTypeFromTypeTree(cast.getType());
                if (castATM.getKind() == TypeKind.INTERSECTION) {
                    AnnotatedIntersectionType itype = (AnnotatedIntersectionType) castATM;
                    for (AnnotatedTypeMirror t : itype.directSupertypes()) {
                        if (TypesUtils.isFunctionalInterface(
                                t.getUnderlyingType(), getProcessingEnv())) {
                            return t;
                        }
                    }
                    // We should never reach here: isFunctionalInterface performs the same check
                    // and would have raised an error already.
                    throw new BugInCF(
                            "Expected the type of a cast tree in an assignment context to contain"
                                    + " a functional interface bound."
                                    + " Found type: %s for tree: %s in lambda tree: %s",
                            castATM, cast, tree);
                }
                return castATM;

            case NEW_CLASS:
                NewClassTree newClass = (NewClassTree) parentTree;
                int indexOfLambda = newClass.getArguments().indexOf(tree);
                ParameterizedExecutableType con = this.constructorFromUse(newClass);
                AnnotatedTypeMirror constructorParam =
                        AnnotatedTypes.getAnnotatedTypeMirrorOfParameter(
                                con.executableType, indexOfLambda);
                assertIsFunctionalInterface(constructorParam.getUnderlyingType(), parentTree, tree);
                return constructorParam;

            case NEW_ARRAY:
                NewArrayTree newArray = (NewArrayTree) parentTree;
                AnnotatedTypeMirror elementATM = getInitializerTargetType(newArray);
                assertIsFunctionalInterface(elementATM.getUnderlyingType(), parentTree, tree);
                return elementATM;

            case METHOD_INVOCATION:
                MethodInvocationTree method = (MethodInvocationTree) parentTree;
                int index = method.getArguments().indexOf(tree);
                ParameterizedExecutableType exe = this.methodFromUse(method);
                AnnotatedTypeMirror param =
                        AnnotatedTypes.getAnnotatedTypeMirrorOfParameter(exe.executableType, index);
                assertIsFunctionalInterface(param.getUnderlyingType(), parentTree, tree);
                return param;

            case VARIABLE:
                VariableTree varTree = (VariableTree) parentTree;
                assertIsFunctionalInterface(TreeUtils.typeOf(varTree), parentTree, tree);
                return getAnnotatedTypeFromTypeTree(varTree.getType());

            case ASSIGNMENT:
                AssignmentTree assignmentTree = (AssignmentTree) parentTree;
                assertIsFunctionalInterface(TreeUtils.typeOf(assignmentTree), parentTree, tree);
                return getAnnotatedType(assignmentTree.getVariable());

            case RETURN:
                Tree enclosing =
                        TreePathUtil.enclosingOfKind(
                                getPath(parentTree),
                                new HashSet<>(
                                        Arrays.asList(
                                                Tree.Kind.METHOD, Tree.Kind.LAMBDA_EXPRESSION)));

                if (enclosing instanceof MethodTree) {
                    MethodTree enclosingMethod = (MethodTree) enclosing;
                    return getAnnotatedType(enclosingMethod.getReturnType());
                } else {
                    LambdaExpressionTree enclosingLambda = (LambdaExpressionTree) enclosing;
                    AnnotatedExecutableType methodExe = getFunctionTypeFromTree(enclosingLambda);
                    return methodExe.getReturnType();
                }

            case LAMBDA_EXPRESSION:
                LambdaExpressionTree enclosingLambda = (LambdaExpressionTree) parentTree;
                AnnotatedExecutableType methodExe = getFunctionTypeFromTree(enclosingLambda);
                return methodExe.getReturnType();

            case CONDITIONAL_EXPRESSION:
                // An operand of a conditional expression has the target type of the conditional
                // expression (JLS 15.25.3).
                return getFunctionalInterfaceType(parentTree);

            default:
                TreePath switchPath = TreePathUtil.pathToSwitchExpressionOfResult(tree, parentPath);
                if (switchPath != null) {
                    // tree is a result expression of a switch expression, so it has the
                    // functional interface type of the whole switch expression.
                    return getFunctionalInterfaceType(switchPath.getLeaf());
                }
                throw new BugInCF(
                        "Could not find functional interface from assignment context. "
                                + "Unexpected tree type: "
                                + parentTree.getKind()
                                + " For lambda tree: "
                                + tree);
        }
    }

    /**
     * Throws an exception if the type is not a funtional interface.
     *
     * @param typeMirror a type that must be a funtional interface
     * @param contextTree the tree that has the given type; used only for diagnostic messages
     * @param tree a labmba tree that encloses {@code contextTree}; used only for diagnostic
     *     messages
     */
    private void assertIsFunctionalInterface(TypeMirror typeMirror, Tree contextTree, Tree tree) {
        if (typeMirror.getKind() == TypeKind.WILDCARD) {
            // Ignore wildcards, because they are type arguments from raw types.
            return;
        }
        Type type = (Type) typeMirror;
        if (TypesUtils.isFunctionalInterface(type, processingEnv)) {
            return;
        }

        if (type.getKind() == TypeKind.INTERSECTION) {
            IntersectionType itype = (IntersectionType) type;
            for (TypeMirror t : itype.getBounds()) {
                if (TypesUtils.isFunctionalInterface(t, processingEnv)) {
                    // As long as any of the bounds is a functional interface, we should be fine.
                    return;
                }
            }
        }

        throw new BugInCF(
                "Expected the type of %s tree in assignment context to be a functional interface. "
                        + "Found type: %s for tree: %s in lambda tree: %s",
                contextTree.getKind(), type, contextTree, tree);
    }

    /**
     * Create the ground target type of the functional interface.
     *
     * <p>Basically, it replaces the wildcards with their bounds doing a capture conversion like glb
     * for extends bounds.
     *
     * @see "JLS 9.9"
     * @param functionalType the functional interface type
     * @param groundTargetJavaType the Java type as found by javac
     * @return the grounded functional type
     */
    private AnnotatedDeclaredType makeGroundTargetType(
            AnnotatedDeclaredType functionalType, DeclaredType groundTargetJavaType) {
        if (functionalType.getTypeArguments().isEmpty()) {
            return functionalType;
        }

        List<AnnotatedTypeParameterBounds> bounds =
                this.typeVariablesFromUse(
                        functionalType,
                        (TypeElement) functionalType.getUnderlyingType().asElement());

        boolean sizesDiffer =
                functionalType.getTypeArguments().size()
                        != groundTargetJavaType.getTypeArguments().size();

        // This is the declared type of the functional type meaning that the type arguments are the
        // type parameters.
        DeclaredType declaredType =
                (DeclaredType) functionalType.getUnderlyingType().asElement().asType();
        Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArg =
                new HashMap<>(functionalType.getTypeArguments().size());
        for (int i = 0; i < functionalType.getTypeArguments().size(); i++) {
            TypeVariable typeVariable = (TypeVariable) declaredType.getTypeArguments().get(i);
            AnnotatedTypeMirror argType = functionalType.getTypeArguments().get(i);

            if (argType.getKind() == TypeKind.WILDCARD) {
                AnnotatedWildcardType wildcardType = (AnnotatedWildcardType) argType;

                TypeMirror wildcardUbType = wildcardType.getExtendsBound().getUnderlyingType();

                if (wildcardType.isTypeArgOfRawType()) {
                    // Keep the type arguments from raw types so that it is ignored by later
                    // subtyping and containment checks.
                    typeVarToTypeArg.put(typeVariable, wildcardType);
                } else if (isExtendsWildcard(wildcardType)) {
                    TypeMirror correctArgType;
                    if (sizesDiffer) {
                        // The Java type is raw.
                        TypeMirror typeParamUbType =
                                bounds.get(i).getUpperBound().getUnderlyingType();
                        correctArgType =
                                TypesUtils.greatestLowerBound(
                                        typeParamUbType,
                                        wildcardUbType,
                                        this.checker.getProcessingEnvironment());
                    } else {
                        correctArgType = groundTargetJavaType.getTypeArguments().get(i);
                    }

                    final AnnotatedTypeMirror newArg;
                    if (isSameTypeExceptCaptures(wildcardUbType, correctArgType)) {
                        // Type argument inference instantiates a capture variable with its own
                        // captured type variable, where javac's type has another captured type
                        // variable or a wildcard.  Keep the bound, which has the inferred
                        // qualifiers.
                        newArg = wildcardType.getExtendsBound().deepCopy();
                    } else if (correctArgType.getKind() == TypeKind.TYPEVAR) {
                        newArg = this.toAnnotatedType(correctArgType, false);
                        AnnotatedTypeVariable newArgAsTypeVar = (AnnotatedTypeVariable) newArg;
                        newArgAsTypeVar
                                .getUpperBound()
                                .replaceAnnotations(
                                        wildcardType.getExtendsBound().getAnnotationsField());
                        newArgAsTypeVar
                                .getLowerBound()
                                .replaceAnnotations(
                                        wildcardType.getSuperBound().getAnnotationsField());
                    } else {
                        newArg = this.toAnnotatedType(correctArgType, false);
                        newArg.replaceAnnotations(
                                wildcardType.getExtendsBound().getAnnotationsField());
                    }

                    typeVarToTypeArg.put(typeVariable, newArg);
                } else {
                    typeVarToTypeArg.put(typeVariable, wildcardType.getSuperBound());
                }
            } else {
                typeVarToTypeArg.put(typeVariable, argType);
            }
        }

        // The ground functional type must be created using type variable substitution or else the
        // underlying type will not match the annotated type.
        AnnotatedDeclaredType groundFunctionalType =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(
                                declaredType, this, functionalType.isDeclaration());
        initializeAtm(groundFunctionalType);
        groundFunctionalType =
                (AnnotatedDeclaredType)
                        getTypeVarSubstitutor().substitute(typeVarToTypeArg, groundFunctionalType);
        groundFunctionalType.addAnnotations(functionalType.getAnnotationsField());

        // When the groundTargetJavaType is different from the underlying type of functionalType,
        // only the main annotations are copied.  Add default annotations in places without
        // annotations.
        addDefaultAnnotations(groundFunctionalType);
        return groundFunctionalType;
    }

    /**
     * Returns true if {@code type1} and {@code type2} are the same type, where any two captured
     * type variables are the same, and a captured type variable in {@code type1} is the same as a
     * wildcard in {@code type2} if its wildcard is. Type argument inference instantiates a capture
     * variable with a fresh captured type variable, which differs from the one that javac created
     * for the same wildcard, and the Java type of a method reference has the wildcards of the
     * return type of its compile-time declaration where inference has captured type variables.
     *
     * @param type1 a type from type argument inference, or null for a missing wildcard bound
     * @param type2 a type from javac, or null for a missing wildcard bound
     * @return true if the types differ only in captured type variables, or in a captured type
     *     variable in {@code type1} where {@code type2} has the same wildcard
     */
    private boolean isSameTypeExceptCaptures(
            @Nullable TypeMirror type1, @Nullable TypeMirror type2) {
        if (type1 == null || type2 == null) {
            return type1 == null && type2 == null;
        }
        if (types.isSameType(type1, type2)) {
            return true;
        }
        if (TypesUtils.isCapturedTypeVariable(type1)) {
            if (type2.getKind() == TypeKind.WILDCARD) {
                return isSameTypeExceptCaptures(
                        TypesUtils.getCapturedWildcard((TypeVariable) type1), type2);
            }
            return TypesUtils.isCapturedTypeVariable(type2);
        }
        if (type1.getKind() != type2.getKind()) {
            return false;
        }
        switch (type1.getKind()) {
            case DECLARED:
                DeclaredType declared1 = (DeclaredType) type1;
                DeclaredType declared2 = (DeclaredType) type2;
                List<? extends TypeMirror> typeArgs1 = declared1.getTypeArguments();
                List<? extends TypeMirror> typeArgs2 = declared2.getTypeArguments();
                if (typeArgs1.size() != typeArgs2.size()
                        || !types.isSameType(types.erasure(type1), types.erasure(type2))) {
                    return false;
                }
                for (int i = 0; i < typeArgs1.size(); i++) {
                    if (!isSameTypeExceptCaptures(typeArgs1.get(i), typeArgs2.get(i))) {
                        return false;
                    }
                }
                TypeMirror enclosing1 = declared1.getEnclosingType();
                TypeMirror enclosing2 = declared2.getEnclosingType();
                return enclosing1.getKind() != TypeKind.DECLARED
                        || isSameTypeExceptCaptures(enclosing1, enclosing2);
            case ARRAY:
                return isSameTypeExceptCaptures(
                        ((ArrayType) type1).getComponentType(),
                        ((ArrayType) type2).getComponentType());
            case WILDCARD:
                WildcardType wildcard1 = (WildcardType) type1;
                WildcardType wildcard2 = (WildcardType) type2;
                return isSameTypeExceptCaptures(
                                wildcard1.getExtendsBound(), wildcard2.getExtendsBound())
                        && isSameTypeExceptCaptures(
                                wildcard1.getSuperBound(), wildcard2.getSuperBound());
            default:
                return false;
        }
    }

    /**
     * Returns true if {@code type} should be captured.
     *
     * <p>{@code type} should be captured if all of the following are true:
     *
     * <ul>
     *   <li>{@code type} and {@code typeMirror} are both declared types.
     *   <li>{@code type} its underlying type is not raw.
     *   <li>{@code type} has a wildcard as a type argument and {@code typeMirror} has a captured
     *       type variable as the corresponding type argument.
     * </ul>
     *
     * @param type annotated type that might need to be captured
     * @param typeMirror the capture of the underlying type of {@code type}
     * @return true if {@code type} should be captured
     */
    private boolean shouldCapture(AnnotatedTypeMirror type, TypeMirror typeMirror) {
        if (type.getKind() != TypeKind.DECLARED || typeMirror.getKind() != TypeKind.DECLARED) {
            return false;
        }

        AnnotatedDeclaredType uncapturedType = (AnnotatedDeclaredType) type;
        DeclaredType capturedTypeMirror = (DeclaredType) typeMirror;
        if (capturedTypeMirror.getTypeArguments().isEmpty()) {
            return false;
        }

        if (uncapturedType.isUnderlyingTypeRaw()) {
            return false;
        }

        for (AnnotatedTypeMirror typeArg : uncapturedType.getTypeArguments()) {
            if (AnnotatedTypes.isTypeArgOfRawType(typeArg)) {
                return false;
            }
        }

        if (capturedTypeMirror.getTypeArguments().size()
                != uncapturedType.getTypeArguments().size()) {
            throw new BugInCF(
                    "Not the same number of type arguments: capturedTypeMirror: %s uncapturedType:"
                            + " %s",
                    capturedTypeMirror, uncapturedType);
        }

        for (int i = 0; i < capturedTypeMirror.getTypeArguments().size(); i++) {
            TypeMirror capturedTypeArgTM = capturedTypeMirror.getTypeArguments().get(i);
            AnnotatedTypeMirror uncapturedTypeArg = uncapturedType.getTypeArguments().get(i);
            if (uncapturedTypeArg.getKind() == TypeKind.WILDCARD
                    && (TypesUtils.isCapturedTypeVariable(capturedTypeArgTM)
                            || capturedTypeArgTM.getKind() != TypeKind.WILDCARD)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Apply capture conversion to {@code typeToCapture}.
     *
     * <p>Capture conversion is the process of converting wildcards in a parameterized type to fresh
     * type variables. See <a
     * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.10">JLS
     * 5.1.10</a> for details.
     *
     * <p>If {@code type} is not a declared type or if it does not have any wildcard type arguments,
     * this method returns {@code type}.
     *
     * <p>javac cannot handle the capture of some types that it never captures itself, such as
     * {@code Pair<? extends CAP#1, ? extends I>} for {@code class Pair<X, Y extends X>}, where
     * {@code CAP#1} is the capture of {@code ? super Integer}: a subtype test on the capture of
     * {@code Y} does not terminate, because javac's greatest lower bound computation overflows the
     * stack. The Checker Framework captures the type arguments of a type when it compares them, so
     * it can meet such a type in code that javac accepts. Annotating the capture performs such
     * subtype tests, so if the stack overflows, this method returns {@code typeToCapture}
     * unchanged.
     *
     * @param typeToCapture type to capture
     * @return the result of applying capture conversion to {@code typeToCapture}
     */
    public AnnotatedTypeMirror applyCaptureConversion(AnnotatedTypeMirror typeToCapture) {
        try {
            TypeMirror capturedTypeMirror = types.capture(typeToCapture.getUnderlyingType());
            return applyCaptureConversion(typeToCapture, capturedTypeMirror);
        } catch (StackOverflowError e) {
            return typeToCapture;
        }
    }

    /**
     * Apply capture conversion to {@code type}.
     *
     * <p>Capture conversion is the process of converting wildcards in a parameterized type to fresh
     * type variables. See <a
     * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.10">JLS
     * 5.1.10</a> for details.
     *
     * <p>If {@code type} is not a declared type or if it does not have any wildcard type arguments,
     * this method returns {@code type}.
     *
     * @param type type to capture
     * @param typeMirror the result of applying capture conversion to the underlying type of {@code
     *     type}; it is used as the underlying type of the returned type
     * @return the result of applying capture conversion to {@code type}
     */
    public AnnotatedTypeMirror applyCaptureConversion(
            AnnotatedTypeMirror type, TypeMirror typeMirror) {
        // If the type contains type arguments of raw types, don't capture, but mark all
        // wildcards that should have been captured as "raw" before it is returned.
        if (typeMirror.getKind() == TypeKind.DECLARED && type.getKind() == TypeKind.DECLARED) {
            boolean fromRawType = false;
            AnnotatedDeclaredType uncapturedType = (AnnotatedDeclaredType) type;
            for (AnnotatedTypeMirror typeArg : uncapturedType.getTypeArguments()) {
                if (AnnotatedTypes.isTypeArgOfRawType(typeArg)) {
                    fromRawType = true;
                    break;
                }
            }
            if (fromRawType) {
                DeclaredType capturedTypeMirror = (DeclaredType) typeMirror;
                for (int i = 0; i < capturedTypeMirror.getTypeArguments().size(); i++) {
                    AnnotatedTypeMirror uncapturedTypeArg =
                            uncapturedType.getTypeArguments().get(i);
                    TypeMirror capturedTypeArgTM = capturedTypeMirror.getTypeArguments().get(i);
                    if (uncapturedTypeArg.getKind() == TypeKind.WILDCARD
                            && (TypesUtils.isCapturedTypeVariable(capturedTypeArgTM)
                                    || capturedTypeArgTM.getKind() != TypeKind.WILDCARD)) {
                        ((AnnotatedWildcardType) uncapturedTypeArg).setTypeArgOfRawType();
                    }
                }
                return type;
            }
        }

        if (!shouldCapture(type, typeMirror)) {
            return type;
        }

        AnnotatedDeclaredType uncapturedType = (AnnotatedDeclaredType) type;
        DeclaredType capturedTypeMirror =
                uncollapseSuperBoundedWildcards(uncapturedType, (DeclaredType) typeMirror);
        // `capturedType` is the return value of this method.
        AnnotatedDeclaredType capturedType =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(capturedTypeMirror, this, false);

        nonWildcardTypeArgCopier.copy(uncapturedType, capturedType);

        AnnotatedDeclaredType typeDeclaration =
                (AnnotatedDeclaredType)
                        getAnnotatedType(uncapturedType.getUnderlyingType().asElement());

        // A mapping from type variable to its type argument in the captured type.
        Map<TypeVariable, AnnotatedTypeMirror> typeVarToAnnotatedTypeArg = new HashMap<>();
        // A mapping from a captured type variable to the annotated captured type variable.
        Map<TypeVariable, AnnotatedTypeVariable> capturedTypeVarToAnnotatedTypeVar =
                new HashMap<>();
        // `newTypeArgs` will be the type arguments of the result of this method.
        List<AnnotatedTypeMirror> newTypeArgs = new ArrayList<>();
        for (int i = 0; i < typeDeclaration.getTypeArguments().size(); i++) {
            TypeVariable typeVarTypeMirror =
                    (TypeVariable) typeDeclaration.getTypeArguments().get(i).getUnderlyingType();
            AnnotatedTypeMirror uncapturedTypeArg = uncapturedType.getTypeArguments().get(i);
            AnnotatedTypeMirror capturedTypeArg = capturedType.getTypeArguments().get(i);
            if (uncapturedTypeArg.getKind() == TypeKind.WILDCARD) {
                // The type argument is a captured type variable. Use the type argument from the
                // newly created and yet-to-be annotated capturedType. (The annotations are added
                // by #annotateCapturedTypeVar, which is called at the end of this method.)
                typeVarToAnnotatedTypeArg.put(typeVarTypeMirror, capturedTypeArg);
                newTypeArgs.add(capturedTypeArg);
                if (TypesUtils.isCapturedTypeVariable(capturedTypeArg.getUnderlyingType())) {
                    // Also, add a mapping from the captured type variable to the annotated captured
                    // type variable, so that if one captured type variable refers to another, the
                    // same AnnotatedTypeVariable object is used.
                    capturedTypeVarToAnnotatedTypeVar.put(
                            ((AnnotatedTypeVariable) capturedTypeArg).getUnderlyingType(),
                            (AnnotatedTypeVariable) capturedTypeArg);
                } else {
                    // Javac used a declared type instead of a captured type variable.  This seems
                    // to happen when the bounds of the captured type variable would have been
                    // identical. This seems to be a violation of the JLS, but javac does this, so
                    // the Checker Framework must handle that case. (See
                    // https://bugs.openjdk.org/browse/JDK-8054309.)
                    replaceAnnotations(
                            ((AnnotatedWildcardType) uncapturedTypeArg).getSuperBound(),
                            capturedTypeArg);
                }
            } else {
                // The type argument is not a wildcard.
                // typeVarTypeMirror is the type parameter for which uncapturedTypeArg is a type
                // argument.
                typeVarToAnnotatedTypeArg.put(typeVarTypeMirror, uncapturedTypeArg);
                if (uncapturedTypeArg.getKind() == TypeKind.TYPEVAR) {
                    // If the type arg is a type variable also add it to the
                    // typeVarToAnnotatedTypeArg map, so that references to the type variable are
                    // substituted.
                    AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) uncapturedTypeArg;
                    typeVarToAnnotatedTypeArg.put(typeVar.getUnderlyingType(), typeVar);
                }
                newTypeArgs.add(uncapturedTypeArg);
            }
        }

        // Set the annotations of each captured type variable.
        List<AnnotatedTypeVariable> orderToCapture =
                orderByDeclaredBounds(typeDeclaration, uncapturedType, capturedType);
        for (AnnotatedTypeVariable capturedTypeArg : orderToCapture) {
            int i =
                    capturedTypeMirror
                            .getTypeArguments()
                            .indexOf(capturedTypeArg.getUnderlyingType());
            AnnotatedTypeMirror uncapturedTypeArg = uncapturedType.getTypeArguments().get(i);
            AnnotatedTypeVariable typeVariable =
                    (AnnotatedTypeVariable) typeDeclaration.getTypeArguments().get(i);
            annotateCapturedTypeVar(
                    typeVarToAnnotatedTypeArg,
                    capturedTypeVarToAnnotatedTypeVar,
                    (AnnotatedWildcardType) uncapturedTypeArg,
                    typeVariable,
                    capturedTypeArg);
            newTypeArgs.set(i, capturedTypeArg);
        }

        capturedType.setTypeArguments(newTypeArgs);
        capturedType.addAnnotations(uncapturedType.getAnnotationsField());
        return capturedType;
    }

    /**
     * Returns the captured type variables among the type arguments of {@code capturedType} in the
     * order in which {@link #annotateCapturedTypeVar} must annotate them.
     *
     * <p>A capture comes after the capture for a type parameter that is its declared upper bound:
     * for {@code Pair<X, Y extends X>}, the upper bound of the capture for {@code Y} is a copy of
     * the capture for {@code X}, so the capture for {@code X} must have its annotations by then.
     * Such direct dependencies are acyclic, because JLS 4.4 forbids a type variable to depend on
     * itself.
     *
     * <p>A reference nested in a declared upper bound, as in {@code Y extends Comparable<X>}, is
     * replaced with the capture itself after annotation, also in the bound of such a copy (see
     * {@link CapturedTypeVarSubstitutor#substitute}), so it gets that capture's annotations
     * whatever the order. An annotated nested reference, as in {@code Y extends
     * Comparable<@Nullable X>}, is replaced with a use of the capture that keeps the annotations of
     * the use, which requires that the capture has its annotations when the bound is computed;
     * otherwise it is replaced with the capture, too. So a capture whose declared upper bound
     * refers to no other remaining type parameter comes first, so that where possible the captures
     * that a bound refers to have their annotations when the bound is computed. Only when nested
     * references are cyclic, as in {@code Pair<Y extends X, X extends Comparable<Y>>}, does a
     * capture come before one it refers to in a nested position; the earliest declared one without
     * a remaining direct dependency is picked.
     *
     * <p>The order is taken from the declared bounds rather than from the bounds of the captured
     * type variables: for the result of {@link Types#capture} on a type that javac did not
     * attribute as such, the upper bound of a captured type variable can be an error type, which
     * refers to no other captured type variable.
     *
     * @param typeDeclaration the declared type of the generic class, with its type parameters as
     *     type arguments
     * @param uncapturedType the type that is captured
     * @param capturedType the result of capture conversion, whose captured type variables are not
     *     annotated yet
     * @return the captured type variables of {@code capturedType} in the order to annotate them
     */
    private List<AnnotatedTypeVariable> orderByDeclaredBounds(
            AnnotatedDeclaredType typeDeclaration,
            AnnotatedDeclaredType uncapturedType,
            AnnotatedDeclaredType capturedType) {
        List<AnnotatedTypeMirror> typeParams = typeDeclaration.getTypeArguments();
        List<Integer> todo = new ArrayList<>();
        for (int i = 0; i < typeParams.size(); i++) {
            if (uncapturedType.getTypeArguments().get(i).getKind() == TypeKind.WILDCARD
                    && TypesUtils.isCapturedTypeVariable(
                            capturedType.getTypeArguments().get(i).getUnderlyingType())) {
                todo.add(i);
            }
        }
        List<AnnotatedTypeVariable> ordered = new ArrayList<>(todo.size());
        while (!todo.isEmpty()) {
            // The first one whose bound refers to no other remaining one, or else the first one
            // whose bound is not another remaining one. One of the latter always exists, because
            // direct dependencies are acyclic.
            int pick = -1;
            for (int i : todo) {
                AnnotatedTypeMirror bound =
                        ((AnnotatedTypeVariable) typeParams.get(i)).getUpperBound();
                boolean refersToOther = false;
                boolean isOther = false;
                for (int j : todo) {
                    TypeVariable other = (TypeVariable) typeParams.get(j).getUnderlyingType();
                    if (j != i && captureScanner.visit(bound, other)) {
                        refersToOther = true;
                        if (bound.getKind() == TypeKind.TYPEVAR
                                && types.isSameType(bound.getUnderlyingType(), other)) {
                            isOther = true;
                            break;
                        }
                    }
                }
                if (!refersToOther) {
                    pick = i;
                    break;
                }
                if (!isOther && pick == -1) {
                    pick = i;
                }
            }
            if (pick == -1) {
                // Only for cyclic type parameter bounds, which javac rejects.
                pick = todo.get(0);
            }
            todo.remove(Integer.valueOf(pick));
            ordered.add((AnnotatedTypeVariable) capturedType.getTypeArguments().get(pick));
        }
        return ordered;
    }

    /**
     * Returns {@code capturedTypeMirror} with a fresh captured type variable for each super-bounded
     * wildcard of {@code uncapturedType} that javac's capture conversion collapsed to a declared
     * type, if the wildcard's annotated bounds differ.
     *
     * <p>javac captures {@code ? super B} to {@code B} itself when the type variable it would
     * create has {@code B} as both bounds (JDK-8054309). That type argument cannot carry the
     * annotations of both bounds: for {@code Lib<T extends @Nullable Object>}, {@code Lib<?
     * super @NonNull Object>} would read as {@code @NonNull} and be a subtype of {@code Lib<?
     * extends @NonNull Object>}. {@link #annotateCapturedTypeVar} annotates the type variable
     * created here like any other. A wildcard that collapsed to a type variable is kept; see {@code
     * BaseTypeValidator#checkExplicitSuperBoundWildcards}.
     *
     * @param uncapturedType a declared type with a wildcard type argument
     * @param capturedTypeMirror the result of javac's capture conversion of the underlying type of
     *     {@code uncapturedType}
     * @return {@code capturedTypeMirror}, or a copy of it in which every collapsed type argument
     *     with differing annotated bounds is a fresh captured type variable
     */
    private DeclaredType uncollapseSuperBoundedWildcards(
            AnnotatedDeclaredType uncapturedType, DeclaredType capturedTypeMirror) {
        List<? extends TypeMirror> capturedArgs = capturedTypeMirror.getTypeArguments();
        List<? extends AnnotatedTypeMirror> uncapturedArgs = uncapturedType.getTypeArguments();
        TypeMirror[] newArgs = null;
        for (int i = 0; i < capturedArgs.size(); i++) {
            TypeMirror capturedArg = capturedArgs.get(i);
            AnnotatedTypeMirror uncapturedArg = uncapturedArgs.get(i);
            if (uncapturedArg.getKind() != TypeKind.WILDCARD
                    || capturedArg.getKind() == TypeKind.WILDCARD
                    || TypesUtils.isCapturedTypeVariable(capturedArg)) {
                continue;
            }
            AnnotatedWildcardType wildcard = (AnnotatedWildcardType) uncapturedArg;
            if (wildcard.getUnderlyingType().getSuperBound() == null
                    || capturedArg.getKind() == TypeKind.TYPEVAR) {
                // Only a super-bounded wildcard can have equal bounds. A collapsed type variable
                // (`Gen<T, S extends T>` used as `Gen<F, ? super F>`) is kept: the bounds of the
                // captured type variable would be the type variable itself, which
                // StructuralEqualityComparer cannot compare with a captured type variable.
                continue;
            }
            if (AnnotationUtils.areSame(
                    wildcard.getExtendsBound().getAnnotations(),
                    wildcard.getSuperBound().getAnnotations())) {
                continue;
            }
            if (newArgs == null) {
                newArgs = capturedArgs.toArray(new TypeMirror[0]);
            }
            // javac collapsed the wildcard because the upper and lower bounds of the type
            // variable it would have created are the same Java type, namely `capturedArg`.
            newArgs[i] = TypesUtils.freshTypeVariable(capturedArg, capturedArg, processingEnv);
        }
        if (newArgs == null) {
            return capturedTypeMirror;
        }
        TypeElement element = (TypeElement) capturedTypeMirror.asElement();
        TypeMirror enclosing = capturedTypeMirror.getEnclosingType();
        if (enclosing.getKind() == TypeKind.DECLARED) {
            return types.getDeclaredType((DeclaredType) enclosing, element, newArgs);
        }
        return types.getDeclaredType(element, newArgs);
    }

    /**
     * Copy the non-wildcard type args from a uncapturedType to its capturedType. Also, ensure that
     * type variables in capturedType are the same object when they are refer to the same type
     * variable.
     *
     * <p>To use, call {@link NonWildcardTypeArgCopier#copy} rather than a visit method.
     */
    private final NonWildcardTypeArgCopier nonWildcardTypeArgCopier =
            new NonWildcardTypeArgCopier();

    /**
     * Copy the non-wildcard type args from {@code uncapturedType} to {@code capturedType}. Also,
     * ensure that type variables in {@code capturedType} are the same object when they refer to the
     * same type variable.
     *
     * <p>To use, call {@link NonWildcardTypeArgCopier#copy} rather than a visit method.
     */
    private class NonWildcardTypeArgCopier extends AnnotatedTypeCopier {

        /**
         * Copy the non-wildcard type args from {@code uncapturedType} to {@code capturedType}.
         * Also, ensure that type variables {@code capturedType} are the same object when they are
         * refer to the same type variable.
         *
         * @param uncapturedType a declared type that has not under gone capture conversion
         * @param capturedType the captured version of {@code uncapturedType} before it has been
         *     annotated
         */
        private void copy(
                AnnotatedDeclaredType uncapturedType, AnnotatedDeclaredType capturedType) {
            // The name "originalToCopy" means a mapping from the original to the copy, not an
            // original that needs to be copied.
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy =
                    new IdentityHashMap<>();
            originalToCopy.put(uncapturedType, capturedType);
            int numTypeArgs = uncapturedType.getTypeArguments().size();

            AnnotatedTypeMirror[] newTypeArgs = new AnnotatedTypeMirror[numTypeArgs];
            // Mapping from type var to it's AnnotatedTypeVariable.  These are type variables
            // that are type arguments of the uncaptured type.
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToAnnotatedTypeVar =
                    new HashMap<>(numTypeArgs);
            // Copy the non-wildcard type args from uncapturedType to newTypeArgs.
            // If the non-wildcard type arg is a type var, add it to typeVarToAnnotatedTypeVar.
            for (int i = 0; i < numTypeArgs; i++) {
                AnnotatedTypeMirror uncapturedArg = uncapturedType.getTypeArguments().get(i);
                if (uncapturedArg.getKind() != TypeKind.WILDCARD) {
                    AnnotatedTypeMirror copyOfArg = visit(uncapturedArg, originalToCopy);
                    newTypeArgs[i] = copyOfArg;
                    if (copyOfArg.getKind() == TypeKind.TYPEVAR) {
                        typeVarToAnnotatedTypeVar.put(
                                ((AnnotatedTypeVariable) copyOfArg).getUnderlyingType(), copyOfArg);
                    }
                }
            }

            // Substitute the type variables in each type argument of capturedType using
            // typeVarToAnnotatedTypeVar.
            // This makes type variables in capturedType the same object when they are the same type
            // variable.
            for (int i = 0; i < numTypeArgs; i++) {
                AnnotatedTypeMirror uncapturedArg = uncapturedType.getTypeArguments().get(i);
                AnnotatedTypeMirror capturedArg = capturedType.getTypeArguments().get(i);
                // Note: This `if` statement can't be replaced with
                //   if (TypesUtils.isCapturedTypeVariable(capturedArg))
                // because if the bounds of the captured wildcard are equal, then instead of a
                // captured wildcard, the type of the bound is used.
                if (uncapturedArg.getKind() == TypeKind.WILDCARD) {
                    AnnotatedTypeMirror newCapArg =
                            typeVarSubstitutor.substituteWithoutCopyingTypeArguments(
                                    typeVarToAnnotatedTypeVar, capturedArg);
                    newTypeArgs[i] = newCapArg;
                }
            }
            // Set capturedType type args to newTypeArgs.
            capturedType.setTypeArguments(Arrays.asList(newTypeArgs));

            // Visit the enclosing type.
            if (uncapturedType.getEnclosingType() != null) {
                capturedType.setEnclosingType(
                        (AnnotatedDeclaredType)
                                visit(uncapturedType.getEnclosingType(), originalToCopy));
            }
        }
    }

    /**
     * Scanner that returns true if the underlying type of any part of an {@link
     * AnnotatedTypeMirror} is the passed type variable.
     */
    private final SimpleAnnotatedTypeScanner<Boolean, TypeVariable> captureScanner =
            new SimpleAnnotatedTypeScanner<>(
                    (type, other) -> {
                        // Type variables can be compared with ==.
                        @SuppressWarnings({"interning:not.interned", "TypeEquals"})
                        boolean same = type.getUnderlyingType() == other;
                        return same;
                    },
                    Boolean::logicalOr,
                    false);

    /**
     * Whether to throw if, after recomputing the captured type variable's upper bound in javac's
     * own argument order, the result's underlying type still does not match javac's own upper bound
     * for that captured type variable. Off by default, so that an unanticipated mismatch is a
     * possibly-wrong bound rather than a new crash in the wild; this project's own test tasks set
     * {@code -Dcf.captureconversion.strict} so CI catches any such mismatch.
     */
    private static final boolean STRICT_CAPTURE_CONVERSION_CHECK =
            System.getProperty("cf.captureconversion.strict") != null;

    /**
     * Set the annotated bounds for fresh type variable {@code capturedTypeVar}, so that it is the
     * capture of {@code wildcard}. Also, sets {@code capturedTypeVar} primary annotation if the
     * annotation on the bounds is identical.
     *
     * @param typeVarToAnnotatedTypeArg mapping from a (type mirror) type variable to its (annotated
     *     type mirror) type argument
     * @param capturedTypeVarToAnnotatedTypeVar mapping from a captured type variable to its {@link
     *     AnnotatedTypeMirror}
     * @param wildcard wildcard which is converted to {@code capturedTypeVar}
     * @param typeVariable type variable for which {@code wildcard} is a type argument
     * @param capturedTypeVar the fresh type variable which is side-effected by this method
     */
    private void annotateCapturedTypeVar(
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToAnnotatedTypeArg,
            Map<TypeVariable, AnnotatedTypeVariable> capturedTypeVarToAnnotatedTypeVar,
            AnnotatedWildcardType wildcard,
            AnnotatedTypeVariable typeVariable,
            AnnotatedTypeVariable capturedTypeVar) {
        // Per JLS 5.1.10, the captured type variable's upper bound is glb(B, S theta), where S is
        // the type parameter's declared upper bound.  Use the copying substitution so that when S
        // is itself a type-variable use carrying a primary annotation (as in the declaration
        // `U extends @Q A`), that primary annotation is applied to the substitute rather than
        // dropped.  The no-copy substitution returns the raw argument for A and loses @Q, which
        // would corrupt the glb below.  The deep copy also avoids mutating the shared argument.
        AnnotatedTypeMirror typeVarUpperBound =
                typeVarSubstitutor.substitute(
                        typeVarToAnnotatedTypeArg, typeVariable.getUpperBound());
        // javac has already computed the underlying upper bound of the captured type variable
        // as glb(B, S theta) in Types#capture.  javac's glb is not symmetric: when both arguments
        // have supertypes that are different parameterizations of the same generic class, only the
        // parameterization from the first argument is kept.  For example, for
        // `class Node<T extends Node<T>>` and `class Sub extends Node<Sub>`, the capture of
        // `Node<? extends Sub>` is `Node<CAP#1>` where CAP#1 has upper bound
        // glb(Sub, Node<CAP#1>) = Sub, whereas glb(Node<CAP#1>, Sub) does not exist.  Similarly,
        // with interfaces the reversed glb is an intersection type although javac's bound is not.
        // (See framework/tests/all-systems/EisopIssue2034.java, Issue4890.java,
        // Issue4890Interfaces.java, and Issue4877.java.)
        //
        // When the underlying types of the two bounds are the same, annotatedGLB keeps the type
        // arguments of its first argument, so pass the type parameter's bound first, which is what
        // determines the annotations of such type arguments.  If the resulting underlying type is
        // not javac's upper bound, then the order of the arguments mattered for the underlying
        // type, so recompute the glb in the order that javac uses.
        AnnotatedTypeMirror upperBound =
                AnnotatedTypes.annotatedGLB(this, typeVarUpperBound, wildcard.getExtendsBound());
        // Read javac's bound from the type variable: getUpperBound() would build an annotated type
        // for it, which fails if it is an error type, as it can be for the result of
        // Types#capture on a type that javac did not attribute as such (see
        // orderByDeclaredBounds).
        TypeMirror javacUpperBound = capturedTypeVar.getUnderlyingType().getUpperBound();
        if (javacUpperBound.getKind() != TypeKind.ERROR
                && !types.isSameType(upperBound.getUnderlyingType(), javacUpperBound)) {
            upperBound =
                    AnnotatedTypes.annotatedGLB(
                            this, wildcard.getExtendsBound(), typeVarUpperBound);
            if (STRICT_CAPTURE_CONVERSION_CHECK
                    && !types.isSameType(upperBound.getUnderlyingType(), javacUpperBound)) {
                throw new BugInCF(
                        "annotateCapturedTypeVar: recomputing the glb in javac's own argument"
                                + " order still does not match javac's upper bound for the"
                                + " captured type variable.%n  recomputed: %s%n  javac's: %s",
                        upperBound, javacUpperBound);
            }
        }

        capturedTypeVar.setUpperBound(upperBound);

        // typeVariable's lower bound is a NullType, so there's nothing to substitute.
        AnnotatedTypeMirror lowerBound =
                AnnotatedTypes.leastUpperBound(
                        this, typeVariable.getLowerBound(), wildcard.getSuperBound());
        capturedTypeVar.setLowerBound(lowerBound);

        // Add as a primary annotation any qualifiers that are the same on the upper and lower
        // bound.
        AnnotationMirrorSet p =
                new AnnotationMirrorSet(capturedTypeVar.getUpperBound().getAnnotationsField());
        p.retainAll(capturedTypeVar.getLowerBound().getAnnotationsField());
        capturedTypeVar.replaceAnnotations(p);

        capturedTypeVarSubstitutor.substitute(capturedTypeVar, capturedTypeVarToAnnotatedTypeVar);
    }

    /**
     * Substitutes references to captured type variables.
     *
     * <p>Unlike {@link #typeVarSubstitutor}, this class does not copy the type. Call {@code
     * substitute} to use.
     */
    public final CapturedTypeVarSubstitutor capturedTypeVarSubstitutor =
            new CapturedTypeVarSubstitutor();

    /**
     * Substitutes references to captured types in {@code type} using {@code
     * capturedTypeVarToAnnotatedTypeVar}.
     *
     * <p>Unlike {@link #typeVarSubstitutor}, this class does not copy the type. Call {@code
     * substitute} to use.
     */
    public static class CapturedTypeVarSubstitutor extends AnnotatedTypeCopier {

        /** Creates a CapturedTypeVarSubstitutor. */
        public CapturedTypeVarSubstitutor() {}

        /** A mapping from a captured type variable to its AnnotatedTypeVariable. */
        private Map<TypeVariable, AnnotatedTypeVariable> capturedTypeVarToAnnotatedTypeVar;

        /** The captured type variable whose bounds are being substituted. */
        private AnnotatedTypeVariable substituted;

        /**
         * The copies of captures that are the direct upper bounds of {@link #substituted}, as the
         * copy of the capture for {@code T} in the bound of the capture for {@code U
         * extends @NonNull T}, whose bounds are being substituted.
         */
        private final List<AnnotatedTypeVariable> directBoundCopies = new ArrayList<>();

        /**
         * The annotated uses of {@link #substituted} in its own bounds, which get their bounds once
         * the bounds of {@link #substituted} are substituted.
         */
        private final List<AnnotatedTypeVariable> annotatedUsesOfSubstituted = new ArrayList<>(2);

        /**
         * Substitutes references to captured type variable in {@code type} using {@code
         * capturedTypeVarToAnnotatedTypeVar}.
         *
         * <p>Unlike {@link #typeVarSubstitutor}, this method does not copy the type.
         *
         * @param type the type whose captured type variables are substituted with those in {@code
         *     capturedTypeVarToAnnotatedTypeVar}
         * @param capturedTypeVarToAnnotatedTypeVar mapping from a TypeVariable (which is a captured
         *     type variable) to an AnnotatedTypeVariable
         */
        public void substitute(
                AnnotatedTypeVariable type,
                Map<TypeVariable, AnnotatedTypeVariable> capturedTypeVarToAnnotatedTypeVar) {
            this.capturedTypeVarToAnnotatedTypeVar = capturedTypeVarToAnnotatedTypeVar;
            this.substituted = type;
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> mapping =
                    new IdentityHashMap<>();
            visit(type.getLowerBound(), mapping);
            AnnotatedTypeMirror upperBound = type.getUpperBound();
            visit(upperBound, mapping);
            // An upper bound that is itself a captured type variable is not replaced, because it
            // is a copy that carries the annotations of the use in the declared bound. The bounds
            // of the copy were copied when other captures were not annotated yet, so substitute
            // the captures in them, too.
            while (upperBound.getKind() == TypeKind.TYPEVAR) {
                AnnotatedTypeVariable copy = (AnnotatedTypeVariable) upperBound;
                AnnotatedTypeVariable capture =
                        capturedTypeVarToAnnotatedTypeVar.get(copy.getUnderlyingType());
                @SuppressWarnings("interning:not.interned") // a copy is not the capture itself
                boolean isCopy = capture != null && capture != copy;
                if (!isCopy) {
                    break;
                }
                directBoundCopies.add(copy);
                visit(copy.getLowerBound(), mapping);
                upperBound = copy.getUpperBound();
                visit(upperBound, mapping);
            }
            // Copies of only the parts that the annotations of the use change keep the type
            // finite, and the annotations of the use do not change the bounds of the capture.
            for (AnnotatedTypeVariable use : annotatedUsesOfSubstituted) {
                use.setLowerBound(new QualifiedCopier().visit(type.getLowerBound()));
                use.setUpperBound(new QualifiedCopier().visit(type.getUpperBound()));
            }
            annotatedUsesOfSubstituted.clear();
            this.capturedTypeVarToAnnotatedTypeVar = null;
            this.substituted = null;
            directBoundCopies.clear();
        }

        @Override
        public AnnotatedTypeMirror visitTypeVariable(
                AnnotatedTypeVariable original,
                IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
            AnnotatedTypeVariable cap =
                    capturedTypeVarToAnnotatedTypeVar.get(original.getUnderlyingType());
            if (cap == null) {
                return super.visitTypeVariable(original, originalToCopy);
            }
            if (isAnnotatedUseOfSubstituted(original, cap)) {
                // Keep the copy, which carries the annotations of the use. It was made before
                // the capture had its bounds, so #substitute gives it its bounds.
                if (originalToCopy.put(original, original) == null) {
                    annotatedUsesOfSubstituted.add(original);
                }
                return original;
            }
            if (!isAnnotatedUseOfAnnotatedCapture(original, cap)) {
                return cap;
            }
            // A use of the capture with the annotations of the use. It shares the parts of the
            // bounds of the capture that its annotations do not change, so a reference to the
            // capture in them, as in the bound of the capture for T extends Box<T>, stays the
            // capture.
            AnnotatedTypeMirror use = new QualifiedCopier().visit(cap);
            use.replaceAnnotations(original.getAnnotationsField());
            return use;
        }

        /**
         * Returns true if {@code typeVar} is a copy of the capture whose bounds are being
         * substituted and its primary annotations differ from those of the capture. Such a copy is
         * the substitute for an annotated reference to a type parameter within its own bound, as
         * {@code @Nullable T} in {@code T extends Comparable<@Nullable T>}.
         *
         * @param typeVar a type variable whose underlying type is that of {@code capture}
         * @param capture a captured type variable
         * @return true if {@code typeVar} is an annotated use of the capture being substituted
         */
        private boolean isAnnotatedUseOfSubstituted(
                AnnotatedTypeVariable typeVar, AnnotatedTypeVariable capture) {
            @SuppressWarnings("interning:not.interned") // reference comparisons of types
            boolean isCopyOfSubstituted = typeVar != capture && capture == substituted;
            return isCopyOfSubstituted
                    && !typeVar.getAnnotationsField().isEmpty()
                    && !AnnotationUtils.areSame(
                            typeVar.getAnnotationsField(), capture.getAnnotationsField());
        }

        /**
         * Returns true if {@code typeVar} is a copy of {@code capture} that was made after {@code
         * capture} was annotated and whose primary annotations differ from those of {@code
         * capture}. Such a copy is the substitute for an annotated use of a type parameter, as
         * {@code @Nullable T} in {@code U extends List<@Nullable T>}; replacing it with the capture
         * would lose the annotations of the use, so it is replaced with a use of the capture with
         * those annotations.
         *
         * <p>The capture whose bounds are being substituted, or a capture that is not annotated
         * yet, does not have its bounds, so no such use can be made of it. That is only the case
         * for a reference to a type parameter in its own bound and for cyclic nested references.
         *
         * <p>A copy that is a direct upper bound of the capture whose bounds are being substituted,
         * as the copy of {@code T} for {@code U extends @NonNull T}, is not such a use either where
         * it occurs in its own bounds, as in the bound {@code Box<T>} of {@code T extends Box<T>}.
         * There it has the annotations of the direct bound only because the copy is recursive, so
         * it is replaced with the capture.
         *
         * @param typeVar a type variable whose underlying type is that of {@code capture}
         * @param capture a captured type variable
         * @return true if {@code typeVar} is replaced with a use of {@code capture} with its
         *     annotations rather than with {@code capture}
         */
        private boolean isAnnotatedUseOfAnnotatedCapture(
                AnnotatedTypeVariable typeVar, AnnotatedTypeVariable capture) {
            @SuppressWarnings("interning:not.interned") // reference comparisons of types
            boolean isCopyOfOther =
                    typeVar != capture && capture != substituted && !isDirectBoundCopy(typeVar);
            return isCopyOfOther
                    && capture.getUpperBoundField() != null
                    && !typeVar.getAnnotationsField().isEmpty()
                    && !AnnotationUtils.areSame(
                            typeVar.getAnnotationsField(), capture.getAnnotationsField());
        }

        /**
         * Returns true if {@code typeVar} is one of {@link #directBoundCopies}, compared by
         * reference.
         *
         * @param typeVar a type variable
         * @return true if {@code typeVar} is one of {@link #directBoundCopies}
         */
        private boolean isDirectBoundCopy(AnnotatedTypeVariable typeVar) {
            for (AnnotatedTypeVariable copy : directBoundCopies) {
                @SuppressWarnings("interning:not.interned") // reference comparison of types
                boolean same = copy == typeVar;
                if (same) {
                    return true;
                }
            }
            return false;
        }

        @SuppressWarnings({
            // The cast type has the qualifiers of the operand, which T need not accept.
            "interning:return.type.incompatible",
            "rlccalledmethods:return.type.incompatible",
            "signature:return.type.incompatible"
        })
        @Override
        protected <T extends AnnotatedTypeMirror> T makeOrReturnCopy(
                T original,
                IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
            AnnotatedTypeMirror copy = originalToCopy.get(original);
            if (copy != null) {
                @SuppressWarnings(
                        "unchecked" // the key-value pairs in originalToCopy are always the same
                // kind of AnnotatedTypeMirror.
                )
                T copyCasted = (T) copy;
                return copyCasted;
            }

            if (original.getKind() == TypeKind.TYPEVAR) {
                AnnotatedTypeMirror captureType =
                        capturedTypeVarToAnnotatedTypeVar.get(
                                ((AnnotatedTypeVariable) original).getUnderlyingType());
                if (captureType != null) {
                    originalToCopy.put(original, captureType);
                    @SuppressWarnings(
                            "unchecked" // the key-value pairs in originalToCopy are always the same
                    // kind of AnnotatedTypeMirror.
                    )
                    T captureTypeCasted = (T) captureType;
                    return captureTypeCasted;
                }
            }
            originalToCopy.put(original, original);
            return original;
        }
    }

    /**
     * Check that a wildcard is an extends wildcard.
     *
     * @param awt the wildcard type
     * @return true if awt is an extends wildcard
     */
    private boolean isExtendsWildcard(AnnotatedWildcardType awt) {
        return awt.getUnderlyingType().getSuperBound() == null;
    }

    /**
     * Returns the utility class for working with {@link Element}s.
     *
     * @return the utility class for working with {@link Element}s
     */
    public final Elements getElementUtils() {
        return this.elements;
    }

    /** Accessor for the tree utilities. */
    public Trees getTreeUtils() {
        return this.trees;
    }

    /**
     * Accessor for the processing environment.
     *
     * @return the processing environment
     */
    public ProcessingEnvironment getProcessingEnv() {
        return this.processingEnv;
    }

    /** Matches addition of a constant. */
    private static final Pattern plusConstant = Pattern.compile(" *\\+ *(-?[0-9]+)$");

    /** Matches subtraction of a constant. */
    private static final Pattern minusConstant = Pattern.compile(" *- *(-?[0-9]+)$");

    /** Matches a string whose only parens are at the beginning and end of the string. */
    private static final Pattern surroundingParensPattern = Pattern.compile("^\\([^()]\\)");

    /**
     * Given an expression, split it into a subexpression and a constant offset. For example:
     *
     * <pre>{@code
     * "a" => <"a", "0">
     * "a + 5" => <"a", "5">
     * "a + -5" => <"a", "-5">
     * "a - 5" => <"a", "-5">
     * }</pre>
     *
     * There are methods that can only take as input an expression that represents a JavaExpression.
     * The purpose of this is to pre-process expressions to make those methods more likely to
     * succeed.
     *
     * @param expression an expression to remove a constant offset from
     * @return a sub-expression and a constant offset. The offset is "0" if this routine is unable
     *     to splite the given expression
     */
    // TODO: generalize.  There is no reason this couldn't handle arbitrary addition and subtraction
    // expressions, given the Index Checker's support for OffsetEquation.  That might even make its
    // implementation simpler.
    public static Pair<String, String> getExpressionAndOffset(String expression) {
        String expr = expression;
        String offset = "0";

        // Is this normalization necessary?
        // Remove surrounding whitespace.
        expr = expr.trim();
        // Remove surrounding parentheses.
        if (surroundingParensPattern.matcher(expr).matches()) {
            expr = expr.substring(1, expr.length() - 2).trim();
        }

        Matcher mPlus = plusConstant.matcher(expr);
        Matcher mMinus = minusConstant.matcher(expr);
        if (mPlus.find()) {
            expr = expr.substring(0, mPlus.start());
            offset = mPlus.group(1);
        } else if (mMinus.find()) {
            expr = expr.substring(0, mMinus.start());
            offset = negateConstant(mMinus.group(1));
        }

        if (offset.equals("-0")) {
            offset = "0";
        }

        expr = expr.intern();
        offset = offset.intern();

        return Pair.of(expr, offset);
    }

    /**
     * Given an expression string, returns its negation.
     *
     * @param constantExpression a string representing an integer constant
     * @return the negation of constantExpression
     */
    // Also see Subsequence.negateString which is similar but more sophisticated.
    public static String negateConstant(String constantExpression) {
        if (constantExpression.startsWith("-")) {
            return constantExpression.substring(1);
        } else {
            if (constantExpression.startsWith("+")) {
                constantExpression = constantExpression.substring(1);
            }
            return "-" + constantExpression;
        }
    }

    /**
     * Returns {@code null} or an annotated type mirror that type argument inference should assume
     * {@code expressionTree} is assigned to.
     *
     * <p>If {@code null} is returned, inference proceeds normally.
     *
     * <p>If a type is returned, then inference assumes that {@code expressionTree} was asigned to
     * it. This biases the inference algorithm toward the annotations in the returned type. In
     * particular, if the annotations on type variables in invariant positions are a super type of
     * the annotations inferred, the super type annotations are chosen.
     *
     * <p>This implementation returns null, but subclasses may override this method to return a
     * type.
     *
     * @param expressionTree an expression which has no assignment context and for which type
     *     arguments need to be inferred
     * @return {@code null} or an annotated type mirror that inferrence should pretend {@code
     *     expressionTree} is assigned to
     */
    public @Nullable AnnotatedTypeMirror getDummyAssignedTo(ExpressionTree expressionTree) {
        return null;
    }

    /**
     * Checks that the annotation {@code am} has the name of {@code annoClass}. Values are ignored.
     *
     * <p>In the end, all annotation comparisons are by name. This method is faster than {@link
     * AnnotationUtils#areSameByClass(AnnotationMirror, Class)} because it caches the name of {@code
     * annoClass} rather than computing it on each invocation of this method.
     *
     * @param am the AnnotationMirror whose class to compare
     * @param annoClass the class to compare
     * @return true if annoclass is the class of am
     */
    public boolean areSameByClass(AnnotationMirror am, Class<? extends Annotation> annoClass) {
        @CanonicalName String name;
        if (shouldCache) {
            @SuppressWarnings("nullness") // assume getCanonicalName returns non-null
            @CanonicalName String cached =
                    annotationClassNames.computeIfAbsent(annoClass, Class::getCanonicalName);
            name = cached;
        } else {
            name = annoClass.getCanonicalName();
        }
        return AnnotationUtils.areSameByName(am, name);
    }

    /**
     * Checks that the collection contains the annotation. Using {@code Collection.contains} does
     * not always work, because it does not use {@link AnnotationUtils#areSame} for comparison.
     *
     * <p>In the end, all annotation comparisons are by name. This method is faster than {@link
     * AnnotationUtils#containsSameByClass(Collection, Class)} because it (actually, its callee)
     * caches the name of {@code annoClass} rather than computing it each time.
     *
     * @param c a collection of AnnotationMirrors
     * @param annoClass the annotation class to search for in c
     * @return true iff c contains an annotation of class annoClass, according to {@link
     *     #areSameByClass}
     */
    public boolean containsSameByClass(
            Collection<? extends AnnotationMirror> c, Class<? extends Annotation> annoClass) {
        return getAnnotationByClass(c, annoClass) != null;
    }

    /**
     * Returns the AnnotationMirror in {@code c} that has class {@code annoClass}.
     *
     * <p>This method is faster than {@link AnnotationUtils#getAnnotationByClass(Collection, Class)}
     * because it (actually, its callee) caches the name of the class rather than computing it each
     * time.
     *
     * @param c a collection of AnnotationMirrors
     * @param annoClass the class to search for in c
     * @return an AnnotationMirror with class {@code annoClass} iff c contains one, according to
     *     areSameByClass; otherwise, {@code null}
     */
    public @Nullable AnnotationMirror getAnnotationByClass(
            Collection<? extends AnnotationMirror> c, Class<? extends Annotation> annoClass) {
        for (AnnotationMirror an : c) {
            if (areSameByClass(an, annoClass)) {
                return an;
            }
        }
        return null;
    }

    /* NO-AFU
     * Changes the type of {@code rhsATM} when being assigned to a field, for use by whole-program
     * inference. The default implementation does nothing.
     *
     * @param lhsTree the tree for the field whose type will be changed
     * @param element the element for the field whose type will be changed
     * @param fieldName the name of the field whose type will be changed
     * @param rhsATM the type of the expression being assigned to the field, which is side-effected
     *     by this method
     */
    /* NO-AFU
    public void wpiAdjustForUpdateField(
            Tree lhsTree, Element element, String fieldName, AnnotatedTypeMirror rhsATM) {}
    */

    /* NO-AFU
     * Changes the type of {@code rhsATM} when being assigned to anything other than a field, for
     * use by whole-program inference. The default implementation does nothing.
     *
     * @param rhsATM the type of the rhs of the pseudo-assignment, which is side-effected by this
     *     method
     */
    /* NO-AFU
    public void wpiAdjustForUpdateNonField(AnnotatedTypeMirror rhsATM) {}
    */

    /* NO-AFU
     * Returns whether whole-program inference should infer types for receiver expressions. For some
     * type systems, such as nullness, it doesn't make sense for WPI to do inference on receivers.
     *
     * @return true if WPI should infer types for method receiver parameters, false otherwise
     */
    /* NO-AFU
    public boolean wpiShouldInferTypesForReceivers() {
      return true;
    }
    */

    /* NO-AFU
     * Side-effects the method or constructor annotations to make any desired changes before writing
     * to an annotation file.
     *
     * @param className the class that contains the method, for diagnostics only
     * @param methodAnnos the method or constructor annotations to modify
     */
    /* NO-AFU
    public void wpiPrepareMethodForWriting(String className, AMethod methodAnnos) {
      // This implementation does nothing.
    }
    */

    /* NO-AFU
     * Side-effects the method or constructor annotations to make any desired changes before writing
     * to an ajava file.
     *
     * <p>Overriding implementations should call {@code super.wpiPrepareMethodForWriting()}.
     *
     * @param methodAnnos the method or constructor annotations to modify
     * @param inSupertypes the method or constructor annotations for all overridden methods; not
     *     side-effected
     * @param inSubtypes the method or constructor annotations for all overriding methods; not
     *     side-effected
     */
    /* NO-AFU
    public void wpiPrepareMethodForWriting(
        WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos methodAnnos,
        Collection<WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos> inSupertypes,
        Collection<WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos> inSubtypes) {
      Map<String, InferredDeclared> precondMap = methodAnnos.getPreconditions();
      Map<String, InferredDeclared> postcondMap = methodAnnos.getPostconditions();
      String className = methodAnnos.className;
      String methodName = methodAnnos.declaration.getName().toString();
      for (WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos inSupertype :
          inSupertypes) {
        // methodName and otherMethodName are usually the same, but not for constructors.
        String otherMethodName = inSupertype.declaration.getName().toString();
        makeConditionConsistentWithOtherMethod(
            methodName,
            otherMethodName,
            className,
            inSupertype.className,
            precondMap,
            inSupertype,
            true,
            true);
        makeConditionConsistentWithOtherMethod(
            methodName,
            otherMethodName,
            className,
            inSupertype.className,
            postcondMap,
            inSupertype,
            false,
            true);
      }
      for (WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos inSubtype : inSubtypes) {
        // methodName and otherMethodName are usually the same, but not for constructors.
        String otherMethodName = inSubtype.declaration.getName().toString();
        makeConditionConsistentWithOtherMethod(
            methodName,
            otherMethodName,
            className,
            inSubtype.className,
            precondMap,
            inSubtype,
            true,
            false);
        makeConditionConsistentWithOtherMethod(
            methodName,
            otherMethodName,
            className,
            inSubtype.className,
            postcondMap,
            inSubtype,
            false,
            false);
      }
    }
    */

    /* NO-AFU
     * Performs side effects to make {@code conditionMap} obey behavioral subtyping constraints with
     * {@code otherDeclAnnos}, that is, postconditions must be at least as strong as the postcondition
     * on the superclass, and preconditions must be at most as strong as the condition on the
     * superclass.
     *
     * <p>Overriding implementations should call {@code
     * super.makeConditionConsistentWithOtherMethod()}.
     *
     * @param methodName the method name, for diagnostics only
     * @param otherMethodName the other method name, for diagnostics only
     * @param className the class containing the method
     * @param otherClassName the class containing the other method, for diagnostics only
     * @param conditionMap pre- or post-condition annotations on a method M; may be side-effected
     * @param otherDeclAnnos annotations on a method that M overrides or that overrides M; that is, on
     *     a method in the same "method family" as M; may be side-effected
     * @param isPrecondition true if the annotations are pre-condition annotations, false if they are
     *     post-condition annotations
     * @param otherIsSupertype true if {@code otherDeclAnnos} are on a supertype; false if they are on
     *     a subtype
     */
    /* NO-AFU
    protected void makeConditionConsistentWithOtherMethod(
        String methodName,
        String otherMethodName,
        String className,
        String otherClassName,
        Map<String, InferredDeclared> conditionMap,
        WholeProgramInferenceJavaParserStorage.CallableDeclarationAnnos otherDeclAnnos,
        boolean isPrecondition,
        boolean otherIsSupertype) {
      for (Map.Entry<String, InferredDeclared> entry : conditionMap.entrySet()) {
        String expr = entry.getKey();
        InferredDeclared pair = entry.getValue();
        AnnotatedTypeMirror inferredType = pair.inferred;
        AnnotatedTypeMirror declaredType = pair.declared;
        if (otherIsSupertype ? isPrecondition : !isPrecondition) {
          // other is a supertype & compare preconditions, or
          // other is a subtype & compare postconditions.
          Map<String, InferredDeclared> otherConditionMap =
              isPrecondition ? otherDeclAnnos.getPreconditions() : otherDeclAnnos.getPostconditions();
          // TODO: Complete support for "every expression" conditions, then remove the
          // `!otherConditionMap.containsKey(expr)` test.
          // If a condition map contains the key "every expression", that means that inference
          // completed without inferring any conditions of that type.  For example, if no
          // @EnsuresCalledMethods was inferred for any expression, the map would contain the
          // key "every expression", which is not a legal Java expression.
          if (otherConditionMap.containsKey("every expression")
              || !otherConditionMap.containsKey(expr)) {
            // `otherInferredType` was inferred to be the top type.
            // Put the top type on `inferredType`.
            inferredType.replaceAnnotations(declaredType.getAnnotationsField());
          } else {
            AnnotatedTypeMirror otherInferredType =
                isPrecondition
                    ? otherDeclAnnos.getPreconditionsForExpression(
                        className, methodName, expr, declaredType, this)
                    : otherDeclAnnos.getPostconditionsForExpression(
                        className, methodName, expr, declaredType, this);
            this.getWholeProgramInference().updateAtmWithLub(inferredType, otherInferredType);
          }
        }
      }
    }
    */

    /**
     * Returns every declaration annotation named {@code annoName} on {@code elt}: the one declared
     * on it (including via a stub file or inheritance), if any, together with one for each of its
     * declaration annotations that is an alias for {@code annoName}.
     *
     * <p>{@link #getDeclAnnotation(Element, Class)} cannot serve this purpose: it returns a single
     * annotation and prefers a written annotation over an alias, so an explicit annotation hides an
     * aliased one that should also apply. For example, on a class annotated
     * {@code @AnnotatedFor("index") @NullMarked}, {@code getDeclAnnotation(elt,
     * AnnotatedFor.class)} returns only {@code @AnnotatedFor("index")}, and the class would not be
     * checked for nullness even though {@code @NullMarked} aliases to an {@code @AnnotatedFor} for
     * it. This method returns both.
     *
     * <p>It also unpacks the annotation's {@code @Repeatable} container, whose name and {@code
     * value} element the caller supplies, since neither can be derived from {@code annoName}: when
     * two or more are written at one location, javac exposes only the container, not the individual
     * mirrors.
     *
     * @param elt an element
     * @param annoName the fully-qualified name of the declaration annotation to look for
     * @param listName the fully-qualified name of {@code annoName}'s {@code @Repeatable} container
     * @param listValueElement the container's {@code value} element, or null if the container type
     *     is not on the classpath, in which case the annotation cannot have been repeated
     * @return an unmodifiable set of the annotations named {@code annoName} on {@code elt},
     *     written, aliased, or repeated; may be empty
     */
    private AnnotationMirrorSet getAllDeclAnnotations(
            Element elt,
            @FullyQualifiedName String annoName,
            @FullyQualifiedName String listName,
            @Nullable ExecutableElement listValueElement) {
        AnnotationMirrorSet declAnnos = getDeclAnnotations(elt);
        Map<@FullyQualifiedName String, AnnotationMirror> aliases = declAliases.get(annoName);
        Map<@FullyQualifiedName String, AnnotationMirror> listAliases =
                listValueElement == null ? null : declAliases.get(listName);
        // One pass handles the annotation and its @Repeatable container together.  Looking the
        // container up separately, with getDeclAnnotation, would walk declAnnos a second and third
        // time -- once for its name and once for its aliases -- and recompute each mirror's name;
        // this runs for every class and every method.
        // Allocate only if a match is actually found: most elements have none, and this can run
        // for every element that might produce a warning.
        AnnotationMirrorSet result = null;
        for (int i = 0, n = declAnnos.size(); i < n; ++i) {
            AnnotationMirror am = declAnnos.get(i);
            @FullyQualifiedName String amName = AnnotationUtils.annotationName(am);
            // Unlike getDeclAnnotation, do not stop at the first match: a written annotation and
            // an aliased one must both be collected.
            AnnotationMirror match =
                    amName.equals(annoName) ? am : (aliases == null ? null : aliases.get(amName));
            if (match != null) {
                if (result == null) {
                    result = new AnnotationMirrorSet();
                }
                result.add(match);
                continue;
            }
            if (listValueElement == null) {
                continue;
            }
            AnnotationMirror listAnno =
                    amName.equals(listName)
                            ? am
                            : (listAliases == null ? null : listAliases.get(amName));
            if (listAnno != null) {
                List<AnnotationMirror> repeated =
                        AnnotationUtils.getElementValueArray(
                                listAnno, listValueElement, AnnotationMirror.class);
                if (!repeated.isEmpty()) {
                    if (result == null) {
                        result = new AnnotationMirrorSet();
                    }
                    result.addAll(repeated);
                }
            }
        }
        return result == null ? AnnotationMirrorSet.emptySet() : result.makeUnmodifiable();
    }

    /**
     * Returns every {@link AnnotatedFor} annotation on {@code elt}: each one written on it (there
     * may be more than one, since {@code @AnnotatedFor} is {@code @Repeatable}), together with one
     * for each of its declaration annotations that is an alias for {@link AnnotatedFor}.
     *
     * <p>See {@link #getAllDeclAnnotations}, which does the work, for why a plain {@link
     * #getDeclAnnotation} call does not suffice.
     *
     * @param elt an element
     * @return an unmodifiable set of the {@link AnnotatedFor} annotations on {@code elt}; may be
     *     empty
     */
    public AnnotationMirrorSet getAnnotatedForAnnotations(Element elt) {
        return getAllDeclAnnotations(
                elt, ANNOTATED_FOR_NAME, ANNOTATED_FOR_LIST_NAME, annotatedForListValueElement);
    }

    /**
     * Returns every {@link UnannotatedFor} annotation on {@code elt}: each one written on it (there
     * may be more than one, since {@code @UnannotatedFor} is {@code @Repeatable}), together with
     * one for each of its declaration annotations that is an alias for {@link UnannotatedFor}.
     *
     * <p>The {@code @UnannotatedFor} counterpart of {@link #getAnnotatedForAnnotations}.
     *
     * @param elt an element
     * @return an unmodifiable set of the {@link UnannotatedFor} annotations on {@code elt}; may be
     *     empty
     */
    public AnnotationMirrorSet getUnannotatedForAnnotations(Element elt) {
        // If @UnannotatedFor is not on the classpath, no element can carry it or an alias for it,
        // and its null List element makes the lookup return an empty set.
        return getAllDeclAnnotations(
                elt,
                UNANNOTATED_FOR_NAME,
                UNANNOTATED_FOR_LIST_NAME,
                unannotatedForListValueElement);
    }

    /**
     * Returns every {@link DefaultQualifier} annotation that applies to {@code elt}'s own
     * declaration, in source order: each one written on it (there may be more than one, since
     * {@code @DefaultQualifier} is {@code @Repeatable}), plus one for each of its declaration
     * annotations that is an alias for {@code @DefaultQualifier} or for
     * {@code @DefaultQualifier.List}.
     *
     * <p>Order is significant, unlike for {@link #getAnnotatedForAnnotations}: two
     * {@code @DefaultQualifier} annotations can set the same {@link
     * org.checkerframework.framework.qual.TypeUseLocation} in the same qualifier hierarchy to
     * different qualifiers, and only one of them can win. {@link
     * org.checkerframework.framework.util.defaults.QualifierDefaults}, the only caller, keeps the
     * first and reports the rest as conflicts, so this returns an ordered {@link List} rather than
     * an {@link AnnotationMirrorSet}.
     *
     * <p>The order is that of {@link #getDeclAnnotations}, which for {@code elt}'s own annotations
     * is the source order that {@code javac} reports. Three consequences:
     *
     * <ul>
     *   <li>An aliasing annotation contributes its target {@code @DefaultQualifier} at the aliasing
     *       annotation's own position. For example, {@code @NullMarked} aliases to
     *       {@code @DefaultQualifier(NonNull.class, locations = UPPER_BOUND)}, so writing
     *       {@code @NullMarked} before or after a {@code @DefaultQualifier} decides which of the
     *       two wins.
     *   <li>Two or more written {@code @DefaultQualifier}s are reported by javac as a single
     *       {@code @DefaultQualifier.List} positioned where the first of them was written, and its
     *       {@code value()} array is in source order; this expands that container in place, so the
     *       result is still in source order.
     *   <li>Annotations contributed by a stub or ajava file, and annotations inherited from a
     *       supertype or an overridden method, are appended by {@link #getDeclAnnotations} after
     *       {@code elt}'s own, so they come last here and lose a conflict against an annotation
     *       written on {@code elt} itself. (Neither {@code @DefaultQualifier} nor
     *       {@code @DefaultQualifier.List} is {@code @Inherited}, so today only a stub or ajava
     *       file can reach this case; {@code @Inherited} annotations are the one kind that {@code
     *       Elements.getAllAnnotationMirrors} places <i>before</i> the element's own, which would
     *       invert this precedence.)
     * </ul>
     *
     * @param elt an element
     * @return an unmodifiable list, in source order, of the {@code @DefaultQualifier} annotations
     *     that apply to {@code elt}'s own declaration; may be empty
     */
    public List<AnnotationMirror> getDefaultQualifierAnnotations(Element elt) {
        AnnotationMirrorSet declAnnos = getDeclAnnotations(elt);
        Map<@FullyQualifiedName String, AnnotationMirror> singleAliases =
                declAliases.get(DEFAULT_QUALIFIER_NAME);
        Map<@FullyQualifiedName String, AnnotationMirror> listAliases =
                declAliases.get(DEFAULT_QUALIFIER_LIST_NAME);
        // Allocate only if a match is actually found: the overwhelming majority of elements have
        // no @DefaultQualifier at all, and this runs on the QualifierDefaults cache-miss path for
        // a large fraction of elements.
        List<AnnotationMirror> result = null;
        for (int i = 0, n = declAnnos.size(); i < n; ++i) {
            AnnotationMirror am = declAnnos.get(i);
            @FullyQualifiedName String amName = AnnotationUtils.annotationName(am);
            // Unlike getDeclAnnotation, do not stop at the first match: a written annotation and
            // an aliased one must both be collected, in the order they appear.
            AnnotationMirror single =
                    amName.equals(DEFAULT_QUALIFIER_NAME)
                            ? am
                            : (singleAliases == null ? null : singleAliases.get(amName));
            if (single != null) {
                if (result == null) {
                    result = new ArrayList<>(2);
                }
                result.add(single);
                continue;
            }
            AnnotationMirror listAnno =
                    amName.equals(DEFAULT_QUALIFIER_LIST_NAME)
                            ? am
                            : (listAliases == null ? null : listAliases.get(amName));
            if (listAnno != null) {
                List<AnnotationMirror> repeated =
                        AnnotationUtils.getElementValueArray(
                                listAnno, defaultQualifierListValueElement, AnnotationMirror.class);
                if (!repeated.isEmpty()) {
                    if (result == null) {
                        result = new ArrayList<>(repeated.size());
                    }
                    result.addAll(repeated);
                }
            }
        }
        return result == null ? Collections.emptyList() : Collections.unmodifiableList(result);
    }

    /**
     * Does {@code annotatedForAnno}, which is an {@link
     * org.checkerframework.framework.qual.AnnotatedFor} annotation written on a package, also apply
     * to subpackages of that package?
     *
     * @param annotatedForAnno an {@link AnnotatedFor} annotation written on a package
     * @return whether {@code annotatedForAnno} applies to subpackages
     */
    public boolean doesAnnotatedForApplyToSubpackages(AnnotationMirror annotatedForAnno) {
        return AnnotationUtils.appliesToSubpackages(
                annotatedForAnno, annotatedForApplyToSubpackagesElement);
    }

    /**
     * Does {@code unannotatedForAnno}, which is an {@link UnannotatedFor} annotation written on a
     * package, also apply to subpackages of that package?
     *
     * @param unannotatedForAnno an {@link UnannotatedFor} annotation written on a package
     * @return whether {@code unannotatedForAnno} applies to subpackages
     */
    public boolean doesUnannotatedForApplyToSubpackages(AnnotationMirror unannotatedForAnno) {
        return AnnotationUtils.appliesToSubpackages(
                unannotatedForAnno, unannotatedForApplyToSubpackagesElement);
    }

    /**
     * Does {@code annotatedForAnno}, which is an {@link
     * org.checkerframework.framework.qual.AnnotatedFor} annotation, apply to this checker?
     *
     * @param annotatedForAnno an {@link AnnotatedFor} annotation
     * @return true if {@code annotatedForAnno} applies to this checker
     */
    public boolean doesAnnotatedForApplyToThisChecker(AnnotationMirror annotatedForAnno) {
        return appliesToThisChecker(annotatedForAnno, annotatedForValueElement);
    }

    /**
     * Does {@code unannotatedForAnno}, which is an {@link UnannotatedFor} annotation, apply to this
     * checker?
     *
     * @param unannotatedForAnno an {@link UnannotatedFor} annotation
     * @return whether {@code unannotatedForAnno} applies to this checker
     */
    public boolean doesUnannotatedForApplyToThisChecker(AnnotationMirror unannotatedForAnno) {
        return appliesToThisChecker(unannotatedForAnno, unannotatedForValueElement);
    }

    /**
     * Does {@code anno} apply to this checker, because its {@code checkerNamesElement} names this
     * checker or an upstream checker? Both {@link AnnotatedFor} and {@link UnannotatedFor} take
     * such a list of checker names.
     *
     * @param anno an annotation whose {@code checkerNamesElement} is an array of checker names
     * @param checkerNamesElement the element of {@code anno} whose value is an array of checker
     *     names, or null if {@code anno}'s type is not on the classpath, in which case nothing can
     *     be annotated with it
     * @return whether {@code anno} applies to this checker or an upstream checker
     */
    private boolean appliesToThisChecker(
            AnnotationMirror anno, @Nullable ExecutableElement checkerNamesElement) {
        if (checkerNamesElement == null) {
            return false;
        }
        List<String> checkerNames =
                AnnotationUtils.getElementValueArray(anno, checkerNamesElement, String.class);
        List<@FullyQualifiedName String> upstreamCheckerNames = checker.getUpstreamCheckerNames();
        for (String checkerName : checkerNames) {
            if (upstreamCheckerNames.contains(checkerName)
                    || CheckerMain.matchesFullyQualifiedProcessor(
                            checkerName, upstreamCheckerNames, true)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the {@code @AnnotatedFor} that applies to this checker on {@code elt} is
     * written before the {@code @UnannotatedFor} that also applies to it.
     *
     * <p>Call this only for an element that carries both; it decides which one wins. The two
     * contradict each other, and resolving that by source order is what {@code @DefaultQualifier}
     * does for the same situation, which matters because one annotation can supply both kinds at
     * once: JSpecify's {@code @NullUnmarked} aliases to an {@code @UnannotatedFor} and to a
     * {@code @DefaultQualifier}. Were the two halves resolved by different rules, writing
     * {@code @NullUnmarked @NullMarked} would leave the declaration in scope for checking while its
     * upper-bound default came from the annotation that lost, a state neither annotation produces
     * on its own.
     *
     * <p>The order is that of {@link #getDeclAnnotations}, which for {@code elt}'s own annotations
     * is the source order that {@code javac} reports; an aliasing annotation contributes at its own
     * position, and a {@code @Repeatable} container at the position of the first repeat.
     *
     * @param elt an element carrying an applicable {@code @AnnotatedFor} and an applicable
     *     {@code @UnannotatedFor}
     * @return true if the {@code @AnnotatedFor} comes first
     */
    public boolean annotatedForPrecedesUnannotatedFor(Element elt) {
        AnnotationMirrorSet declAnnos = getDeclAnnotations(elt);
        for (int i = 0, n = declAnnos.size(); i < n; ++i) {
            AnnotationMirror am = declAnnos.get(i);
            @FullyQualifiedName String amName = AnnotationUtils.annotationName(am);
            if (contributesApplicableCheckerNames(
                    am,
                    amName,
                    ANNOTATED_FOR_NAME,
                    ANNOTATED_FOR_LIST_NAME,
                    annotatedForListValueElement,
                    annotatedForValueElement)) {
                return true;
            }
            if (contributesApplicableCheckerNames(
                    am,
                    amName,
                    UNANNOTATED_FOR_NAME,
                    UNANNOTATED_FOR_LIST_NAME,
                    unannotatedForListValueElement,
                    unannotatedForValueElement)) {
                return false;
            }
        }
        // Unreachable for an element that carries both, which is this method's contract.  Keep the
        // historical resolution, under which @AnnotatedFor won, for any caller that violates it.
        return true;
    }

    /**
     * Returns true if {@code am} is, aliases to, or is a {@code @Repeatable} container of, an
     * annotation named {@code annoName} whose checker names apply to this checker.
     *
     * @param am a declaration annotation on some element
     * @param amName {@code am}'s fully-qualified name, which the caller has already computed
     * @param annoName the fully-qualified name of the annotation to look for
     * @param listName the fully-qualified name of {@code annoName}'s {@code @Repeatable} container
     * @param listValueElement the container's {@code value} element, or null if the container type
     *     is not on the classpath
     * @param valueElement {@code annoName}'s element holding the checker names, or null if its type
     *     is not on the classpath
     * @return true if {@code am} contributes such an annotation
     */
    private boolean contributesApplicableCheckerNames(
            AnnotationMirror am,
            @FullyQualifiedName String amName,
            @FullyQualifiedName String annoName,
            @FullyQualifiedName String listName,
            @Nullable ExecutableElement listValueElement,
            @Nullable ExecutableElement valueElement) {
        Map<@FullyQualifiedName String, AnnotationMirror> aliases = declAliases.get(annoName);
        AnnotationMirror single =
                amName.equals(annoName) ? am : (aliases == null ? null : aliases.get(amName));
        if (single != null) {
            return appliesToThisChecker(single, valueElement);
        }
        if (listValueElement == null) {
            return false;
        }
        Map<@FullyQualifiedName String, AnnotationMirror> listAliases = declAliases.get(listName);
        AnnotationMirror listAnno =
                amName.equals(listName)
                        ? am
                        : (listAliases == null ? null : listAliases.get(amName));
        if (listAnno == null) {
            return false;
        }
        for (AnnotationMirror repeated :
                AnnotationUtils.getElementValueArray(
                        listAnno, listValueElement, AnnotationMirror.class)) {
            if (appliesToThisChecker(repeated, valueElement)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the {@code expression} field/element of the given contract annotation.
     *
     * @param contractAnno a {@link RequiresQualifier}, {@link EnsuresQualifier}, or {@link
     *     EnsuresQualifier}
     * @return the {@code expression} field/element of the given annotation
     */
    public List<String> getContractExpressions(AnnotationMirror contractAnno) {
        DeclaredType annoType = contractAnno.getAnnotationType();
        if (types.isSameType(annoType, requiresQualifierTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractAnno, requiresQualifierExpressionElement, String.class);
        } else if (types.isSameType(annoType, ensuresQualifierTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractAnno, ensuresQualifierExpressionElement, String.class);
        } else if (types.isSameType(annoType, ensuresQualifierIfTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractAnno, ensuresQualifierIfExpressionElement, String.class);
        } else {
            throw new BugInCF("Not a contract annotation: " + contractAnno);
        }
    }

    /**
     * Returns the {@code value} field/element of the given contract list annotation.
     *
     * @param contractListAnno a {@link org.checkerframework.framework.qual.RequiresQualifier.List
     *     RequiresQualifier.List}, {@link org.checkerframework.framework.qual.EnsuresQualifier.List
     *     EnsuresQualifier.List}, or {@link
     *     org.checkerframework.framework.qual.EnsuresQualifierIf.List EnsuresQualifierIf.List}
     * @return the {@code value} field/element of the given annotation
     */
    public List<AnnotationMirror> getContractListValues(AnnotationMirror contractListAnno) {
        DeclaredType annoType = contractListAnno.getAnnotationType();
        if (types.isSameType(annoType, requiresQualifierListTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractListAnno, requiresQualifierListValueElement, AnnotationMirror.class);
        } else if (types.isSameType(annoType, ensuresQualifierListTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractListAnno, ensuresQualifierListValueElement, AnnotationMirror.class);
        } else if (types.isSameType(annoType, ensuresQualifierIfListTM)) {
            return AnnotationUtils.getElementValueArray(
                    contractListAnno, ensuresQualifierIfListValueElement, AnnotationMirror.class);
        } else {
            throw new BugInCF("Not a contract list annotation: " + contractListAnno);
        }
    }

    /**
     * Returns true if the type is immutable. Subclasses can override this method to add types that
     * are mutable, but the annotated type of an object is immutable.
     *
     * @param type type to test
     * @return true if the type is immutable
     */
    public boolean isImmutable(TypeMirror type) {
        return TypesUtils.isImmutableTypeInJdk(type);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A subclass can override this method to accept a method whose side effects do not matter to
     * its type system. See {@link #hasNoVisibleSideEffects}.
     */
    @Override
    public boolean isSideEffectFree(ExecutableElement methodElement) {
        return hasNoVisibleSideEffects(methodElement);
    }

    /**
     * Returns true if the given method has no visible side effects, as defined by {@link
     * org.checkerframework.dataflow.qual.SideEffectFree}, according to its annotations and the
     * command-line options. Unlike {@link #isSideEffectFree}, this does not depend on the type
     * system.
     *
     * @param methodElement a method
     * @return true if the method has no visible side effects
     */
    public final boolean hasNoVisibleSideEffects(ExecutableElement methodElement) {
        if (assumeSideEffectFree || (assumePureGetters && ElementUtils.isGetter(methodElement))) {
            return true;
        }
        if (ElementUtils.isRecordAccessor(methodElement)
                && ElementUtils.isAutoGeneratedRecordMember(methodElement)) {
            return true;
        }
        for (AnnotationMirror anno : getDeclAnnotations(methodElement)) {
            if (areSameByClass(anno, org.checkerframework.dataflow.qual.SideEffectFree.class)
                    || areSameByClass(anno, org.checkerframework.dataflow.qual.Pure.class)
                    || areSameByClass(anno, org.jmlspecs.annotation.Pure.class)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isDeterministic(ExecutableElement methodElement) {
        if (assumeDeterministic || (assumePureGetters && ElementUtils.isGetter(methodElement))) {
            return true;
        }
        if (ElementUtils.isRecordAccessor(methodElement)
                && ElementUtils.isAutoGeneratedRecordMember(methodElement)) {
            return true;
        }
        for (AnnotationMirror anno : getDeclAnnotations(methodElement)) {
            if (areSameByClass(anno, org.checkerframework.dataflow.qual.Deterministic.class)
                    || areSameByClass(anno, org.checkerframework.dataflow.qual.Pure.class)
                    || areSameByClass(anno, org.jmlspecs.annotation.Pure.class)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A scanner that maps symbols to their declaration trees and populates {@link
     * #elementToTreeCache}.
     *
     * <p>This scanner is used to look up trees for variables, methods, and classes within an
     * enclosing scope (such as a method or a class) rather than scanning the entire compilation
     * unit, which would be much more expensive.
     */
    private class DeclarationScanner extends com.sun.source.util.TreeScanner<Void, Void> {
        /** Create a DeclarationScanner. */
        DeclarationScanner() {}

        @Override
        public Void visitVariable(VariableTree node, Void p) {
            com.sun.tools.javac.code.Symbol sym =
                    ((com.sun.tools.javac.tree.JCTree.JCVariableDecl) node).sym;
            if (sym != null) {
                elementToTreeCache.put(sym, node);
            }
            return super.visitVariable(node, p);
        }

        @Override
        public Void visitMethod(MethodTree node, Void p) {
            com.sun.tools.javac.code.Symbol sym =
                    ((com.sun.tools.javac.tree.JCTree.JCMethodDecl) node).sym;
            if (sym != null) {
                elementToTreeCache.put(sym, node);
            }
            return super.visitMethod(node, p);
        }

        @Override
        public Void visitClass(ClassTree node, Void p) {
            com.sun.tools.javac.code.Symbol sym =
                    ((com.sun.tools.javac.tree.JCTree.JCClassDecl) node).sym;
            if (sym != null) {
                elementToTreeCache.put(sym, node);
            }
            return super.visitClass(node, p);
        }
    }
}
