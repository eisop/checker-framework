package org.checkerframework.framework.source;

import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableSet;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import com.sun.tools.javac.code.Source;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.tree.JCTree;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.DiagnosticSource;
import com.sun.tools.javac.util.JCDiagnostic.DiagnosticPosition;
import com.sun.tools.javac.util.Log;
import com.sun.tools.javac.util.Position;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.formatter.qual.FormatMethod;
import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.interning.qual.InternedDistinct;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.checkerframework.checker.signature.qual.FullyQualifiedName;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.reflection.MethodValChecker;
import org.checkerframework.framework.qual.AnnotatedFor;
import org.checkerframework.framework.qual.RelevantJavaTypes;
import org.checkerframework.framework.qual.StubFiles;
import org.checkerframework.framework.qual.TypeUseLocation;
import org.checkerframework.framework.qual.UnannotatedFor;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.util.OptionConfiguration;
import org.checkerframework.framework.util.TreePathCacher;
import org.checkerframework.javacutil.AbstractTypeProcessor;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.SystemUtil;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeSystemError;
import org.checkerframework.javacutil.UserError;
import org.plumelib.util.ArrayMap;
import org.plumelib.util.ArraySet;
import org.plumelib.util.MapsP;
import org.plumelib.util.SystemPlume;
import org.plumelib.util.UtilPlume;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.CodeSource;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

// import io.github.classgraph.ClassGraph;

/**
 * An abstract annotation processor designed for implementing a source-file checker as an annotation
 * processor (a compiler plug-in). It provides an interface to {@code javac}'s annotation processing
 * API, routines for error reporting via the JSR 199 compiler API, and an implementation for using a
 * {@link SourceVisitor} to perform the type-checking.
 *
 * <p>Most type-checker plug-ins should extend {@link BaseTypeChecker}, instead of this class. Only
 * checkers that require annotated types but not subtype checking (e.g. for testing purposes) should
 * extend this. Non-type checkers (e.g. for enforcing coding styles) may extend {@link
 * AbstractProcessor} (or even this class).
 */
@SupportedOptions({
    // When adding a new standard option:
    // 1. Add a brief blurb here about the use case
    //    and a pointer to one prominent use of the option.
    // 2. Update the Checker Framework manual:
    //     * docs/manual/introduction.tex contains a list of all options,
    //       which should be in the same order as this source code file.
    //     * a specific section should contain a detailed discussion.
    // 3. Read an on/off option with `getBooleanOption`, which reports an invalid value.  If the
    //    option is not read in every compilation, for example only when a message is printed or
    //    after `||`, also add it to OPTIONS_READ_LATE, so that an invalid value is always reported.
    //    Read an option that takes a value with `getOption`.

    //
    // Unsound checking: ignore some errors
    //

    // A comma-separated list of warnings to suppress
    // org.checkerframework.framework.source.SourceChecker.createSuppressWarnings
    "suppressWarnings",

    // Set inclusion/exclusion of type uses, definitions, or files.
    // org.checkerframework.framework.source.SourceChecker.shouldSkipUses and similar
    "skipUses",
    "onlyUses",
    "skipDefs",
    "onlyDefs",
    "skipFiles",
    "onlyFiles",

    // Suppress all errors and warnings for code outside the scope of a corresponding
    // `@AnnotatedFor` annotation.
    // Note that the `@AnnotatedFor` annotation must include the checker's name to enable warnings
    // from that checker.
    // For example, use `@AnnotatedFor("nullness")` for the Nullness Checker.
    // This flag only suppresses warnings, compared to
    // `-AuseConservativeDefaultsForUncheckedCode=source`, which also applies conservative defaults
    // for code outside the scope of an `@AnnotatedFor` annotation.
    // NullAway has a similar flag: `-XepOpt:NullAway:OnlyNullMarked=true` configures NullAway to
    // only issue errors for code inside the scope of `@NullMarked` annotations.
    // See
    // https://github.com/uber/NullAway/wiki/Configuration#only-nullmarked-version-0123-and-after.
    // org.checkerframework.framework.source.SourceChecker.isElementAnnotatedForThisCheckerOrUpstreamChecker
    "onlyAnnotatedFor",

    // Unsoundly assume all methods have no side effects, are deterministic, or both.
    "assumeSideEffectFree",
    "assumeDeterministic",
    "assumePure",
    // Unsoundly assume getter methods have no side effects and are deterministic.
    "assumePureGetters",

    // Whether to assume that assertions are enabled at run time: "enabled", "disabled", or
    // "neither" (the default), in which case both cases are accounted for.
    // org.checkerframework.framework.source.SourceChecker.getAssumeAssertions
    "assumeAssertions",

    // Deprecated aliases for "assumeAssertions=enabled" and "assumeAssertions=disabled".  Passing
    // one warns and is honored; they will be removed in a future release.
    // org.checkerframework.framework.source.SourceChecker.validateAssumeAssertionsOption
    "assumeAssertionsAreEnabled",
    "assumeAssertionsAreDisabled",

    // Whether to ignore all subtype tests for type arguments that
    // were inferred for a raw type. Defaults to true.
    // org.checkerframework.framework.type.TypeHierarchy.isSubtypeTypeArguments
    "ignoreRawTypeArguments",

    // Do not validate meta-annotation @TargetLocations
    "ignoreTargetLocations",

    // Do not check dead (unreachable) code: literal-condition branches such as `if (false)`,
    // and code that dataflow determines can never be reached (such as a catch block for an
    // exception type the try block can never throw).
    // org.checkerframework.common.basetype.BaseTypeVisitor.scan
    // org.checkerframework.common.basetype.BaseTypeVisitor.visitIf
    "ignoreDeadCode",

    // Treat checker errors as warnings
    // org.checkerframework.framework.source.SourceChecker.report
    "warns",

    //
    // More sound (strict checking): enable errors that are disabled by default
    //

    // The next ones *increase* rather than *decrease* soundness.  They will eventually be replaced
    // by their complements (except -AconcurrentSemantics) and moved into the above section.

    // TODO: Checking of bodies of @SideEffectFree, @Deterministic, and
    // @Pure methods is temporarily disabled unless -AcheckPurityAnnotations is
    // supplied on the command line.
    // Re-enable it after making the analysis more precise.
    // org.checkerframework.common.basetype.BaseTypeVisitor.visitMethod(MethodTree, Void)
    "checkPurityAnnotations",

    // TODO: Temporary option to make array subtyping invariant,
    // which will be the new default soon.
    "invariantArrays",

    // TODO:  Temporary option to make casts stricter, in particular when
    // casting to an array or generic type. This will be the new default soon.
    "checkCastElementType",

    // Warn about conflicting declaration annotations on elements read from bytecode.
    // org.checkerframework.framework.util.defaults.QualifierDefaults
    "warnBytecodeConflicts",

    // Whether to type check the enclosing expression of an inner class instantiation.
    "checkEnclosingExpr",

    // Whether to use conservative defaults for bytecode and/or source code.
    // This option takes arguments "source" and/or "bytecode".
    // The default is "-source,-bytecode" (eventually this will be changed to "-source,bytecode").
    // Note, in source code, conservative defaults are never
    // applied to code in the scope of an @AnnotatedFor.
    // See the "Compiling partially-annotated libraries" and
    // "Default qualifiers for \<.class> files (conservative library defaults)"
    // sections in the manual for more details.
    // -AonlyAnnotatedFor suppresses warnings for code outside the scope of @AnnotatedFor,
    // but does not change the default qualifiers for source code.
    // org.checkerframework.framework.source.SourceChecker.useConservativeDefault
    "useConservativeDefaultsForUncheckedCode",

    // Whether to use permissive defaults for bytecode and/or source code.
    // This option takes the same arguments as "useConservativeDefaultsForUncheckedCode", and like
    // it, applies only outside the scope of an @AnnotatedFor and suppresses warnings in unannotated
    // source code. A given kind of code cannot be defaulted both permissively and
    // conservatively.
    "usePermissiveDefaultsForUncheckedCode",

    // Whether to assume sound concurrent semantics or
    // simplified sequential semantics
    // org.checkerframework.framework.flow.CFAbstractTransfer.sequentialSemantics
    "concurrentSemantics",

    // Issues a "redundant.anno" warning if the annotation explicitly written on the type is
    // the same as the default annotation for this type and location.
    "warnRedundantAnnotations",

    //
    // Type-checking modes:  enable/disable functionality
    //

    // Enable a checker-defined group of options.
    "mode",

    // Lint options
    // org.checkerframework.framework.source.SourceChecker.getSupportedLintOptions() and similar
    "lint",

    // Whether to suggest methods that could be marked @SideEffectFree,
    // @Deterministic, or @Pure
    // org.checkerframework.common.basetype.BaseTypeVisitor.visitMethod(MethodTree, Void)
    "suggestPureMethods",

    // Whether to resolve reflective method invocations.
    // "-AresolveReflection=debug" causes debugging information
    // to be output.
    "resolveReflection",

    // Whether to use whole-program inference. Takes an argument to specify the output format:
    // "-Ainfer=stubs" or "-Ainfer=jaifs".
    "infer",

    // The directory into which to write whole-program inference results.
    "inferOutputDirectory",

    // Whether to output a copy of each file for which annotations were inferred, formatted
    // as an ajava file. Can only be used with -Ainfer=ajava
    "inferOutputOriginal",

    // With each warning, in addition to the concrete error key,
    // output the SuppressWarnings strings that can be used to
    // suppress that warning.
    "showSuppressWarningsStrings",

    // Warn about @SuppressWarnings annotations that do not suppress any warnings.
    // org.checkerframework.common.basetype.BaseTypeChecker.warnUnneededSuppressions
    // org.checkerframework.framework.source.SourceChecker.warnUnneededSuppressions
    // org.checkerframework.framework.source.SourceChecker.shouldSuppressWarnings(javax.lang.model.element.Element, java.lang.String)
    // org.checkerframework.framework.source.SourceVisitor.checkForSuppressWarningsAnno
    "warnUnneededSuppressions",

    // Exceptions to -AwarnUnneededSuppressions.
    "warnUnneededSuppressionsExceptions",

    // Require that warning suppression annotations contain a checker key as a prefix in order for
    // the warning to be suppressed.
    // org.checkerframework.framework.source.SourceChecker.checkSuppressWarnings(java.lang.String[],
    // java.lang.String)
    "requirePrefixInWarningSuppressions",

    // Print a checker key as a prefix to each typechecking diagnostic.
    // org.checkerframework.framework.source.SourceChecker.suppressWarningsString(java.lang.String)
    "showPrefixInWarningMessages",

    // Ignore annotations in bytecode that have invalid annotation locations.
    // See https://github.com/typetools/checker-framework/issues/2173
    // org.checkerframework.framework.type.ElementAnnotationApplier.apply
    "ignoreInvalidAnnotationLocations",

    //
    // Compatibility options
    //

    // Additional type and declaration annotation aliases
    // -AaliasedTypeAnnos={aliases} or -AaliasedDeclAnnos={aliases}
    // where `aliases` is in the format
    // `FQN.canonical.Qualifier1:FQN.alias1.Qual1,FQN.alias2.Qual1;FQN.canonical.Qualifier2:FQN.alias1.Qual2`
    // org.checkerframework.framework.type.AnnotatedTypeFactory
    "aliasedTypeAnnos",
    "aliasedDeclAnnos",

    //
    // Partially-annotated libraries
    //

    // Additional stub files to use
    // org.checkerframework.framework.type.AnnotatedTypeFactory.parseStubFiles()
    "stubs",

    // Additional ajava files to use
    // org.checkerframework.framework.type.AnnotatedTypeFactory.parserAjavaFiles()
    "ajava",

    // Whether to print warnings about types/members in a stub file
    // that were not found on the class path
    // org.checkerframework.framework.stub.AnnotationFileParser.warnIfNotFound
    "stubWarnIfNotFound",
    "stubNoWarnIfNotFound",

    // Whether to ignore missing classes even when warnIfNotFound is set to true and other classes
    // from the same package are present (useful if a package spans more than one jar).
    // org.checkerframework.framework.stub.AnnotationFileParser.warnIfNotFoundIgnoresClasses
    "stubWarnIfNotFoundIgnoresClasses",

    // Whether to print warnings about stub files that overwrite annotations from bytecode.
    "stubWarnIfOverwritesBytecode",

    // Whether to print warnings about stub files that are redundant with the annotations from
    // bytecode.
    "stubWarnIfRedundantWithBytecode",

    // Whether to issue a NOTE rather than a WARNING for -AstubWarn* command-line options
    "stubWarnNote",

    // With this option, annotations in stub files are used EVEN IF THE SOURCE FILE IS
    // PRESENT. Only use this option when you intend to store types in stub files rather than
    // directly in source code, such as during whole-program inference. The annotations in the
    // stub files will be glb'd with those in the source code before local inference begins.
    "mergeStubsWithSource",

    // Whether to write into the .class file the qualifiers that the checker computed but that do
    // not appear in the source code: those inferred by defaulting, and those supplied by -Aajava
    // files or by stub files under -AmergeStubsWithSource. Defaults to true.
    // org.checkerframework.framework.type.AnnotatedTypeFactory.postProcessClassTree
    "storeInBytecode",

    // Already listed above, but worth noting again in this section:
    // "useConservativeDefaultsForUncheckedCode"

    //
    // Debugging
    //

    // Amount of detail in messages

    // Warn about trees that take a long time to typecheck
    // org.checkerframework.common.basetype.BaseTypeVisitor.checkSlowTypechecking
    "slowTypecheckingSeconds",

    // Print the version of the Checker Framework
    "version",

    // Print info about git repository from which the Checker Framework was compiled
    "printGitProperties",

    // Whether to print @InvisibleQualifier marked annotations
    // org.checkerframework.framework.type.AnnotatedTypeMirror.toString()
    "printAllQualifiers",

    // Whether to print [] around a set of type parameters in order to clearly see where they end
    // e.g.  <E extends F, F extends Object>
    // without this option E is printed: E extends F extends Object
    // with this option:                 E [ extends F [ extends Object super NullType ] super
    // NullType ]
    // when multiple type variables are used this becomes useful very quickly
    "printVerboseGenerics",

    // Whether to NOT output a stack trace for each framework error.
    // org.checkerframework.framework.source.SourceChecker.logBugInCF
    "noPrintErrorStack",

    // If true, issue a NOTE rather than a WARNING when performance is impeded by memory
    // constraints.
    "noWarnMemoryConstraints",

    // Only output error code, useful for testing framework.
    // org.checkerframework.framework.source.SourceChecker.message(Kind, Object, String, Object...)
    "nomsgtext",

    // Convert newlines to " / ", so error messages fit on one line.
    // org.checkerframework.framework.source.SourceChecker.message(Kind, Object, String, Object...)
    "onelinemsg",

    // Do not perform a JRE version check.
    "noJreVersionCheck",

    // Controls the line separator output in Checker Framework exceptions.
    // org.checkerframework.framework.source.SourceChecker.logBug
    "exceptionLineSeparator",

    // Format of messages

    // Output detailed message in simple-to-parse format, useful
    // for tools parsing Checker Framework output.
    // org.checkerframework.framework.source.SourceChecker.message(Kind, Object, String, Object...)
    "detailedmsgtext",

    // Stub and JDK libraries

    // Ignore the standard jdk.astub file; primarily for testing or debugging.
    // org.checkerframework.framework.type.AnnotatedTypeFactory.parseStubFiles()
    "ignorejdkastub",

    // Whether to check that the annotated JDK is correctly provided
    // org.checkerframework.common.basetype.BaseTypeVisitor.checkForAnnotatedJdk()
    "permitMissingJdk",

    // Parse all JDK files at startup rather than as needed. Requires the source files of the
    // annotated JDK, which a Checker Framework built from source contains but a release does not.
    // org.checkerframework.framework.stub.AnnotationFileElementTypes.AnnotationFileElementTypes
    "parseAllJdk",

    // Whether to print debugging messages while processing the stub files
    // org.checkerframework.framework.stub.AnnotationFileParser.debugAnnotationFileParser
    "stubDebug",

    // Test-only: compare the binary JDK stub path against the text parser for every class in
    // the binary stub and report any disagreement as an error. Requires
    // org.checkerframework.framework.stub.BinaryStubDiffChecker, which ships in the framework-test
    // artifact rather than in checker.jar, and the source files of the annotated JDK, which a
    // release does not contain.
    "binaryStubDiffCheck",

    // Progress tracing

    // Output file names before checking
    // org.checkerframework.framework.source.SourceChecker.typeProcess()
    "filenames",

    // Output all subtyping checks
    // org.checkerframework.common.basetype.BaseTypeVisitor
    "showchecks",

    // Output a stack trace when reporting errors or warnings
    // org.checkerframework.common.basetype.SourceChecker.printStackTrace()
    "dumpOnErrors",

    // Visualizing the CFG

    // Implemented in the wrapper rather than this file, but worth noting here.
    // -AoutputArgsToFile

    // Mechanism to visualize the control flow graph (CFG).
    // The argument is a sequence of values or key-value pairs.
    // The first argument has to be the fully-qualified name of the
    // org.checkerframework.dataflow.cfg.CFGVisualizer implementation that should be used. The
    // remaining values or key-value pairs are passed to CFGVisualizer.init.
    // For example:
    //    -Acfgviz=MyViz,a,b=c,d
    // instantiates class MyViz and calls CFGVisualizer.init
    // with {"a" -> true, "b" -> "c", "d" -> true}.
    "cfgviz",

    // Directory for .dot files generated from the CFG visualization in
    // org.checkerframework.dataflow.cfg.DOTCFGVisualizer
    // as initialized by
    // org.checkerframework.framework.type.GenericAnnotatedTypeFactory.createCFGVisualizer()
    // -Aflowdotdir=xyz
    // is shorthand for
    // -Acfgviz=org.checkerframework.dataflow.cfg.DOTCFGVisualizer,outdir=xyz
    "flowdotdir",

    // Enable additional output in the CFG visualization.
    // -Averbosecfg
    // is shorthand for
    // -Acfgviz=MyClass,verbose
    "verbosecfg",

    // Caches

    // Set the cache size for caches in AnnotatedTypeFactory
    "atfCacheSize",

    // Sets AnnotatedTypeFactory shouldCache to false
    "atfDoNotCache",

    // Language Server Protocol (LSP) Support

    // Output detailed type information for nodes in AST
    // org.checkerframework.framework.type.AnnotatedTypeFactory
    "lspTypeInfo",

    // Miscellaneous debugging options

    // Whether to output resource statistics at JVM shutdown
    // org.checkerframework.framework.source.SourceChecker.shutdownHook()
    "resourceStats",

    // Run checks that test ajava files.
    //
    // Whenever processing a source file, parse it with JavaParser and check that the AST can be
    // matched with javac's tree. Crash if not. For testing the class JointJavacJavaParserVisitor.
    //
    // Also checks that annotations can be inserted. For each Java file, clears all annotations and
    // reinserts them, then checks if the original and modified ASTs are equivalent.
    "ajavaChecks",

    // Converts type argument inference crashes into errors. By default, this option is true.
    // Use "-AconvertTypeArgInferenceCrashToWarning=false" to turn this option off and allow type
    // argument inference crashes to crash the type checker.
    "convertTypeArgInferenceCrashToWarning",

    // The Java 8 type-argument-inference bound-incorporation work budget: a deeply nested generic
    // invocation whose incorporation exceeds this many units is abandoned with a
    // type.argument.inference.budget error. Defaults to
    // Java8InferenceContext.MAX_INCORPORATION_WORK. Raise it for legitimate machine-generated code
    // that hits the budget; lower it (e.g. in tests) to trigger the budget on a shallow invocation.
    "inferenceWorkBudget"
})
public abstract class SourceChecker extends AbstractTypeProcessor implements OptionConfiguration {

    // TODO A checker should export itself through a separate interface, and maybe have an interface
    // for all the methods for which it's safe to override.

    /** The message key that will suppress all warnings (it matches any message key). */
    public static final String SUPPRESS_ALL_MESSAGE_KEY = "all";

    /** The SuppressWarnings prefix that will suppress warnings for all checkers. */
    public static final String SUPPRESS_ALL_PREFIX = "allcheckers";

    /** The message key emitted when an unused warning suppression is found. */
    public static final @CompilerMessageKey String UNNEEDED_SUPPRESSION_KEY =
            "unneeded.suppression";

    /** File name of the localized messages. */
    protected static final String MSGS_FILE = "messages.properties";

    /** True if the Checker Framework version number has already been printed. */
    private static boolean printedVersion = false;

    /**
     * Maps error keys to localized/custom error messages. Do not use directly; call {@link
     * #fullMessageOf} or {@link #processErrorMessageArg}. Is set in {@link #initChecker} to the
     * result of {@link #createMessagesProperties}.
     */
    private Properties messagesProperties;

    /**
     * Used to report error messages and warnings via the compiler. Is set in {@link
     * #typeProcessingStart}.
     */
    protected Messager messager;

    /** Element utilities. */
    @SuppressWarnings("nullness:initialization.field.uninitialized") // initialized in init()
    protected Elements elements;

    /** Tree utilities; used as a helper for the {@link SourceVisitor}. */
    @SuppressWarnings("nullness:initialization.field.uninitialized") // initialized in init()
    protected Trees trees;

    /** Type utilities. */
    @SuppressWarnings("nullness:initialization.field.uninitialized") // initialized in init()
    protected Types types;

    /** The source tree that is being scanned. Is set in {@link #setRoot}. */
    protected @MonotonicNonNull @InternedDistinct CompilationUnitTree currentRoot;

    /** The visitor to use. */
    protected SourceVisitor<?, ?> visitor;

    /**
     * The list of suppress warnings prefixes supported by this checker or any of its subcheckers
     * (including indirect subcheckers). Do not access this field directly; instead, use {@link
     * #getSuppressWarningsPrefixesOfSubcheckers}.
     */
    private @MonotonicNonNull Collection<String> suppressWarningsPrefixesOfSubcheckers = null;

    /**
     * Stores all messages issued by this checker and its subcheckers for the current compilation
     * unit. The messages are printed after all checkers have processed the current compilation
     * unit. The purpose is to sort messages, grouping together all messages about a particular line
     * of code.
     *
     * <p>If this checker has no subcheckers and is not a subchecker for any other checker, then
     * messageStore is null and messages will be printed as they are issued by this checker.
     */
    private @MonotonicNonNull TreeSet<CheckerMessage> messageStore;

    /**
     * An optional destination for this checker's diagnostics. When non-null, findings are reported
     * to this sink instead of being printed through javac's {@code Trees}. Used by hosts that embed
     * the Checker Framework (e.g. the Error Prone plugin) to translate findings into their own
     * diagnostic representation. See {@link #setDiagnosticSink}.
     */
    private @Nullable DiagnosticSink diagnosticSink = null;

    /**
     * Exceptions to {@code -AwarnUnneededSuppressions} processing. No warning about unneeded
     * suppressions is issued if the SuppressWarnings string matches this pattern.
     */
    private @Nullable Pattern warnUnneededSuppressionsExceptions;

    /**
     * SuppressWarnings strings supplied via the {@code -AsuppressWarnings} option. Do not use
     * directly, call {@link #getSuppressWarningsStringsFromOption()}.
     */
    private String @MonotonicNonNull [] suppressWarningsStringsFromOption;

    /** True if {@link #suppressWarningsStringsFromOption} has been computed. */
    private boolean computedSuppressWarningsStringsFromOption = false;

    /**
     * If true, use the "allcheckers:" warning string prefix.
     *
     * <p>Checkers that never issue any error messages should set this to false. That prevents
     * {@code -AwarnUnneededSuppressions} from issuing warnings about
     * {@code @SuppressWarnings("allcheckers:...")}.
     */
    protected boolean useAllcheckersPrefix = true;

    /**
     * Regular expression pattern to specify Java classes that are not annotated, so warnings about
     * uses of them should be suppressed.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.skipUses}; otherwise it contains a pattern that can match no class.
     */
    private @MonotonicNonNull Pattern skipUsesPattern;

    /**
     * Regular expression pattern to specify Java classes that are annotated, so warnings about them
     * should be issued but warnings about all other classes should be suppressed.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.onlyUses}; otherwise it contains a pattern that matches every class.
     */
    private @MonotonicNonNull Pattern onlyUsesPattern;

    /**
     * Regular expression pattern to specify Java classes whose definition should not be checked.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.skipDefs}; otherwise it contains a pattern that can match no class.
     */
    private @MonotonicNonNull Pattern skipDefsPattern;

    /**
     * Regular expression pattern to specify Java classes whose definition should be checked.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.onlyDefs}; otherwise it contains a pattern that matches every class.
     */
    private @MonotonicNonNull Pattern onlyDefsPattern;

    /**
     * Regular expression pattern to specify files or directories that should not be checked.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.skipFiles}; otherwise it contains a pattern that can match no directory.
     */
    private @MonotonicNonNull Pattern skipFilesPattern;

    /**
     * Regular expression pattern to specify files or directories that should be checked.
     *
     * <p>It contains the pattern specified by the user, through the option {@code
     * checkers.onlyFiles}; otherwise it contains a pattern that can match no directory.
     */
    private @MonotonicNonNull Pattern onlyFilesPattern;

    /** The supported lint options. */
    private @MonotonicNonNull Set<String> supportedLints;

    /** The supported values for the {@code -Amode} option. */
    private @MonotonicNonNull Set<String> supportedModes;

    /**
     * True if {@link #init} reported an error. This checker is not initialized, so it must not
     * process anything; the error it reported already fails the compilation.
     */
    private boolean initFailed = false;

    /** The value of {@code -AassumeAssertions}, set by {@link #getAssumeAssertions()}. */
    private @MonotonicNonNull AssumeAssertions assumeAssertions;

    /** The enabled lint options. Is set in {@link #initChecker}. */
    private Set<String> activeLints;

    /**
     * The active options for this checker. This is a processed version of {@link
     * ProcessingEnvironment#getOptions()}: If the option is of the form "-ACheckerName_key=value"
     * and the current checker class, or one of its superclasses, is named "CheckerName", then add
     * key &rarr; value. If the option is of the form "-ACheckerName_key=value" and the current
     * checker class, and none of its superclasses, is named "CheckerName", then do not add key
     * &rarr; value. If the option is of the form "-Akey=value", then add key &rarr; value.
     *
     * <p>Both the simple and the canonical name of the checker can be used. Superclasses of the
     * current checker are also considered.
     */
    private @MonotonicNonNull Map<String, String> activeOptions;

    /**
     * Options supplied by a host that embeds the Checker Framework, which {@link
     * #getOptionsNoSubcheckers} reads in place of the {@code -A} options of the compilation; see
     * {@link #setHostOptions}. Null when the Checker Framework runs as an annotation processor.
     * Subcheckers share their parent's host options.
     */
    private @Nullable Map<String, String> hostOptions = null;

    /**
     * Supported options for this checker. This is the set of all possible options that could be
     * passed to this checker. By contrast, {@link #activeOptions} is a map for options that were
     * passed for this run of the checker.
     */
    private @MonotonicNonNull Set<String> supportedOptions = null;

    /**
     * The class hierarchy from this checker's runtime class up to {@link AbstractTypeProcessor}.
     */
    private @MonotonicNonNull List<Class<?>> classHierarchy = null;

    /**
     * The raw (unprefixed) options declared directly on this checker's class hierarchy via {@link
     * SupportedOptions} or {@link javax.annotation.processing.SupportedOptions}.
     */
    private @MonotonicNonNull Set<String> declaredOptions = null;

    /**
     * The raw stub files declared directly on this checker's class hierarchy via {@link StubFiles}.
     */
    private @MonotonicNonNull List<String> declaredStubFiles = null;

    /** The list of all stub files supported by this checker and its compound checker hierarchy. */
    private @MonotonicNonNull List<String> stubFiles = null;

    /**
     * The raw SuppressWarnings prefixes declared directly on this checker's class hierarchy via
     * {@link SuppressWarningsPrefix}.
     */
    private @MonotonicNonNull Set<String> declaredSuppressWarningsPrefixes = null;

    /** The cached standard SuppressWarnings prefixes for this checker. */
    private @MonotonicNonNull NavigableSet<String> standardSuppressWarningsPrefixes = null;

    /**
     * The raw lint options declared directly on this checker's class hierarchy via {@link
     * SupportedLintOptions}.
     */
    private @MonotonicNonNull Set<String> declaredLintOptions = null;

    /**
     * The raw mode names declared directly on this checker's class hierarchy via {@link
     * SupportedModes}.
     */
    private @MonotonicNonNull Set<String> declaredModes = null;

    /**
     * The cached relevant Java types classes for this checker. Null if no {@link RelevantJavaTypes}
     * annotation is present on this checker's class hierarchy.
     */
    private @Nullable Set<Class<?>> relevantJavaTypes = null;

    /** Whether {@link #relevantJavaTypes} has been initialized. */
    private boolean relevantJavaTypesInitialized = false;

    /**
     * The string that separates the checker name from the option name in a "-A" command-line
     * argument. This string may only consist of valid Java identifier part characters, because it
     * will be used within the key of an option.
     */
    protected static final String OPTION_SEPARATOR = "_";

    /**
     * The checker that called this one, whether that be a BaseTypeChecker (used as a compound
     * checker) or an AggregateChecker. Null if this is the checker that calls all others. Note that
     * in the case of a compound checker, the compound checker is the parent, not the checker that
     * was run prior to this one by the compound checker.
     */
    protected @Nullable SourceChecker parentChecker;

    /** List of upstream checker names. Includes the current checker. */
    protected @MonotonicNonNull List<@FullyQualifiedName String> upstreamCheckerNames;

    /** True if the -Afilenames command-line argument is enabled. */
    private boolean printFilenames;

    /** True if the -Awarns command-line argument is enabled. */
    private boolean warns;

    /** True if the -AshowSuppressWarningsStrings command-line argument is enabled. */
    private boolean showSuppressWarningsStrings;

    /** True if the -ArequirePrefixInWarningSuppressions command-line argument is enabled. */
    private boolean requirePrefixInWarningSuppressions;

    /** True if the -AshowPrefixInWarningMessages command-line argument is enabled. */
    private boolean showPrefixInWarningMessages;

    /** True if the -AwarnUnneededSuppressions command-line argument is enabled. */
    private boolean warnUnneededSuppressions;

    /** True if the -AdumpOnErrors command-line argument is enabled. */
    private boolean dumpOnErrors;

    /** True if the -AonlyAnnotatedFor command-line argument is enabled. */
    private boolean onlyAnnotatedFor;

    /**
     * True if the -AuseConservativeDefaultsForUncheckedCode=source command-line argument was
     * passed.
     */
    private boolean useConservativeDefaultsSource;

    /**
     * True if the -AusePermissiveDefaultsForUncheckedCode=source command-line argument was passed.
     */
    private boolean usePermissiveDefaultsSource;

    /**
     * The full list of subcheckers that need to be run prior to this one, in the order they need to
     * be run. This list will only be non-empty for the one checker that runs all other subcheckers.
     * Do not read this field directly. Instead, retrieve it via {@link #getSubcheckers}.
     *
     * <p>This field will be {@code null} until {@code getSubcheckers} is called. {@code
     * getSubcheckers} sets this field to an immutable list which is empty for all but the ultimate
     * parent checker.
     */
    private @MonotonicNonNull List<SourceChecker> subcheckers = null;

    /**
     * The list of subcheckers that are direct dependencies of this checker. This list will be
     * non-empty for any checker that has at least one subchecker.
     */
    // This field is set to non-null when `subcheckers` is.
    private @MonotonicNonNull List<SourceChecker> immediateSubcheckers = null;

    /**
     * TreePathCacher to share between subcheckers. Initialized either in {@link
     * #getTreePathCacher()} or {@link #instantiateSubcheckers(Map)}.
     */
    private TreePathCacher treePathCacher = null;

    /** Creates a source checker. */
    protected SourceChecker() {}

    /**
     * Installs a {@link DiagnosticSink} to receive this checker's findings, instead of printing
     * them through javac's {@code Trees}. Pass {@code null} to restore the default (print to
     * javac).
     *
     * <p>Intended for hosts that embed the Checker Framework (such as the Error Prone plugin) and
     * want to translate findings into their own diagnostic representation. When several checkers
     * run together under one parent (e.g. an {@code AggregateChecker} or subcheckers), all findings
     * are flushed through the parent checker, so installing the sink on the checker that the host
     * drives is sufficient.
     *
     * <p>The sink receives only tree-positioned findings; findings positioned at an {@code Element}
     * or with no source position still go through javac's {@code Messager} (see {@link
     * DiagnosticSink}).
     *
     * @param sink the diagnostic sink, or {@code null} to print to javac
     */
    public final void setDiagnosticSink(@Nullable DiagnosticSink sink) {
        this.diagnosticSink = sink;
    }

    /**
     * Supplies the options of a host that embeds the Checker Framework, which this checker and its
     * subcheckers then read in place of the {@code -A} options of the compilation. Each entry is an
     * option as it would be written after {@code -A} (so {@code stubs} or {@code
     * NullnessChecker_stubs}) mapped to its value, or to {@code null} for an option without a
     * value; the host's options are read exactly as the {@code -A} options are. Must be called
     * before {@link #init(ProcessingEnvironment)}, which reads the options.
     *
     * @param options the host's options, as unprefixed {@code -A} option names mapped to values
     */
    public final void setHostOptions(Map<String, String> options) {
        if (processingEnv != null) {
            throw new BugInCF(
                    "setHostOptions must be called before init(ProcessingEnvironment), which"
                            + " reads the options.");
        }
        this.hostOptions = Collections.unmodifiableMap(new LinkedHashMap<>(options));
    }

    // Also see initChecker().
    @Override
    public final synchronized void init(ProcessingEnvironment env) {
        ProcessingEnvironment unwrappedEnv = unwrapProcessingEnvironment(env);
        super.init(unwrappedEnv);
        // Sets processing enviroment and other related fields.
        setProcessingEnvironment(unwrappedEnv);

        // Everything that can fail because of what the user wrote on the command line runs here,
        // where an error is reported as a compiler error.  javac calls init() itself, so an
        // exception thrown out of it is reported as "An annotation processor threw an uncaught
        // exception", with a stack trace, rather than as a diagnostic.
        try {
            initOptions();
        } catch (RuntimeException | Error t) {
            initFailed = true;
            logThrowable("SourceChecker.init", t, null);
        }
    }

    /**
     * Checks that the qualifier classes this checker runs with are the ones of its own release. A
     * {@code checker-qual} jar of another Checker Framework that is earlier on the annotation
     * processor path shadows them: {@code TypeUseLocation} is then the other jar's, which lacks the
     * constants this release uses, and every compilation unit fails with a {@code
     * NoSuchFieldError}. Report that once, with the jar, instead.
     *
     * @throws UserError if the qualifier classes are not the ones of this release
     */
    private void checkQualifierClasses() {
        // Not a reference to the constant: that is the NoSuchFieldError this method prevents.
        String missing = "TypeUseLocation.TYPE_VARIABLE_USE";
        for (TypeUseLocation location : TypeUseLocation.values()) {
            if (location.name().equals("TYPE_VARIABLE_USE")) {
                missing = null;
                break;
            }
        }
        CodeSource qualSource = TypeUseLocation.class.getProtectionDomain().getCodeSource();
        CodeSource eisopSource = UnannotatedFor.class.getProtectionDomain().getCodeSource();
        boolean mixed = !Objects.equals(qualSource, eisopSource);
        if (missing == null && !mixed) {
            return;
        }
        throw new UserError(
                "The qualifier classes of the Checker Framework were loaded from %s, which is not the"
                        + " checker-qual of this release (%s). A checker-qual jar of another"
                        + " Checker Framework is earlier on the annotation processor path; put the"
                        + " Checker Framework's checker.jar before it, or remove it from the"
                        + " processor path.",
                locationOf(qualSource),
                missing != null
                        ? "it lacks " + missing
                        : "other qualifiers come from " + locationOf(eisopSource));
    }

    /**
     * Returns the location of a code source, for a message.
     *
     * @param source a code source, or null if a class has none
     * @return the location of {@code source}, or "an unknown location"
     */
    private static String locationOf(@Nullable CodeSource source) {
        URL location = source == null ? null : source.getLocation();
        return location == null ? "an unknown location" : location.toString();
    }

    /**
     * On/off options that all checkers support, but that are read only in some situations, such as
     * when a message is printed, a stub file is parsed, or another option is not enabled. {@link
     * #initOptions} reads them, so that an invalid value is always reported, and at the start. An
     * option of a specific checker does not belong here: that checker reads it unconditionally, for
     * example in {@link #initChecker}.
     */
    private static final List<String> OPTIONS_READ_LATE =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "nomsgtext",
                            "detailedmsgtext",
                            "onelinemsg",
                            "noPrintErrorStack",
                            "noWarnMemoryConstraints",
                            "resourceStats",
                            "version",
                            "stubWarnIfNotFound",
                            "stubNoWarnIfNotFound",
                            "stubWarnIfNotFoundIgnoresClasses",
                            "stubWarnIfOverwritesBytecode",
                            "stubWarnIfRedundantWithBytecode",
                            "stubWarnNote",
                            "stubDebug",
                            "inferOutputOriginal",
                            "ignoreInvalidAnnotationLocations",
                            "verbosecfg",
                            "convertTypeArgInferenceCrashToWarning",
                            "printVerboseGenerics",
                            "printAllQualifiers",
                            "concurrentSemantics",
                            "binaryStubDiffCheck"));

    /**
     * Reads the command-line options that {@link #init} acts on. Called by {@link #init}, which
     * reports a {@link UserError} thrown here as a compiler error.
     */
    private void initOptions() {
        for (String option : OPTIONS_READ_LATE) {
            // Throws a UserError for an invalid value.
            getBooleanOption(option);
        }
        // Some checkers override shouldResolveReflection, and do not read the option.
        getResolveReflectionOption();

        checkQualifierClasses();

        // Keep in sync with check in checker-framework/build.gradle .
        int jreVersion = SystemUtil.jreVersion;
        List<Integer> supportedJres = Arrays.asList(8, 11, 17, 21, 25, 27, 28);
        if (!getBooleanOption("noJreVersionCheck") && !supportedJres.contains(jreVersion)) {
            StringJoiner sj = new StringJoiner(", ");
            for (int i = 0; i < supportedJres.size() - 1; i++) {
                sj.add(String.valueOf(supportedJres.get(i)));
            }
            String supportedList =
                    sj.toString() + ", and " + supportedJres.get(supportedJres.size() - 1) + "-EA";
            message(
                    Diagnostic.Kind.NOTE,
                    "The Checker Framework is tested with JDK %s. You are using version %d.",
                    supportedList,
                    jreVersion);
        }

        if (!hasOption("warnUnneededSuppressionsExceptions")) {
            warnUnneededSuppressionsExceptions = null;
        } else {
            String warnUnneededSuppressionsExceptionsString =
                    getOption("warnUnneededSuppressionsExceptions");
            if (warnUnneededSuppressionsExceptionsString == null) {
                throw new UserError(
                        "Must supply an argument to -AwarnUnneededSuppressionsExceptions");
            }
            try {
                warnUnneededSuppressionsExceptions =
                        Pattern.compile(warnUnneededSuppressionsExceptionsString);
            } catch (PatternSyntaxException e) {
                throw new UserError(
                        "Argument to -AwarnUnneededSuppressionsExceptions is not a regular"
                                + " expression: "
                                + e.getMessage());
            }
        }

        if (getBooleanOption("printGitProperties")) {
            printGitProperties();
        }
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Getters and setters
    //

    /**
     * Returns the {@link ProcessingEnvironment} that was supplied to this checker.
     *
     * @return the {@link ProcessingEnvironment} that was supplied to this checker
     */
    public ProcessingEnvironment getProcessingEnvironment() {
        return this.processingEnv;
    }

    /**
     * Set the processing environment and other related fields of the current checker.
     *
     * @param env the new processing environment
     */
    private void setProcessingEnvironment(ProcessingEnvironment env) {
        this.processingEnv = env;
        this.elements = processingEnv.getElementUtils();
        this.trees = Trees.instance(processingEnv);
        this.types = processingEnv.getTypeUtils();
    }

    /**
     * Set the parent checker of the current checker.
     *
     * @param parentChecker the parent checker
     */
    protected void setParentChecker(SourceChecker parentChecker) {
        this.parentChecker = parentChecker;
        this.supportedOptions = null;
        this.supportedLints = null;
        this.supportedModes = null;
        this.standardSuppressWarningsPrefixes = null;
        this.upstreamCheckerNames = null;
        this.stubFiles = null;
        this.relevantJavaTypes = null;
        this.relevantJavaTypesInitialized = false;
    }

    /**
     * Returns the immediate parent checker of the current checker.
     *
     * @return the immediate parent checker of the current checker, or null if there is none
     */
    public @Nullable SourceChecker getParentChecker() {
        return this.parentChecker;
    }

    /**
     * Invoked when the current compilation unit root changes.
     *
     * @param newRoot the new compilation unit root
     */
    @SuppressWarnings("interning:assignment.type.incompatible") // used in == tests
    protected void setRoot(CompilationUnitTree newRoot) {
        this.currentRoot = newRoot;
        visitor.setRoot(currentRoot);
        // The cache is shared with the other checkers of a compound checker, which may have reached
        // this compilation unit first. Clear it only when the unit changes.
        getTreePathCacher().useUnit(newRoot);
    }

    /**
     * Returns a list containing this checker name and all checkers it is a part of (that is,
     * checkers that called it).
     *
     * <p>This list has two uses:
     *
     * <ul>
     *   <li>It determines which {@code @AnnotatedFor} annotations are recognized as covering this
     *       checker.
     *   <li>By default, {@link #getSuppressWarningsPrefixes()} includes lower-case prefixes derived
     *       from all checker names returned by this method. For example, if an override adds the
     *       name of an abstract parent class that this checker extends, the parent class's
     *       lower-case checker name is also accepted as a {@code @SuppressWarnings} prefix.
     * </ul>
     *
     * @return a list containing this checker name and all checkers it is a part of (that is,
     *     checkers that called it)
     * @see #getSuppressWarningsPrefixes()
     */
    public List<@FullyQualifiedName String> getUpstreamCheckerNames() {
        if (upstreamCheckerNames == null) {
            upstreamCheckerNames = new ArrayList<>();

            SourceChecker checker = this;

            while (checker != null) {
                String className = checker.getClass().getCanonicalName();
                assert className != null : "@AssumeAssertion(nullness): checker classes have names";
                upstreamCheckerNames.add(className);
                checker = checker.parentChecker;
            }
        }

        return upstreamCheckerNames;
    }

    /**
     * Returns the OptionConfiguration associated with this.
     *
     * @return the OptionConfiguration associated with this
     */
    public OptionConfiguration getOptionConfiguration() {
        return this;
    }

    /**
     * Returns the element utilities associated with this.
     *
     * @return the element utilities associated with this
     */
    public Elements getElementUtils() {
        return elements;
    }

    /**
     * Returns the type utilities associated with this.
     *
     * @return the type utilities associated with this
     */
    public Types getTypeUtils() {
        return types;
    }

    /**
     * Returns the tree utilities associated with this.
     *
     * @return the tree utilities associated with this
     */
    public Trees getTreeUtils() {
        return trees;
    }

    /**
     * Returns the SourceVisitor associated with this.
     *
     * @return the SourceVisitor associated with this
     */
    public SourceVisitor<?, ?> getVisitor() {
        return this.visitor;
    }

    /**
     * Like {@link #getOptions}, but only includes options passed to this checker. Does not include
     * those passed only to subcheckers.
     *
     * @return the active options for this checker, not including those passed only to subcheckers
     */
    public Map<String, String> getOptionsNoSubcheckers() {
        if (processingEnv == null) {
            return Collections.emptyMap();
        }
        // A host's options take the place of the -A options, before the checker-name prefixes are
        // resolved, so that a host option is read exactly as the -A option of the same spelling.
        Map<String, String> rawOptions =
                hostOptions != null ? hostOptions : processingEnv.getOptions();
        Map<String, String> options = createActiveOptions(rawOptions);
        // Before the mode's options are added, so that a deprecated option written on the command
        // line suppresses an "assumeAssertions" that the mode would otherwise add.
        normalizeDeprecatedAssumeAssertionsOptions(options);
        addModeOptions(options);
        return options;
    }

    /**
     * If exactly one deprecated {@code -AassumeAssertionsAreEnabled} or {@code
     * -AassumeAssertionsAreDisabled} option was supplied and no {@code -AassumeAssertions} option
     * was, adds the {@code -AassumeAssertions} value that the deprecated option selects, so that
     * the two spellings behave identically. The deprecated option is left in place, so that {@link
     * #validateAssumeAssertionsOption} can warn about it.
     *
     * <p>This runs before the options of {@code -Amode} are added, so a deprecated option written
     * on the command line takes precedence over a mode, exactly as {@code -AassumeAssertions} does.
     * It only maps one spelling to the other and never throws. {@link #getOptionsNoSubcheckers} is
     * recomputed on every call, so this runs many times per compilation, whereas {@link
     * #validateAssumeAssertionsOption} runs once from {@link #initChecker} and is where every way
     * these options can be inconsistent is reported.
     *
     * @param activeOptions the active options, to which an {@code -AassumeAssertions} value is
     *     added
     */
    private void normalizeDeprecatedAssumeAssertionsOptions(Map<String, String> activeOptions) {
        if (activeOptions.containsKey("assumeAssertions")) {
            return;
        }
        boolean enabled = isTurnedOn(activeOptions, "assumeAssertionsAreEnabled");
        boolean disabled = isTurnedOn(activeOptions, "assumeAssertionsAreDisabled");
        if (enabled == disabled) {
            // Neither was supplied, or both were, which validateAssumeAssertionsOption reports.
            return;
        }
        activeOptions.put(
                "assumeAssertions",
                assumeAssertionsValue(
                        enabled ? AssumeAssertions.ENABLED : AssumeAssertions.DISABLED));
    }

    /**
     * Returns true if {@code options} turns on the given on/off option. Unlike {@link
     * #getBooleanOption(Map, String, boolean)}, this never throws an exception: it returns false
     * for an invalid value.
     *
     * @param options command-line options and their values
     * @param name the name of the option to check
     * @return true if {@code options} turns on the given option
     */
    private static boolean isTurnedOn(Map<String, String> options, String name) {
        return options.containsKey(name) && Boolean.TRUE.equals(parseBoolean(options.get(name)));
    }

    /**
     * Returns the meaning of the value of an on/off option that is present.
     *
     * @param value the value of the option, or null if the option was written without a value
     * @return the boolean that {@code value} stands for, or null if {@code value} is invalid
     */
    private static @Nullable Boolean parseBoolean(@Nullable String value) {
        if (value == null) {
            return Boolean.TRUE;
        }
        switch (value) {
            case "true":
            case "on":
                return Boolean.TRUE;
            case "false":
            case "off":
                return Boolean.FALSE;
            default:
                return null;
        }
    }

    /**
     * Creates the error about an invalid value of an option.
     *
     * @param name the name of the option
     * @param validValues the valid values, for the error message
     * @param value the invalid value
     * @return the error
     */
    private static UserError invalidOptionValue(String name, String validValues, String value) {
        return new UserError(
                String.format(
                        "The value of the -A%s option must be %s, but is \"%s\".",
                        name, validValues, value));
    }

    /**
     * Returns the {@code -AassumeAssertions} value that {@code assumeAssertions} is written as.
     *
     * @param assumeAssertions what to assume about whether assertions are enabled at run time
     * @return the {@code -AassumeAssertions} value that {@code assumeAssertions} is written as
     */
    private static String assumeAssertionsValue(AssumeAssertions assumeAssertions) {
        return assumeAssertions.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the {@link AssumeAssertions} that {@code value} names, or null if it names none.
     *
     * @param value a value of the {@code -AassumeAssertions} option, or null
     * @return the {@link AssumeAssertions} that {@code value} names, or null if it names none
     */
    private static @Nullable AssumeAssertions assumeAssertionsForValue(@Nullable String value) {
        for (AssumeAssertions candidate : AssumeAssertions.values()) {
            if (assumeAssertionsValue(candidate).equals(value)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Like {@link #hasOption}, but checks whether the given option is passed to this checker. Does
     * not consider options only passed to subcheckers.
     *
     * @param name the name of the option to check
     * @return true if the option name was passed to this checker, false otherwise
     */
    public final boolean hasOptionNoSubcheckers(String name) {
        return getOptionsNoSubcheckers().containsKey(name);
    }

    /**
     * Like {@link #getBooleanOption(String)}, but does not consider options only passed to
     * subcheckers.
     *
     * <p>This method can be called before errors can be reported, to determine the subcheckers. For
     * an invalid value, it returns false, and {@link #initChecker} reports the error.
     *
     * @param name the name of the option to check
     * @return the boolean value of the option
     */
    public final boolean getBooleanOptionNoSubcheckers(String name) {
        try {
            return getBooleanOption(getOptionsNoSubcheckers(), name, false);
        } catch (UserError e) {
            setInvalidOptionError(e);
            return false;
        }
    }

    /**
     * The first error about an invalid option value that was found while determining the
     * subcheckers, or null if there is none. {@link #initChecker} throws it.
     */
    private @Nullable UserError invalidOptionError = null;

    /**
     * Sets {@link #invalidOptionError}, unless it is already set.
     *
     * @param error an error about an invalid option value
     */
    private void setInvalidOptionError(UserError error) {
        if (invalidOptionError == null) {
            invalidOptionError = error;
        }
    }

    /**
     * Returns the boolean value of the option with the given name in {@code options}.
     *
     * @param options command-line options and their values
     * @param name the name of the option to check
     * @param defaultValue the value to use if {@code options} does not contain the option
     * @return the boolean value of the option
     */
    private static boolean getBooleanOption(
            Map<String, String> options, String name, boolean defaultValue) {
        if (!options.containsKey(name)) {
            return defaultValue;
        }
        String value = options.get(name);
        Boolean result = parseBoolean(value);
        if (result == null) {
            throw invalidOptionValue(name, "true, false, on, or off", value);
        }
        return result;
    }

    /**
     * Returns a list of stub files to be treated as if they had been written in a
     * {@code @StubFiles} annotation.
     *
     * @return stub files to be treated as if they had been written in a {@code @StubFiles}
     *     annotation
     */
    public List<String> getExtraStubFiles() {
        return Collections.emptyList();
    }

    /**
     * Returns the list of stub files to be parsed for this checker, including those declared via
     * {@link StubFiles}, {@link #getExtraStubFiles()}, and those from parent checkers and
     * subcheckers.
     *
     * @return the list of stub files for this checker
     */
    public final List<String> getStubFiles() {
        if (stubFiles == null) {
            stubFiles = Collections.unmodifiableList(new ArrayList<>(createStubFiles()));
        }
        return stubFiles;
    }

    /**
     * Computes the list of stub files for this checker, its parent checkers, and its subcheckers.
     *
     * @return the collection of stub files for this checker
     */
    private Collection<String> createStubFiles() {
        Set<String> result = new LinkedHashSet<>(getDeclaredStubFiles());
        result.addAll(getExtraStubFiles());

        SourceChecker parent = this.parentChecker;
        while (parent != null) {
            result.addAll(parent.getDeclaredStubFiles());
            result.addAll(parent.getExtraStubFiles());
            parent = parent.parentChecker;
        }

        for (SourceChecker checker : getSubcheckers()) {
            result.addAll(checker.createStubFiles());
        }

        return result;
    }

    /**
     * Returns the raw stub files declared directly on this checker's class hierarchy via {@link
     * StubFiles}. If this checker does not declare {@link StubFiles}, it inherits the stub files
     * declared by the nearest superclass that does.
     *
     * @return the raw stub files declared on this checker's class hierarchy
     */
    private List<String> getDeclaredStubFiles() {
        if (declaredStubFiles == null) {
            List<String> list = new ArrayList<>();
            for (Class<?> clazz : getClassHierarchy()) {
                StubFiles stubFilesAnno = clazz.getDeclaredAnnotation(StubFiles.class);
                if (stubFilesAnno != null) {
                    Collections.addAll(list, stubFilesAnno.value());
                    break;
                }
            }
            declaredStubFiles = Collections.unmodifiableList(list);
        }
        return declaredStubFiles;
    }

    /**
     * Provides the {@link SourceVisitor} that the checker should use to scan input source trees.
     *
     * @return a {@link SourceVisitor} to use to scan source trees
     */
    protected abstract SourceVisitor<?, ?> createSourceVisitor();

    /**
     * Returns the AnnotationProvider (the type factory) associated with this.
     *
     * @return the AnnotationProvider (the type factory) associated with this
     */
    public AnnotationProvider getAnnotationProvider() {
        throw new UnsupportedOperationException(
                "getAnnotationProvider is not implemented for "
                        + this.getClass().getSimpleName()
                        + ".");
    }

    /**
     * Creates the mapping of error keys to custom error messages.
     *
     * <p>As a default, this implementation builds a {@link Properties} out of file {@code
     * messages.properties}. It accumulates all the properties files in the Java class hierarchy
     * from the checker up to {@code SourceChecker}. This permits subclasses to inherit default
     * messages while being able to override them.
     *
     * <p>{@link #initChecker} calls this method once and uses the result for every diagnostic.
     *
     * @return a {@link Properties} that maps error keys to error message text
     */
    protected Properties createMessagesProperties() {
        Properties result = new Properties();

        ArrayDeque<Class<?>> checkers = new ArrayDeque<>();
        Class<?> currClass = this.getClass();
        while (currClass != AbstractTypeProcessor.class) {
            checkers.addFirst(currClass);
            currClass = currClass.getSuperclass();
            assert currClass != null : "@AssumeAssertion(nullness): won't encounter Object.class";
        }

        for (Class<?> checker : checkers) {
            result.putAll(getProperties(checker, MSGS_FILE, true));
        }
        return result;
    }

    /**
     * Returns the given skip pattern if supplied by the user, or else a pattern that matches
     * nothing.
     *
     * @param patternName "skipUses" or "skipDefs"
     * @param options the command-line options
     * @return the user-supplied regex for the given pattern, or a regex that matches nothing
     */
    private Pattern getSkipPattern(String patternName, Map<String, String> options) {
        // Default is an illegal Java identifier substring
        // so that it won't match anything.
        // Note that AnnotatedType's toString output format contains characters such as "():{}".
        return getPattern(patternName, options, "\\]'\"\\]");
    }

    /**
     * Returns the given only pattern if supplied by the user, or else a pattern that matches
     * everything.
     *
     * @param patternName "onlyUses" or "onlyDefs"
     * @param options the command-line options
     * @return the user-supplied regex for the given pattern, or a regex that matches everything
     */
    private Pattern getOnlyPattern(String patternName, Map<String, String> options) {
        // default matches everything
        return getPattern(patternName, options, ".");
    }

    private Pattern getPattern(
            String patternName, Map<String, String> options, String defaultPattern) {
        String pattern;
        if (options.containsKey(patternName)) {
            pattern = options.get(patternName);
            if (pattern == null) {
                throw new UserError(
                        "The " + patternName + " property is empty; please fix your command line");
            }
        } else {
            pattern = System.getProperty("checkers." + patternName);
            if (pattern == null) {
                pattern = System.getenv(patternName);
            }
            if (pattern == null) {
                pattern = "";
            }
        }

        if (pattern.isEmpty()) {
            pattern = defaultPattern;
        }

        try {
            return Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            throw new UserError(
                    "The " + patternName + " property is not a regular expression: " + pattern);
        }
    }

    private Pattern getSkipUsesPattern(Map<String, String> options) {
        return getSkipPattern("skipUses", options);
    }

    private Pattern getOnlyUsesPattern(Map<String, String> options) {
        return getOnlyPattern("onlyUses", options);
    }

    private Pattern getSkipDefsPattern(Map<String, String> options) {
        return getSkipPattern("skipDefs", options);
    }

    private Pattern getOnlyDefsPattern(Map<String, String> options) {
        return getOnlyPattern("onlyDefs", options);
    }

    /**
     * Extract the value of the {@code skipFiles} option given the value of the options passed to
     * the checker.
     *
     * @param options the map of options and their values passed to the checker
     * @return the value of the {@code skipFiles} option
     */
    private Pattern getSkipFilesPattern(Map<String, String> options) {
        return getSkipPattern("skipFiles", options);
    }

    /**
     * Extract the value of the {@code onlyFiles} option given the value of the options passed to
     * the checker.
     *
     * @param options the map of options and their values passed to the checker
     * @return the value of the {@code onlyFiles} option
     */
    private Pattern getOnlyFilesPattern(Map<String, String> options) {
        return getOnlyPattern("onlyFiles", options);
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Type-checking
    //

    /**
     * {@inheritDoc}
     *
     * <p>Type-checkers are not supposed to override this. Instead override initChecker. This allows
     * us to handle BugInCF only here and doesn't require all overriding implementations to be aware
     * of BugInCF.
     *
     * @see AbstractProcessor#init(ProcessingEnvironment)
     * @see SourceChecker#initChecker()
     */
    @Override
    public void typeProcessingStart() {
        if (initFailed) {
            return;
        }
        try {
            super.typeProcessingStart();
            initChecker();
            if (this.messager == null) {
                messager = processingEnv.getMessager();
                messager.printMessage(
                        Diagnostic.Kind.WARNING,
                        "You have forgotten to call super.initChecker in your "
                                + "subclass of SourceChecker, "
                                + this.getClass()
                                + "! Please ensure your checker is properly initialized.");
            }
            if (shouldAddShutdownHook()) {
                Runtime.getRuntime().addShutdownHook(new Thread(this::shutdownHook));
            }
            if (!printedVersion && getBooleanOption("version")) {
                String version = getCheckerVersion();
                messager.printMessage(
                        Diagnostic.Kind.NOTE,
                        "Checker Framework " + (version == null ? "(unknown version)" : version));
                printedVersion = true;
            }
        } catch (RuntimeException | Error t) {
            logThrowable("SourceChecker.typeProcessingStart", t, null);
        }
    }

    @Override
    public void typeProcessingOver() {
        for (SourceChecker checker : getSubcheckers()) {
            checker.typeProcessingOver();
        }

        super.typeProcessingOver();
    }

    /**
     * Initialize the checker.
     *
     * @see AbstractProcessor#init(ProcessingEnvironment)
     */
    public void initChecker() {
        // Grab the Trees and Messager instances now; other utilities
        // (like Types and Elements) can be retrieved by subclasses.
        Trees trees = Trees.instance(processingEnv);
        assert trees != null;
        this.trees = trees;

        this.messager = processingEnv.getMessager();
        this.messagesProperties = createMessagesProperties();

        // Set the active options for this checker and all subcheckers.
        Map<String, String> options = getOptions();
        // getOptions determined the subcheckers, which can read options.
        if (invalidOptionError != null) {
            throw invalidOptionError;
        }
        if (parentChecker == null) {
            validateMode(options);
            validateAssumeAssertionsOption(options);
            validateInferenceWorkBudgetOption();
        }

        checkPermissiveAndConservativeDefaults();

        // Initialize all checkers and share supported lint options.
        for (SourceChecker checker : getSubcheckers()) {
            // Each checker should "support" all possible lint options - otherwise
            // subchecker A would complain about a lint option for subchecker B.
            checker.setSupportedLintOptions(this.getSupportedLintOptions());

            // initChecker validates the passed options, so call it after setting supported options
            // and lints.
            checker.initChecker();
        }

        this.visitor = createSourceVisitor();

        if (!getSubcheckers().isEmpty() && parentChecker == null) {
            messageStore = new TreeSet<>();
        }

        Collection<String> prefixes = getSuppressWarningsPrefixes();
        if (prefixes.isEmpty()
                || (prefixes.size() == 1 && prefixes.contains(SUPPRESS_ALL_PREFIX))) {
            throw new BugInCF(
                    "Checker must provide a SuppressWarnings prefix."
                            + " SourceChecker#getSuppressWarningsPrefixes was not overridden"
                            + " correctly.");
        }

        // Validate the lint flags, if they haven't been used already.
        if (this.activeLints == null) {
            this.activeLints = createActiveLints(getOptions());
        }

        printFilenames = getBooleanOption("filenames");
        warns = getBooleanOption("warns");
        showSuppressWarningsStrings = getBooleanOption("showSuppressWarningsStrings");
        requirePrefixInWarningSuppressions = getBooleanOption("requirePrefixInWarningSuppressions");
        showPrefixInWarningMessages = getBooleanOption("showPrefixInWarningMessages");
        warnUnneededSuppressions = getBooleanOption("warnUnneededSuppressions");
        dumpOnErrors = getBooleanOption("dumpOnErrors");
        useConservativeDefaultsSource = useConservativeDefault("source");
        usePermissiveDefaultsSource = usePermissiveDefault("source");
        onlyAnnotatedFor = getBooleanOption("onlyAnnotatedFor");
    }

    /** Output the warning about source level at most once. */
    private boolean warnedAboutSourceLevel = false;

    /**
     * If true, javac failed to compile the code or a previously-run annotation processor issued an
     * error.
     */
    private boolean javacErrored = false;

    /** Output the warning about memory at most once. */
    private boolean warnedAboutGarbageCollection = false;

    /**
     * The number of errors at the last exit of the type processor (that is, upon completion of
     * processing the previous compilation unit). At entry to the type processor, if the current
     * error count is higher, then javac must have issued an error. If javac issued an error, then
     * don't process the file, as it contains some Java errors.
     */
    private int errsOnLastExit = 0;

    /** The number of errors that this checker has reported; see {@link #getErrorCount}. */
    private int errorCount = 0;

    /**
     * Returns the requested (immediate) subchecker. A checker of a given class can only be run
     * once, so this returns the only such checker, or null if none was found. The caller must know
     * the exact checker class to request.
     *
     * @param <T> the class of the subchecker to return
     * @param checkerClass the class of the subchecker to return
     * @return the requested (immediate) subchecker or null if not found
     */
    @SuppressWarnings({
        "unchecked",
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    public <T extends SourceChecker> @Nullable T getSubchecker(Class<T> checkerClass) {
        for (SourceChecker checker : immediateSubcheckers) {
            if (checker.getClass() == checkerClass) {
                return (T) checker;
            }
        }
        return null;
    }

    /**
     * Computes the unmodifiable list of immediate subcheckers of this checker, in the order the
     * checkers need to be run.
     *
     * <p>Modifies the {@code alreadyInitializedSubcheckerMap} parameter by adding all recursively
     * newly instantiated subcheckers' class objects and instances. It is necessary to use a map
     * that preserves the order in which entries were inserted, such as LinkedHashMap or ArrayMap.
     *
     * @param alreadyInitializedSubcheckerMap subcheckers that have already been instantiated. Is
     *     modified by this method. Its point is to ensure that if two checkers A and B both depend
     *     on checker C, then checker C is instantiated and run only once, not twice.
     * @return the unmodifiable list of immediate subcheckers of this checker
     */
    protected List<SourceChecker> instantiateSubcheckers(
            Map<Class<? extends SourceChecker>, SourceChecker> alreadyInitializedSubcheckerMap) {
        Set<Class<? extends SourceChecker>> classesOfImmediateSubcheckers =
                getImmediateSubcheckerClasses();
        if (classesOfImmediateSubcheckers.isEmpty()) {
            return Collections.emptyList();
        }

        ArrayList<SourceChecker> immediateSubcheckers =
                new ArrayList<>(classesOfImmediateSubcheckers.size());

        // Performs a depth-first search for all checkers this checker depends on. The depth-first
        // search ensures that the collection has the correct order the checkers need to be run in.
        for (Class<? extends SourceChecker> subcheckerClass : classesOfImmediateSubcheckers) {
            SourceChecker subchecker = alreadyInitializedSubcheckerMap.get(subcheckerClass);
            if (subchecker != null) {
                // Add the already initialized subchecker to the list of immediate subcheckers so
                // that this checker can refer to it.
                immediateSubcheckers.add(subchecker);
                continue;
            }

            // The subchecker is not already initialized.  Do so.

            SourceChecker instance;
            try {
                instance = subcheckerClass.getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                throw new TypeSystemError("Could not create an instance of " + subcheckerClass, e);
            }
            instance.setParentChecker(this);
            immediateSubcheckers.add(instance);
            // Inherit the parent's lifecycle ownership: a host that drives this checker drives
            // its subcheckers too, since they are run from this checker's typeProcess.  Must
            // precede setProcessingEnvironment, which setExternallyDriven refuses to follow.
            instance.setExternallyDriven(this.isExternallyDriven());
            // Likewise the host's options: a subchecker reads them as its parent does.
            instance.hostOptions = this.hostOptions;
            instance.setProcessingEnvironment(this.processingEnv);
            instance.treePathCacher = this.getTreePathCacher();
            // Prevent the new checker from storing non-immediate subcheckers
            instance.subcheckers = Collections.emptyList();
            instance.immediateSubcheckers =
                    instance.instantiateSubcheckers(alreadyInitializedSubcheckerMap);
            alreadyInitializedSubcheckerMap.put(subcheckerClass, instance);
        }

        return Collections.unmodifiableList(immediateSubcheckers);
    }

    /**
     * Returns the list of all subcheckers (if any). This list is only non-empty for the one checker
     * that runs all other subcheckers. These are recursively instantiated via
     * instantiateSubcheckers() the first time this method is called if field {@code subcheckers} is
     * null. Assumes all checkers run on the same thread.
     *
     * @return the list of all subcheckers (if any)
     */
    public List<SourceChecker> getSubcheckers() {
        if (subcheckers == null) {
            // Instantiate the checkers this one depends on, if any.
            Map<Class<? extends SourceChecker>, SourceChecker> checkerMap = new ArrayMap<>(2);

            immediateSubcheckers = instantiateSubcheckers(checkerMap);

            subcheckers = Collections.unmodifiableList(new ArrayList<>(checkerMap.values()));
        }

        return subcheckers;
    }

    /**
     * Returns the shared TreePathCacher instance.
     *
     * @return the shared TreePathCacher instance
     */
    public TreePathCacher getTreePathCacher() {
        if (treePathCacher == null) {
            // In case it wasn't already set in instantiateSubcheckers.
            treePathCacher = new TreePathCacher();
        }
        return treePathCacher;
    }

    /**
     * Type-check the code using this checker's visitor.
     *
     * @see Processor#process(Set, RoundEnvironment)
     */
    @Override
    public void typeProcess(TypeElement e, TreePath p) {
        if (initFailed) {
            // typeProcessingStart did not run, so this checker has no visitor.
            return;
        }
        if (messageStore != null && parentChecker == null) {
            messageStore.clear();
        }

        // Errors (or other messages) issued via
        //   SourceChecker#message(Diagnostic.Kind, Object, String, Object...)
        // are stored in messageStore until all checkers have processed this compilation unit.
        // All other messages are printed immediately.  This includes errors issued because the
        // checker threw an exception.

        // Update errsOnLastExit for all checkers, so that no matter which one is run next, its test
        // of whether a Java error occurred is correct.

        Context context = ((JavacProcessingEnvironment) processingEnv).getContext();
        Log log = Log.instance(context);

        int numErrorsOfAllPreviousCheckers = this.errsOnLastExit;
        for (SourceChecker subchecker : getSubcheckers()) {
            subchecker.errsOnLastExit = numErrorsOfAllPreviousCheckers;
            subchecker.messageStore = messageStore;
            // Subcheckers store their findings in the shared messageStore, which this checker
            // flushes to the sink; they need to know a host is listening so that they capture each
            // finding's path while they are still visiting it.
            subchecker.diagnosticSink = diagnosticSink;
            int errorsBeforeTypeChecking = log.nerrors;

            subchecker.typeProcess(e, p);

            int errorsAfterTypeChecking = log.nerrors;
            numErrorsOfAllPreviousCheckers += errorsAfterTypeChecking - errorsBeforeTypeChecking;
        }

        this.errsOnLastExit = numErrorsOfAllPreviousCheckers;

        if (javacErrored) {
            return;
        }

        // Cannot use BugInCF here because it is outside of the try/catch for BugInCF.
        if (e == null) {
            messager.printMessage(Diagnostic.Kind.ERROR, "Refusing to process empty TypeElement");
            return;
        }
        if (p == null) {
            messager.printMessage(
                    Diagnostic.Kind.ERROR,
                    "Refusing to process empty TreePath in TypeElement: " + e);
            return;
        }

        visitDeclaration(p);
    }

    /**
     * Type-checks a package declaration: the {@code package} clause of a {@code package-info.java}.
     *
     * <p>The counterpart of {@link #typeProcess} for a compilation unit that declares no type, and
     * which {@link org.checkerframework.javacutil.AbstractTypeProcessor} therefore never dispatches
     * to {@code typeProcess}. It mirrors that method: subcheckers run first and in order, the
     * message store and error bookkeeping behave the same, and the visitor is driven the same way.
     * A package declaration contains no code, so the visitor reaches only the declaration
     * annotations written on it.
     *
     * @param e the package being processed
     * @param p the path to the package declaration
     */
    @Override
    public void packageProcess(PackageElement e, TreePath p) {
        if (messageStore != null && parentChecker == null) {
            messageStore.clear();
        }

        Context context = ((JavacProcessingEnvironment) processingEnv).getContext();
        Log log = Log.instance(context);

        int numErrorsOfAllPreviousCheckers = this.errsOnLastExit;
        for (SourceChecker subchecker : getSubcheckers()) {
            subchecker.errsOnLastExit = numErrorsOfAllPreviousCheckers;
            subchecker.messageStore = messageStore;
            subchecker.diagnosticSink = diagnosticSink;
            int errorsBeforeTypeChecking = log.nerrors;

            subchecker.packageProcess(e, p);

            int errorsAfterTypeChecking = log.nerrors;
            numErrorsOfAllPreviousCheckers += errorsAfterTypeChecking - errorsBeforeTypeChecking;
        }

        this.errsOnLastExit = numErrorsOfAllPreviousCheckers;

        if (javacErrored) {
            return;
        }

        if (e == null) {
            messager.printMessage(
                    Diagnostic.Kind.ERROR, "Refusing to process empty PackageElement");
            return;
        }
        if (p == null) {
            messager.printMessage(
                    Diagnostic.Kind.ERROR,
                    "Refusing to process empty TreePath in PackageElement: " + e);
            return;
        }

        visitDeclaration(p);
    }

    /**
     * Returns a message if the JVM spent much of the last minute on garbage collection.
     *
     * <p>This method is synchronized because {@link SystemPlume} keeps the history of garbage
     * collections in a static queue, which all compilations in the JVM use.
     *
     * @return a message about garbage collection, or null
     */
    private static synchronized @Nullable String gcUsageMessage() {
        return SystemPlume.gcUsageMessage(.25, 60);
    }

    /**
     * Runs the visitor over the declaration that {@code p} leads to, with the bookkeeping that both
     * {@link #typeProcess} and {@link #packageProcess} need: the one-time environment warnings, the
     * guard against an unattributable compilation unit, {@link #setRoot}, and the reporting of
     * stored messages.
     *
     * @param p the path to the declaration to visit
     */
    private void visitDeclaration(TreePath p) {
        if (visitor == null) {
            // typeProcessingStart invokes initChecker, which should have set the visitor. If the
            // field is still null, an exception occurred during initialization, which was already
            // logged there. Return before the warnings below, which use fields such as messager
            // that initChecker may not have set either.
            return;
        }

        Context context = ((JavacProcessingEnvironment) processingEnv).getContext();
        Log log = Log.instance(context);

        if (!warnedAboutGarbageCollection) {
            String gcUsageMessage = gcUsageMessage();
            if (gcUsageMessage != null) {
                boolean noWarnMemoryConstraints = getBooleanOption("noWarnMemoryConstraints");
                Diagnostic.Kind kind =
                        noWarnMemoryConstraints ? Diagnostic.Kind.NOTE : Diagnostic.Kind.WARNING;
                messager.printMessage(kind, gcUsageMessage);
                warnedAboutGarbageCollection = true;
            }
        }

        Source source = Source.instance(context);
        // Don't use source.allowTypeAnnotations() because that API changed after 9.
        // Also the enum constant Source.JDK1_8 was renamed at some point...
        if (!warnedAboutSourceLevel && source.compareTo(Source.lookup("8")) < 0) {
            messager.printMessage(
                    Diagnostic.Kind.WARNING,
                    "-source " + source.name + " does not support type annotations");
            warnedAboutSourceLevel = true;
        }

        // Skip a compilation unit that javac could not attribute: type-checking a broken AST
        // produces noise, not findings.  Log.nerrors is the signal for that in standalone mode,
        // where the only errors are javac's own.
        //
        // It is not a usable signal when a host drives the lifecycle.  Error Prone reports every
        // check's findings as javac diagnostics, so an ERROR from any check -- including this
        // checker's own findings, and unrelated checks such as SelfAssignment -- raises
        // Log.nerrors and would suppress checking of every compilation unit that follows.  A host
        // decides which classes to hand over, and javac's --should-stop=ifError=FLOW already keeps
        // an unattributable unit from reaching the host.
        if (!isExternallyDriven() && log.nerrors > this.errsOnLastExit) {
            this.errsOnLastExit = log.nerrors;
            javacErrored = true;
            return;
        }

        if (p.getCompilationUnit() != currentRoot) {
            setRoot(p.getCompilationUnit());
            if (printFilenames) {
                // TODO: Have a command-line option to turn the timestamps on/off too, because
                // they are nondeterministic across runs.

                // Add timestamp to indicate how long operations are taking.
                // Duplicate messages are suppressed, so this might not appear in front of every
                // " is type-checking " message (when a file takes less than a second to
                // type-check).
                message(
                        Diagnostic.Kind.NOTE,
                        Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
                message(
                        Diagnostic.Kind.NOTE,
                        "%s is type-checking %s",
                        (Object) this.getClass().getSimpleName(),
                        currentRoot.getSourceFile().getName());
            }
        }

        // Visit the attributed tree.
        try {
            visitor.visit(p);
            warnUnneededSuppressions();
        } catch (RuntimeException | Error t) {
            logThrowable("SourceChecker.visitDeclaration", t, p);
        } finally {
            // Also add possibly deferred diagnostics, which will get published back in
            // AbstractTypeProcessor.
            this.errsOnLastExit = log.nerrors;
            printStoredMessages(p.getCompilationUnit());
            if (!getSubcheckers().isEmpty()) {
                // Update errsOnLastExit to reflect the errors issued.
                this.errsOnLastExit = log.nerrors;
            }
        }
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Reporting type-checking errors; most clients use reportError() or reportWarning()
    //

    /**
     * Reports an error. By default, prints it to the screen via the compiler's internal messager.
     *
     * <p>Prefer a Tree: pass an Element only for a declaration that has none, such as one read from
     * bytecode. Under a host that collects diagnostics, such as the Error Prone plugin, an Element
     * declared in the current compilation unit is reported on its declaration; any other Element is
     * reported directly to javac, bypassing the host's severity and suppression.
     *
     * @param source the source position information; may be an Element or a Tree. Null means the
     *     error has no source position -- for example, it is issued while the checker is
     *     initializing, before any source file is processed -- and is reported against the
     *     compilation as a whole.
     * @param messageKey the message key
     * @param args arguments for interpolation in the string corresponding to the given message key
     */
    public void reportError(
            @Nullable Object source, @CompilerMessageKey String messageKey, Object... args) {
        report(source, Diagnostic.Kind.ERROR, messageKey, args);
    }

    /**
     * Reports a warning. By default, prints it to the screen via the compiler's internal messager.
     *
     * <p>Prefer a Tree: pass an Element only for a declaration that has none, such as one read from
     * bytecode. Under a host that collects diagnostics, such as the Error Prone plugin, an Element
     * declared in the current compilation unit is reported on its declaration; any other Element is
     * reported directly to javac, bypassing the host's severity and suppression.
     *
     * @param source the source position information; may be an Element or a Tree. Null means the
     *     warning has no source position -- for example, it is issued while the checker is
     *     initializing, before any source file is processed. Such a warning cannot be suppressed by
     *     a {@code @SuppressWarnings} annotation, because there is no declaration to write one on;
     *     only the {@code -AsuppressWarnings} command-line option suppresses it.
     * @param messageKey the message key
     * @param args arguments for interpolation in the string corresponding to the given message key
     */
    public void reportWarning(
            @Nullable Object source, @CompilerMessageKey String messageKey, Object... args) {
        report(source, Diagnostic.Kind.MANDATORY_WARNING, messageKey, args);
    }

    /**
     * Returns true if this checker should report its messages. A checker whose messages another
     * checker reports, too, returns false, and then drops every message that it reports through
     * {@link #reportError}, {@link #reportWarning}, or {@link #report(Object, DiagMessage)}.
     * Messages printed through {@link #message} are not affected.
     *
     * @return true if this checker should report its messages
     */
    protected boolean shouldReportMessages() {
        return true;
    }

    /**
     * Returns the number of errors that this checker has reported so far in this compilation,
     * through {@link #reportError} or {@link #report(Object, DiagMessage)}. Suppressed errors are
     * not counted. An error that {@code -Awarns} reports as a warning is counted.
     *
     * <p>The count does not include the errors of this checker's subcheckers; see {@link
     * #getSubcheckers}. Unlike javac's error count, it does not include errors from javac or from
     * other annotation processors, and it is also correct when a host, such as the Error Prone
     * plugin, rather than javac receives the checker's diagnostics. For example, an override of
     * {@link #typeProcessingOver} can use it to print a note if the checker reported an error.
     *
     * @return the number of errors that this checker has reported
     */
    public int getErrorCount() {
        return errorCount;
    }

    /**
     * Reports a diagnostic message. By default, prints it to the screen via the compiler's internal
     * messager.
     *
     * <p>It is rare to use this method. Most clients should use {@link #reportError} or {@link
     * #reportWarning}.
     *
     * @param source the source position information; may be an Element or a Tree. Null means the
     *     message has no source position -- for example, it is issued while the checker is
     *     initializing, before any source file is processed -- and is reported against the
     *     compilation as a whole.
     * @param d the diagnostic message
     */
    public void report(@Nullable Object source, DiagMessage d) {
        report(source, d.getKind(), d.getMessageKey(), d.getFixes(), d.getNote(), d.getArgs());
    }

    /**
     * Reports a diagnostic message. By default, it prints it to the screen via the compiler's
     * internal messager; however, it might also store it for later output.
     *
     * @param source the source position information; may be an Element or a Tree. Null means the
     *     message has no source position -- for example, it is issued while the checker is
     *     initializing, before any source file is processed. Such a message is reported against the
     *     compilation as a whole, and only the {@code -AsuppressWarnings} command-line option can
     *     suppress it: a {@code @SuppressWarnings} annotation cannot, because there is no
     *     declaration to write one on.
     * @param kind the type of message
     * @param messageKey the message key
     * @param args arguments for interpolation in the string corresponding to the given message key
     */
    private void report(
            @Nullable Object source,
            Diagnostic.Kind kind,
            @CompilerMessageKey String messageKey,
            Object... args) {
        report(source, kind, messageKey, Collections.emptyList(), null, args);
    }

    /**
     * Reports a diagnostic message, possibly with suggested fixes. See {@link #report(Object,
     * Diagnostic.Kind, String, Object...)}; this overload additionally carries {@code fixes}, which
     * a host (e.g. the Error Prone plugin) may offer and which standalone javac ignores.
     *
     * @param source the source position information; may be an Element or a Tree, or null
     * @param kind the type of message
     * @param messageKey the message key
     * @param fixes machine-applicable suggested fixes for this diagnostic (possibly empty)
     * @param note a note that explains the diagnostic, appended to the message text, or null; see
     *     {@link DiagMessage#withNote}
     * @param args arguments for interpolation in the string corresponding to the given message key
     */
    @SuppressWarnings("formatter:format.string.invalid") // arg is a format string or a property key
    private void report(
            @Nullable Object source,
            Diagnostic.Kind kind,
            @CompilerMessageKey String messageKey,
            List<SuggestedFixData> fixes,
            @Nullable DiagMessage note,
            Object... args) {
        assert messagesProperties != null : "null messagesProperties";

        if (!shouldReportMessages()) {
            return;
        }
        if (shouldSuppressWarnings(source, messageKey)) {
            return;
        }
        Object preciseSource = source == null ? null : getSourceWithPrecisePosition(source);

        for (int i = 0; i < args.length; ++i) {
            args[i] = processErrorMessageArg(args[i]);
        }

        if (kind == Diagnostic.Kind.NOTE) {
            System.err.println("(NOTE) " + String.format(messageKey, args));
            return;
        }

        String defaultFormat = "(" + messageKey + ")";
        // The test framework passes -Anomsgtext, so check here that the key has message text.
        assert !fullMessageOf(messageKey, defaultFormat).equals(defaultFormat)
                : "No message text for key \"" + messageKey + "\" in " + getClass().getName();
        String prefix;
        String fmtString;
        if (getBooleanOption("nomsgtext")) {
            prefix = defaultFormat;
            fmtString = null;
        } else if (getBooleanOption("detailedmsgtext")) {
            // The -Adetailedmsgtext command-line option was given, so output
            // a stylized error message for easy parsing by a tool.
            prefix = detailedMsgTextPrefix(source, defaultFormat, args);
            fmtString = fullMessageOf(messageKey, defaultFormat);
        } else {
            prefix = "[" + suppressWarningsString(messageKey) + "] ";
            fmtString = fullMessageOf(messageKey, defaultFormat);
        }
        String messageText;
        try {
            messageText = prefix + (fmtString == null ? "" : String.format(fmtString, args));
        } catch (Exception e) {
            throw new BugInCF(
                    String.format(
                            "Invalid format string or number of args for %s: \"%s\" args: %s",
                            messageKey, fmtString, Arrays.toString(args)),
                    e);
        }
        if (note != null && fmtString != null) {
            // Not with -Anomsgtext, which prints only the message key.
            messageText += System.lineSeparator() + formatNote(note);
        }

        if (kind == Diagnostic.Kind.ERROR) {
            ++errorCount;
            if (warns) {
                kind = Diagnostic.Kind.MANDATORY_WARNING;
            }
        }

        if (getBooleanOption("onelinemsg")) {
            // Use a virgule (/), as indicates a line break in poetry.
            messageText = messageText.replace(System.lineSeparator(), " / ");
        }

        if (preciseSource == null) {
            // The message has no source position; report it against the compilation as a whole.
            messager.printMessage(kind, messageText);
        } else if (preciseSource instanceof Element) {
            Element elt = (Element) preciseSource;
            // A sink positions findings by tree, so report on the element's declaration if we can.
            Tree declTree = diagnosticSink == null ? null : declarationInCurrentRoot(elt);
            if (declTree != null) {
                printOrStoreMessage(kind, messageText, declTree, currentRoot, fixes);
            } else {
                messager.printMessage(kind, messageText, elt);
            }
        } else if (preciseSource instanceof Tree) {
            printOrStoreMessage(kind, messageText, (Tree) preciseSource, currentRoot, fixes);
        } else {
            throw new BugInCF(
                    "invalid position source of class "
                            + preciseSource.getClass()
                            + ": "
                            + preciseSource);
        }
    }

    /**
     * Returns the declaration tree of {@code elt} if it is in the current compilation unit, so that
     * a finding reported on an element can reach the {@link DiagnosticSink} like one reported on a
     * tree. A finding sent to javac's {@code Messager} instead bypasses the host: under the Error
     * Prone plugin it ignores the check's severity and {@code @SuppressWarnings}, and an error
     * raises javac's error count, after which Error Prone stops analyzing later compilation units.
     *
     * <p>Returns null for an element without source (read from bytecode) and for one declared in
     * another compilation unit: the host positions a finding within the unit it is analyzing, so
     * such a finding is left to the {@code Messager}, as in standalone mode.
     *
     * @param elt the element a finding is reported on
     * @return the declaration tree of {@code elt} in the current compilation unit, or null
     */
    private @Nullable Tree declarationInCurrentRoot(Element elt) {
        if (currentRoot == null) {
            return null;
        }
        Tree tree = trees.getTree(elt);
        if (tree == null || pathToTree(tree) == null) {
            return null;
        }
        return tree;
    }

    /**
     * This method improves the source position information for message reporting. If the given
     * {@code source} does not have a precise location, it will try to return an object with a
     * precise location that encloses the {@code source}; otherwise, it simply returns the {@code
     * source}.
     *
     * <p>Currently, missing position only happens to artificial trees generated by the compiler.
     * For example, a lambda expression "s -&gt; ..." in the source code can be de-sugared into
     * "(Type s) -&gt; ..." in the corresponding {@link Tree}, where the "Type" {@link Tree} is an
     * artificial tree.
     *
     * @param source the original source position information; may be an Element or a Tree
     * @return a source that may have more precise position information
     */
    private Object getSourceWithPrecisePosition(Object source) {
        if (!(source instanceof JCTree)) {
            return source;
        }

        JCTree tree = (JCTree) source;
        if (tree.getPreferredPosition() != Position.NOPOS) {
            return tree;
        }

        TreePath path = pathToTree(tree);
        if (path == null) {
            return tree;
        }

        // find the first parent in AST path that has a precise preferred position
        while (((JCTree) path.getLeaf()).getPreferredPosition() == Position.NOPOS
                && path.getParentPath() != null) {
            path = path.getParentPath();
        }
        return path.getLeaf();
    }

    /**
     * Print a non-localized message using the javac messager. This is preferable to using
     * System.out or System.err, but should only be used for exceptional cases that don't happen in
     * correct usage. Localized messages should be raised using {@link #reportError}, {@link
     * #reportWarning}, etc.
     *
     * @param kind the kind of message to print
     * @param msg the message text
     * @param args optional arguments to substitute in the message
     * @see SourceChecker#report(Object, DiagMessage)
     */
    @FormatMethod
    public void message(Diagnostic.Kind kind, String msg, Object... args) {
        message(kind, String.format(msg, args));
    }

    /**
     * Print a non-localized message using the javac messager. This is preferable to using
     * System.out or System.err, but should only be used for exceptional cases that don't happen in
     * correct usage. Localized messages should be raised using {@link #reportError}, {@link
     * #reportWarning}, etc.
     *
     * @param kind the kind of message to print
     * @param msg the message text
     * @see SourceChecker#report(Object, DiagMessage)
     */
    public void message(javax.tools.Diagnostic.Kind kind, String msg) {
        if (messager == null) {
            // If this method is called before initChecker() sets the field
            messager = processingEnv.getMessager();
        }
        messager.printMessage(kind, msg);
    }

    /**
     * Print the given message.
     *
     * @param msg the message to print x
     */
    private void printMessage(String msg) {
        if (messager == null) {
            // If this method is called before initChecker() sets the field
            messager = processingEnv.getMessager();
        }
        messager.printMessage(Diagnostic.Kind.ERROR, msg);
    }

    /**
     * Like {@link SourceChecker#getSuppressWarningsPrefixes()}, but includes all prefixes supported
     * by this checker or any of its subcheckers. Does not guarantee that the result is in any
     * particular order. The result is immutable.
     *
     * @return the suppress warnings prefixes supported by this checker or any of its subcheckers
     */
    public Collection<String> getSuppressWarningsPrefixesOfSubcheckers() {
        if (this.suppressWarningsPrefixesOfSubcheckers == null) {
            Collection<String> prefixes = getSuppressWarningsPrefixes();
            for (SourceChecker subchecker : getSubcheckers()) {
                prefixes.addAll(subchecker.getSuppressWarningsPrefixes());
            }
            this.suppressWarningsPrefixesOfSubcheckers = ImmutableSet.copyOf(prefixes);
        }
        return this.suppressWarningsPrefixesOfSubcheckers;
    }

    /**
     * Internal implementation of diagnostic reporting; callers use {@link #reportError} or {@link
     * #reportWarning}.
     *
     * <p>Stores the message (for compound checkers, which sort all messages by location before
     * outputting them) or prints it. Carries machine-applicable suggested fixes, which a host (e.g.
     * the Error Prone plugin) may offer and which standalone javac ignores.
     *
     * @param kind the kind of message to print
     * @param message the message text
     * @param source the source code position of the diagnostic message
     * @param root the compilation unit
     * @param fixes suggested fixes for this diagnostic (possibly empty)
     */
    private void printOrStoreMessage(
            javax.tools.Diagnostic.Kind kind,
            String message,
            Tree source,
            CompilationUnitTree root,
            List<SuggestedFixData> fixes) {
        assert this.currentRoot == root;
        // Thread.currentThread().getStackTrace() walks the entire JVM stack and allocates a
        // StackTraceElement[] on every reported diagnostic.  The trace is only consulted by
        // printStackTrace() when -AdumpOnErrors is set, so skip the capture in the common case.
        StackTraceElement[] trace =
                dumpOnErrors ? Thread.currentThread().getStackTrace() : EMPTY_STACK_TRACE;
        // A host needs the finding's path; capture it here, while the visitor is still at the
        // finding and the path cache holds it (the suppression check just looked it up).  Messages
        // are flushed after the visit, by which point the same lookup rescans the whole
        // compilation unit -- quadratic in the number of findings in a file.  javac needs no path,
        // so this is skipped when no host is listening.
        TreePath path = diagnosticSink == null ? null : pathToTree(source);
        if (messageStore == null) {
            printOrStoreMessage(kind, message, source, root, path, trace, fixes);
        } else {
            CheckerMessage checkerMessage =
                    new CheckerMessage(kind, message, source, path, this, trace, fixes);
            messageStore.add(checkerMessage);
        }
    }

    /** Sentinel for "no stack trace was captured" -- shared across all checkers. */
    private static final StackTraceElement[] EMPTY_STACK_TRACE = new StackTraceElement[0];

    /**
     * Internal implementation of diagnostic reporting; callers use {@link #reportError} or {@link
     * #reportWarning}.
     *
     * <p>Prints or hands off the message together with machine-applicable suggested fixes. When a
     * {@link DiagnosticSink} is installed, the message and fixes are passed to it via {@link
     * DiagnosticSink#report}; otherwise (standalone javac) the message is printed through javac's
     * {@code Trees} and the fixes are ignored.
     *
     * @param kind the kind of message to print
     * @param message the message text
     * @param source the source code position of the diagnostic message
     * @param root the compilation unit
     * @param path the path to {@code source}, or null; only a {@link DiagnosticSink} uses it
     * @param trace the stack trace where the checker encountered an error; printed under {@code
     *     -AdumpOnErrors}
     * @param fixes suggested fixes for this diagnostic (possibly empty)
     */
    private void printOrStoreMessage(
            javax.tools.Diagnostic.Kind kind,
            String message,
            Tree source,
            CompilationUnitTree root,
            @Nullable TreePath path,
            StackTraceElement[] trace,
            List<SuggestedFixData> fixes) {
        if (diagnosticSink != null) {
            // A host (e.g. the Error Prone plugin) is intercepting findings; hand off the neutral
            // (kind, message, source, root, path, fixes) values instead of printing through javac's
            // Trees.  A host with no fix pipeline simply ignores the fixes.
            diagnosticSink.report(kind, message, source, root, path, fixes);
            return;
        }
        Trees.instance(processingEnv).printMessage(kind, message, source, root);
        printStackTrace(trace);
    }

    /**
     * Output the given stack trace if the "dumpOnErrors" option is enabled.
     *
     * @param trace stack trace when the checker encountered a warning/error
     */
    private void printStackTrace(StackTraceElement[] trace) {
        if (dumpOnErrors) {
            StringJoiner msg = new StringJoiner(System.lineSeparator());
            for (StackTraceElement elem : trace) {
                msg.add("\tat " + elem);
            }
            message(Diagnostic.Kind.NOTE, msg.toString());
        }
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Diagnostic message formatting
    //

    /**
     * Returns the localized long message corresponding to this key. If not found, tries suffixes of
     * this key, stripping off dot-separated prefixes. If still not found, returns {@code
     * defaultValue}.
     *
     * @param messageKey a message key
     * @param defaultValue a default value to use if {@code messageKey} is not a message key
     * @return the localized long message corresponding to this key or a suffix, or {@code
     *     defaultValue}
     */
    protected String fullMessageOf(String messageKey, String defaultValue) {
        String key = messageKey;

        do {
            String messageForKey = messagesProperties.getProperty(key);
            if (messageForKey != null) {
                return messageForKey;
            }

            int dot = key.indexOf('.');
            if (dot < 0) {
                return defaultValue;
            }
            key = key.substring(dot + 1);
        } while (true);
    }

    /**
     * Process an argument to an error message before it is passed to String.format.
     *
     * <p>This implementation expands the argument if it is exactly a message key.
     *
     * <p>By contrast, {@link #fullMessageOf} processes the message key itself but not the
     * arguments, and tries suffixes.
     *
     * @param arg the argument
     * @return the result after processing
     */
    protected Object processErrorMessageArg(Object arg) {
        // Check to see if the argument itself is a property to be expanded
        if (arg instanceof String) {
            return messagesProperties.getProperty((String) arg, (String) arg);
        } else {
            return arg;
        }
    }

    /**
     * Returns the text of a note that explains a diagnostic.
     *
     * @param note a note; see {@link DiagMessage#withNote}
     * @return the text of the note
     */
    @SuppressWarnings("formatter:format.string.invalid") // the note's key is a property key
    private String formatNote(DiagMessage note) {
        Object[] noteArgs = note.getArgs().clone();
        for (int i = 0; i < noteArgs.length; ++i) {
            noteArgs[i] = processErrorMessageArg(noteArgs[i]);
        }
        String noteKey = note.getMessageKey();
        String defaultFormat = "(" + noteKey + ")";
        String fmtString = fullMessageOf(noteKey, defaultFormat);
        assert !fmtString.equals(defaultFormat)
                : "No message text for note key \"" + noteKey + "\" in " + getClass().getName();
        return String.format(fmtString, noteArgs);
    }

    /** Separates parts of a "detailed message", to permit easier parsing. */
    public static final String DETAILS_SEPARATOR = " $$ ";

    /**
     * Returns all but the message key part of the message format output by {@code
     * -Adetailedmsgtext}.
     *
     * @param source the object from which to obtain source position information; may be an Element,
     *     a Tree, or null
     * @param defaultFormat the message key, in parentheses
     * @param args arguments for interpolation in the string corresponding to the given message key
     * @return the first part of the message format output by {@code -Adetailedmsgtext}
     */
    private String detailedMsgTextPrefix(
            @Nullable Object source, String defaultFormat, Object[] args) {
        StringJoiner sj = new StringJoiner(DETAILS_SEPARATOR);

        // The parts, separated by " $$ " (DETAILS_SEPARATOR), are:

        // (1) error key
        sj.add(defaultFormat);

        // (2) number of additional tokens, and those tokens; this depends on the error message, and
        // an example is the found and expected types. A line break in a token is printed as " / ".
        if (args != null) {
            sj.add(Integer.toString(args.length));
            for (Object arg : args) {
                // Keep each argument on one line, so that the parts before the human-readable
                // message are on the first line of the message.
                sj.add(Objects.toString(arg).replace(System.lineSeparator(), " / "));
            }
        } else {
            // Output 0 for null arguments.
            sj.add(Integer.toString(0));
        }

        // (3) The error position, as starting and ending characters in the source file.
        sj.add(detailedMsgTextPositionString(sourceToTree(source), currentRoot));

        // (4) The human-readable error message will be added by the caller.
        sj.add(""); // Add DETAILS_SEPARATOR at the end.
        return sj.toString();
    }

    /**
     * Returns the most specific warning suppression string for the warning/error being printed.
     *
     * <ul>
     *   <li>If {@code -AshowSuppressWarningsStrings} was supplied on the command line, this is
     *       {@code [checkername1, checkername2]:msg}, where each {@code checkername} is a checker
     *       name or "allcheckers".
     *   <li>If {@code -ArequirePrefixInWarningSuppressions} or {@code
     *       -AshowPrefixInWarningMessages} was supplied on the command line, this is {@code
     *       checkername:msg} (where {@code checkername} may be "allcheckers").
     *   <li>Otherwise, it is just {@code msg}.
     * </ul>
     *
     * @param messageKey the simple, checker-specific error message key
     * @return the most specific SuppressWarnings string for the warning/error being printed
     */
    protected String suppressWarningsString(String messageKey) {
        if (showSuppressWarningsStrings) {
            Collection<String> prefixes = this.getSuppressWarningsPrefixes();
            // Build the list, excluding SUPPRESS_ALL_PREFIX (it is re-added at the end if
            // useAllcheckersPrefix).
            List<String> list = new ArrayList<>(prefixes.size());
            for (String p : prefixes) {
                if (!p.equals(SUPPRESS_ALL_PREFIX)) {
                    list.add(p);
                }
            }
            // Make sure "allcheckers" is at the end of the list.
            if (useAllcheckersPrefix) {
                list.add(SUPPRESS_ALL_PREFIX);
            }
            return list + ":" + messageKey;
        } else if (requirePrefixInWarningSuppressions || showPrefixInWarningMessages) {
            // If the warning key must be prefixed with a prefix (a checker name), then add that to
            // the SuppressWarnings string that is printed.
            return getWarningMessagePrefix() + ":" + messageKey;
        } else {
            return messageKey;
        }
    }

    /**
     * Convert a Tree, Element, or null, into a Tree or null.
     *
     * @param source the object from which to obtain source position information; may be an Element,
     *     a Tree, or null
     * @return the tree associated with the given source object, or null if none
     */
    private @Nullable Tree sourceToTree(@Nullable Object source) {
        if (source instanceof Element) {
            return trees.getTree((Element) source);
        } else if (source instanceof Tree) {
            return (Tree) source;
        } else if (source == null) {
            return null;
        } else {
            throw new BugInCF("Unexpected source %s [%s]", source, source.getClass());
        }
    }

    /**
     * For the given tree, compute the source positions for that tree. Return a "tuple"-like string
     * (e.g. "( 1, 200 )" ) that contains the start and end position of the tree in the current
     * compilation unit. Used only by the -Adetailedmsgtext output format.
     *
     * @param tree tree to locate within the current compilation unit
     * @param currentRoot the current compilation unit
     * @return a tuple string representing the range of characters that tree occupies in the source
     *     file, or the empty string if {@code tree} is null
     */
    private String detailedMsgTextPositionString(
            @Nullable Tree tree, CompilationUnitTree currentRoot) {
        if (tree == null) {
            return "";
        }

        long start = TreeUtils.getStartPosition(tree);
        long end = TreeUtils.getEndPosition(currentRoot, tree);

        return "( " + start + ", " + end + " )";
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Lint options ("-Alint:xxxx" and "-Alint:-xxxx")
    //

    /**
     * Determine which lint options are active.
     *
     * @param options the command-line options
     * @return the active lint options
     */
    private Set<String> createActiveLints(Map<String, String> options) {
        if (!options.containsKey("lint")) {
            return Collections.emptySet();
        }

        String lintString = options.get("lint");
        if (lintString == null) {
            return Collections.singleton("all");
        }

        List<String> lintStrings = SystemUtil.COMMA_SPLITTER.splitToList(lintString);
        Set<String> activeLint = ArraySet.newArraySetOrHashSet(lintStrings.size());
        for (String s : lintStrings) {
            if (!this.getSupportedLintOptions().contains(s)
                    && !(s.charAt(0) == '-'
                            && this.getSupportedLintOptions().contains(s.substring(1)))
                    && !s.equals("all")
                    && !s.equals("none")) {
                this.messager.printMessage(
                        Diagnostic.Kind.WARNING,
                        "Unsupported lint option: "
                                + s
                                + "; All options: "
                                + this.getSupportedLintOptions());
            }

            activeLint.add(s);
            if (s.equals("none")) {
                activeLint.add("-all");
            }
        }

        return Collections.unmodifiableSet(activeLint);
    }

    /**
     * Determines the value of the lint option with the given name. Just as <a
     * href="https://docs.oracle.com/javase/7/docs/technotes/guides/javac/index.html">javac</a> uses
     * "-Xlint:xxx" to enable and "-Xlint:-xxx" to disable option xxx, annotation-related lint
     * options are enabled with "-Alint:xxx" and disabled with "-Alint:-xxx".
     *
     * @throws IllegalArgumentException if the option name is not recognized via the {@link
     *     SupportedLintOptions} annotation or the {@link SourceChecker#getSupportedLintOptions}
     *     method
     * @param name the name of the lint option to check for
     * @return true if the lint option was given, false if it was not given or was given prepended
     *     with a "-"
     * @see SourceChecker#getLintOption(String, boolean)
     */
    public final boolean getLintOption(String name) {
        return getLintOption(name, false);
    }

    /**
     * Determines the value of the lint option with the given name. Just as <a
     * href="https://docs.oracle.com/javase/7/docs/technotes/tools/windows/javac.html">javac</a>
     * uses "-Xlint:xxx" to enable and "-Xlint:-xxx" to disable option xxx, annotation-related lint
     * options are enabled with "-Alint=xxx" and disabled with "-Alint=-xxx".
     *
     * @throws IllegalArgumentException if the option name is not recognized via the {@link
     *     SupportedLintOptions} annotation or the {@link SourceChecker#getSupportedLintOptions}
     *     method
     * @param name the name of the lint option to check for
     * @param def the default option value, returned if the option was not given
     * @return true if the lint option was given, false if it was given prepended with a "-", or
     *     {@code def} if it was not given at all
     * @see SourceChecker#getLintOption(String)
     * @see SourceChecker#getOption(String)
     */
    public final boolean getLintOption(String name, boolean def) {
        if (!this.getSupportedLintOptions().contains(name)) {
            throw new UserError("Illegal lint option: " + name);
        }

        // This is only needed if initChecker() has not yet been called.
        if (activeLints == null) {
            activeLints = createActiveLints(getOptions());
        }

        if (activeLints.isEmpty()) {
            return def;
        }

        String tofind = name;
        while (tofind != null) {
            if (activeLints.contains(tofind)) {
                return true;
            } else if (activeLints.contains("-" + tofind)) {
                return false;
            }

            tofind = parentOfOption(tofind);
        }

        return def;
    }

    /**
     * Set the value of the lint option with the given name. Just as <a
     * href="https://docs.oracle.com/javase/7/docs/technotes/tools/windows/javac.html">javac</a>
     * uses "-Xlint:xxx" to enable and "-Xlint:-xxx" to disable option xxx, annotation-related lint
     * options are enabled with "-Alint=xxx" and disabled with "-Alint=-xxx". This method can be
     * used by subclasses to enforce having certain lint options enabled/disabled.
     *
     * @throws IllegalArgumentException if the option name is not recognized via the {@link
     *     SupportedLintOptions} annotation or the {@link SourceChecker#getSupportedLintOptions}
     *     method
     * @param name the name of the lint option to set
     * @param val the option value
     * @see SourceChecker#getLintOption(String)
     * @see SourceChecker#getLintOption(String,boolean)
     */
    protected final void setLintOption(String name, boolean val) {
        if (!this.getSupportedLintOptions().contains(name)) {
            throw new UserError("Illegal lint option: " + name);
        }

        /* TODO: warn if the option is also provided on the command line(?)
        boolean exists = false;
        if (!activeLints.isEmpty()) {
            String tofind = name;
            while (tofind != null) {
                if (activeLints.contains(tofind) || // direct
                        activeLints.contains(String.format("-%s", tofind)) || // negation
                        activeLints.contains(tofind.substring(1))) { // name was negation
                    exists = true;
                }
                tofind = parentOfOption(tofind);
            }
        }

        if (exists) {
            // TODO: Issue warning?
        }
        TODO: assert that name doesn't start with '-'
        */

        Set<String> newlints = ArraySet.newArraySetOrHashSet(activeLints.size() + 1);
        newlints.addAll(activeLints);
        if (val) {
            newlints.add(name);
        } else {
            newlints.add("-" + name);
        }
        activeLints = Collections.unmodifiableSet(newlints);
    }

    /**
     * Helper method to find the parent of a lint key. The lint hierarchy level is denoted by a
     * colon ':'. 'all' is the root for all hierarchy.
     *
     * <pre>
     * Example
     *    cast:unsafe &rarr; cast
     *    cast        &rarr; all
     *    all         &rarr; {@code null}
     * </pre>
     *
     * @param name the lint key whose parest to find
     * @return the parent of the lint key
     */
    private @Nullable String parentOfOption(String name) {
        if (name.equals("all")) {
            return null;
        }
        int colonIndex = name.lastIndexOf(':');
        if (colonIndex != -1) {
            return name.substring(0, colonIndex);
        } else {
            return "all";
        }
    }

    /**
     * Returns the set of subchecker classes on which this checker depends. ("Depends" means the
     * checkers that are subcheckers of the current checker rather than a subchecker of some other
     * checker.) Returns an empty set if this checker does not depend on any others.
     *
     * <p>If this checker should run multiple independent checkers and not contain a type system,
     * then subclass {@link AggregateChecker}.
     *
     * <p>Subclasses should override this method to specify subcheckers. If they do so, they should
     * call the super implementation of this method and add dependencies to the returned set so that
     * checkers required for reflection resolution are included if reflection resolution is
     * requested.
     *
     * <p>If a checker should be added or not based on a command line option, use {@link
     * #getOptionsNoSubcheckers()} or {@link #getBooleanOptionNoSubcheckers(String)} to avoid
     * recursively calling this method.
     *
     * <p>Each subchecker of this checker may also depend on other checkers. If this checker and one
     * of its subcheckers both depend on a third checker, that checker will only be instantiated
     * once.
     *
     * <p>Though each checker is run on a whole compilation unit before the next checker is run,
     * error and warning messages are collected and sorted based on the location in the source file
     * before being printed (see {@code printOrStoreMessage}).
     *
     * <p>WARNING: Circular dependencies are not supported. (In other words, if checker A depends on
     * checker B, checker B cannot depend on checker A.) The Checker Framework does not check for
     * circularity. Make sure no circular dependencies are created when overriding this method.
     *
     * <p>This method is protected so it can be overridden, but it should only be called internally
     * by {@link SourceChecker}.
     *
     * @return the subchecker classes on which this checker depends; will be modified by callees
     */
    // This is never looked up in, but it is iterated over (and added to, which does a lookup).
    protected Set<Class<? extends SourceChecker>> getImmediateSubcheckerClasses() {
        // This must return a modifiable set because clients modify it.
        // Most checkers have 1 or fewer subcheckers.
        LinkedHashSet<Class<? extends SourceChecker>> result =
                new LinkedHashSet<>(MapsP.mapCapacity(2));
        if (shouldResolveReflection()) {
            result.add(MethodValChecker.class);
        }
        return result;
    }

    /**
     * Returns true if reflection should be resolved.
     *
     * @return true if reflection should be resolved
     */
    public boolean shouldResolveReflection() {
        try {
            return getResolveReflectionOption();
        } catch (UserError e) {
            // This method determines the subcheckers, so an error cannot be reported yet.
            setInvalidOptionError(e);
            return false;
        }
    }

    /**
     * Returns true if {@code -AresolveReflection} is enabled. Its value can also be {@code debug}.
     *
     * @return true if {@code -AresolveReflection} is enabled
     */
    private boolean getResolveReflectionOption() {
        Map<String, String> options = getOptionsNoSubcheckers();
        if (!options.containsKey("resolveReflection")) {
            return false;
        }
        String value = options.get("resolveReflection");
        if ("debug".equals(value)) {
            return true;
        }
        Boolean result = parseBoolean(value);
        if (result == null) {
            throw invalidOptionValue("resolveReflection", "true, false, on, off, or debug", value);
        }
        return result;
    }

    /**
     * Returns the name of a class related to a given one, by replacing "Checker" or "Subchecker" by
     * {@code replacement}.
     *
     * @param checkerClass the checker class
     * @param replacement the string that replaces "Checker" or "Subchecker"
     * @return the name of the related class
     */
    @SuppressWarnings("signature") // string manipulation of @ClassGetName string
    public static @ClassGetName String getRelatedClassName(
            Class<?> checkerClass, String replacement) {
        return checkerClass
                .getName()
                .replace("Checker", replacement)
                .replace("Subchecker", replacement);
    }

    /**
     * Returns the lint options recognized by this checker. Lint options are those which can be
     * checked for via {@link SourceChecker#getLintOption}.
     *
     * @return an unmodifiable {@link Set} of the lint options recognized by this checker
     */
    public Set<String> getSupportedLintOptions() {
        if (supportedLints == null) {
            supportedLints = Collections.unmodifiableSet(createSupportedLintOptions());
        }
        return supportedLints;
    }

    /**
     * Compute the set of supported lint options for this checker and its subcheckers.
     *
     * @return the set of supported lint options for this checker and its subcheckers
     */
    protected Set<String> createSupportedLintOptions() {
        Set<String> lintSet = new HashSet<>(getDeclaredLintOptions());

        SourceChecker parent = this.parentChecker;
        while (parent != null) {
            lintSet.addAll(parent.getDeclaredLintOptions());
            parent = parent.parentChecker;
        }

        for (SourceChecker checker : getSubcheckers()) {
            lintSet.addAll(checker.createSupportedLintOptions());
        }
        return lintSet;
    }

    /**
     * Returns the raw lint options declared directly on this checker's class and its superclasses
     * via {@link SupportedLintOptions}.
     *
     * @return the raw lint options declared on this checker's class hierarchy
     */
    private Set<String> getDeclaredLintOptions() {
        if (declaredLintOptions == null) {
            Set<String> lintSet = new HashSet<>();
            for (Class<?> clazz : getClassHierarchy()) {
                SupportedLintOptions sl = clazz.getDeclaredAnnotation(SupportedLintOptions.class);
                if (sl != null) {
                    Collections.addAll(lintSet, sl.value());
                }
            }
            declaredLintOptions = Collections.unmodifiableSet(lintSet);
        }
        return declaredLintOptions;
    }

    /**
     * Set the supported lint options.
     *
     * @param newLints the new supported lint options, which replace any existing ones
     */
    private void setSupportedLintOptions(Set<String> newLints) {
        supportedLints = newLints;
    }

    /**
     * Returns the values of {@code -Amode} that this checker and its subcheckers recognize. Each
     * names a group of options; see {@link #addOptionsForMode}.
     *
     * @return an unmodifiable set of supported mode names
     */
    public final Set<String> getSupportedModes() {
        if (supportedModes == null) {
            supportedModes = Collections.unmodifiableSet(createSupportedModes());
        }
        return supportedModes;
    }

    /**
     * Computes the result of {@link #getSupportedModes}, from the {@link SupportedModes}
     * annotations on this checker's class hierarchy, its parent checkers, and from its subcheckers.
     *
     * @return the supported mode names
     */
    protected Set<String> createSupportedModes() {
        Set<String> result = new HashSet<>(getDeclaredModes());

        SourceChecker parent = this.parentChecker;
        while (parent != null) {
            result.addAll(parent.getDeclaredModes());
            parent = parent.parentChecker;
        }

        for (SourceChecker checker : getSubcheckers()) {
            result.addAll(checker.createSupportedModes());
        }
        return result;
    }

    /**
     * Returns the raw mode names declared directly on this checker's class and its superclasses via
     * {@link SupportedModes}.
     *
     * @return the raw modes declared on this checker's class hierarchy
     */
    private Set<String> getDeclaredModes() {
        if (declaredModes == null) {
            Set<String> result = new HashSet<>();
            for (Class<?> clazz : getClassHierarchy()) {
                SupportedModes annotation = clazz.getDeclaredAnnotation(SupportedModes.class);
                if (annotation != null) {
                    Collections.addAll(result, annotation.value());
                }
            }
            declaredModes = Collections.unmodifiableSet(result);
        }
        return declaredModes;
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Regular (non-lint) options ("-Axxxx")
    //

    /**
     * Determine which options are active.
     *
     * @param options all provided options
     * @return a value for {@link #activeOptions}
     */
    private Map<String, String> createActiveOptions(Map<String, String> options) {
        if (options.isEmpty()) {
            return new HashMap<>();
        }

        Map<String, String> activeOpts = new HashMap<>(MapsP.mapCapacity(options));
        Map<String, Integer> optPriority = new HashMap<>(MapsP.mapCapacity(options));

        final int PRIORITY_UNPREFIXED = 1;
        final int PRIORITY_THIS_CHECKER = 1000;

        for (Map.Entry<String, String> opt : options.entrySet()) {
            String key = opt.getKey();
            String value = opt.getValue();

            // Use limit -1 so a trailing separator (e.g. "CheckerName_") produces an empty
            // token; we explicitly check for this rather than silently using "" as an
            // option key.
            String[] split = key.split(OPTION_SEPARATOR, -1);

            switch (split.length) {
                case 1:
                    // No separator, option always active (base priority).
                    if (PRIORITY_UNPREFIXED >= optPriority.getOrDefault(key, 0)) {
                        activeOpts.put(key, value);
                        optPriority.put(key, PRIORITY_UNPREFIXED);
                    }
                    break;
                case 2:
                    if (split[1].isEmpty()) {
                        // Trailing separator. Option might be for another processor. Add option
                        // anyways. javac will warn if no processor supports the option.
                        activeOpts.put(key, value);
                        break;
                    }

                    String optionName = split[1];
                    String prefix = split[0];

                    if (matchesCheckerOrSuperclass(this, prefix)) {
                        if (PRIORITY_THIS_CHECKER >= optPriority.getOrDefault(optionName, 0)) {
                            activeOpts.put(optionName, value);
                            optPriority.put(optionName, PRIORITY_THIS_CHECKER);
                        }
                        break;
                    }

                    // Check enclosing/parent checkers (e.g., NullnessChecker for
                    // NullnessNoInitSubchecker, or an AggregateChecker for its subcheckers).
                    // Options targeted to an enclosing checker apply to its subcheckers unless
                    // overridden by a more specific option.
                    int distance = 1;
                    boolean matchedParent = false;
                    for (SourceChecker parent = this.parentChecker;
                            parent != null;
                            parent = parent.parentChecker, distance++) {
                        if (matchesCheckerOrSuperclass(parent, prefix)) {
                            int parentPriority = PRIORITY_THIS_CHECKER - distance;
                            if (parentPriority >= optPriority.getOrDefault(optionName, 0)) {
                                activeOpts.put(optionName, value);
                                optPriority.put(optionName, parentPriority);
                            }
                            matchedParent = true;
                            break;
                        }
                    }
                    if (matchedParent) {
                        break;
                    }

                    // Didn't find a matching class. Option might be for another processor. Add
                    // option anyways. javac will warn if no processor supports the option.
                    activeOpts.put(key, value);
                    break;
                default:
                    // Too many separators. Option might be for another processor. Add option
                    // anyways. javac will warn if no processor supports the option.
                    activeOpts.put(key, value);
            }
        }
        return activeOpts;
    }

    /**
     * Returns true if {@code checker}'s class or any of its superclasses (up to {@link
     * AbstractTypeProcessor}) matches {@code prefix} by simple or canonical name.
     *
     * @param checker the checker to check
     * @param prefix the class name prefix to match
     * @return true if there is a match
     */
    private static boolean matchesCheckerOrSuperclass(SourceChecker checker, String prefix) {
        Class<?> clazz = checker.getClass();
        do {
            if (clazz.getCanonicalName().equals(prefix) || clazz.getSimpleName().equals(prefix)) {
                return true;
            }
            clazz = clazz.getSuperclass();
        } while (clazz != null
                && !clazz.getName().equals(AbstractTypeProcessor.class.getCanonicalName()));
        return false;
    }

    /**
     * Adds to {@code activeOptions} the options that the active mode enables, both this checker's
     * and those of the checkers that this one is a subchecker of. A subchecker needs its parents'
     * mode options because a mode is named for what the whole checker should do, and the options it
     * turns on are read by whichever checker owns them.
     *
     * @param activeOptions the active options, to which mode options are added
     */
    private void addModeOptions(Map<String, String> activeOptions) {
        if (parentChecker != null) {
            parentChecker.addModeOptions(activeOptions);
        }

        String mode = activeOptions.get("mode");
        if (mode == null || mode.isEmpty()) {
            // An absent or empty mode is diagnosed by validateMode, which runs after the options
            // are built.
            return;
        }

        addOptionsForMode(mode, activeOptions);
    }

    /**
     * Adds to {@code activeOptions} the options that {@code mode} enables for this checker. The
     * default implementation adds none; a checker that declares modes with {@link SupportedModes}
     * overrides this, calls {@code super}, and ignores a mode it does not recognize (another
     * checker in the same run may define it).
     *
     * <p>{@code activeOptions} already holds the options written on the command line, which take
     * precedence over the mode. To turn an option on, use {@link Map#putIfAbsent}. To turn an
     * option off or to give it another value, test {@link Map#containsKey} first: an option written
     * without a value, such as {@code -AstoreInBytecode}, has the value null, which {@code
     * putIfAbsent} would overwrite.
     *
     * @param mode the value of the {@code -Amode} option
     * @param activeOptions the active options, to which mode options are added
     */
    protected void addOptionsForMode(String mode, Map<String, String> activeOptions) {}

    /**
     * Throws a {@link UserError} if the {@code -Amode} command-line option, when given, does not
     * name a mode that this checker or one of its subcheckers supports.
     *
     * @param activeOptions the active options, whose mode to validate
     */
    private void validateMode(Map<String, String> activeOptions) {
        if (!activeOptions.containsKey("mode")) {
            return;
        }
        String mode = activeOptions.get("mode");
        if (mode == null || mode.isEmpty()) {
            throw new UserError("The -Amode option requires a value.");
        }
        Set<String> modes = getSupportedModes();
        if (!modes.contains(mode)) {
            throw new UserError(
                    String.format(
                            "Unsupported mode %s for %s; supported modes: %s.",
                            mode, getClass().getSimpleName(), new TreeSet<>(modes)));
        }
    }

    /**
     * Throws a {@link UserError} if the {@code -AinferenceWorkBudget} command-line option, when
     * given, is not a positive integer.
     */
    private void validateInferenceWorkBudgetOption() {
        String value = getOption("inferenceWorkBudget");
        if (value == null) {
            return;
        }
        int budget;
        try {
            budget = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            budget = 0;
        }
        if (budget <= 0) {
            throw new UserError(
                    "Value of -AinferenceWorkBudget must be a positive integer, not " + value);
        }
    }

    /**
     * Throws a {@link UserError} if the {@code -AassumeAssertions} command-line option has an
     * invalid value, or if the deprecated options that it replaced were supplied inconsistently.
     * Issues a warning if a deprecated option was supplied.
     *
     * @param activeOptions the active options
     */
    private void validateAssumeAssertionsOption(Map<String, String> activeOptions) {
        boolean enabled = getBooleanOption(activeOptions, "assumeAssertionsAreEnabled", false);
        boolean disabled = getBooleanOption(activeOptions, "assumeAssertionsAreDisabled", false);
        if (enabled && disabled) {
            throw new UserError(
                    "Assertions cannot be assumed to be enabled and disabled at the same time.");
        }
        // Parses and caches the value, throwing a UserError if it is invalid.
        AssumeAssertions value = getAssumeAssertions();
        if (!enabled && !disabled) {
            return;
        }
        AssumeAssertions deprecated =
                enabled ? AssumeAssertions.ENABLED : AssumeAssertions.DISABLED;
        String deprecatedOption =
                enabled ? "assumeAssertionsAreEnabled" : "assumeAssertionsAreDisabled";
        if (value != deprecated) {
            // normalizeDeprecatedAssumeAssertionsOptions left an -AassumeAssertions value that was
            // written on the command line in place.
            throw new UserError(
                    String.format(
                            "The -AassumeAssertions=%s option contradicts the deprecated -A%s"
                                    + " option.",
                            assumeAssertionsValue(value), deprecatedOption));
        }
        warnDeprecatedAssumeAssertionsOption(deprecatedOption, assumeAssertionsValue(deprecated));
    }

    /**
     * Issues a warning that {@code option} is deprecated in favor of {@code
     * -AassumeAssertions=value}, which is what it is treated as.
     *
     * @param option the deprecated option that was supplied, without its {@code -A} prefix
     * @param value the {@code -AassumeAssertions} value that {@code option} is treated as
     */
    private void warnDeprecatedAssumeAssertionsOption(String option, String value) {
        message(
                Diagnostic.Kind.WARNING,
                "The -A%s option is deprecated and will be removed;"
                        + " it is treated as -AassumeAssertions=%s.",
                option,
                value);
    }

    /**
     * Returns what to assume about whether assertions are enabled at run time, as selected by the
     * {@code -AassumeAssertions} command-line option.
     *
     * @return what to assume about whether assertions are enabled at run time
     */
    public final AssumeAssertions getAssumeAssertions() {
        if (assumeAssertions == null) {
            assumeAssertions = parseAssumeAssertions();
        }
        return assumeAssertions;
    }

    /**
     * Computes the result of {@link #getAssumeAssertions()} from the {@code -AassumeAssertions}
     * command-line option. A deprecated option that it replaced has already been normalized into
     * that option by {@link #normalizeDeprecatedAssumeAssertionsOptions}.
     *
     * @return what to assume about whether assertions are enabled at run time
     */
    private AssumeAssertions parseAssumeAssertions() {
        if (!hasOption("assumeAssertions")) {
            return AssumeAssertions.NEITHER;
        }
        String value = getOption("assumeAssertions");
        if (value == null || value.isEmpty()) {
            throw new UserError(
                    "The -AassumeAssertions option requires a value: enabled, disabled, or"
                            + " neither.");
        }
        AssumeAssertions result = assumeAssertionsForValue(value);
        if (result == null) {
            throw new UserError(
                    String.format(
                            "The -AassumeAssertions option must be enabled, disabled, or neither,"
                                    + " but is \"%s\".",
                            value));
        }
        return result;
    }

    @Override
    public Map<String, String> getOptions() {
        if (activeOptions == null) {
            activeOptions = getOptionsNoSubcheckers();

            for (SourceChecker subchecker : getSubcheckers()) {
                activeOptions.putAll(subchecker.getOptionsNoSubcheckers());
            }
            activeOptions = Collections.unmodifiableMap(activeOptions);
        }
        return activeOptions;
    }

    @Override
    public final boolean hasOption(String name) {
        return getOptions().containsKey(name);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final String getOption(String name) {
        return getOption(name, null);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final String getOption(String name, String defaultValue) {
        Set<String> supportedOptions = this.getSupportedOptions();
        if (!supportedOptions.contains(name)) {
            throw new UserError(
                    "Illegal option: "
                            + name
                            + "; supported options = "
                            + String.join(",", supportedOptions));
        }

        return getOptions().getOrDefault(name, defaultValue);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final boolean getBooleanOption(String name) {
        return getBooleanOption(name, false);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final boolean getBooleanOption(String name, boolean defaultValue) {
        return getBooleanOption(getOptions(), name, defaultValue);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final List<String> getStringsOption(
            String name, char separator, List<String> defaultValue) {
        String value = getOption(name);
        if (value == null) {
            return defaultValue;
        }
        return Splitter.on(separator).omitEmptyStrings().splitToList(value);
    }

    /**
     * {@inheritDoc}
     *
     * @see SourceChecker#getLintOption(String,boolean)
     */
    @Override
    public final List<String> getStringsOption(
            String name, String separator, List<String> defaultValue) {
        String value = getOption(name);
        if (value == null) {
            return defaultValue;
        }
        return Splitter.on(separator).omitEmptyStrings().splitToList(value);
    }

    /**
     * Prints error messages for this checker and all subcheckers such that the errors are ordered
     * by line and column number and then by checker. (See {@link
     * CheckerMessage#compareTo(CheckerMessage)} for more precise order.) If several checkers issue
     * the same message at the same position, it is printed once, except with {@code -Anomsgtext}.
     *
     * @param unit current compilation unit
     */
    protected void printStoredMessages(CompilationUnitTree unit) {
        if (messageStore == null || parentChecker != null) {
            return;
        }
        // Some messages do not depend on the checker, such as a warning about the position of an
        // annotation. If several checkers issue such a message, print it only once.
        // With -Anomsgtext, a message is only its key, without the arguments. Then messages of
        // several checkers can look the same although their arguments differ, so print all of them.
        boolean printAll = getBooleanOption("nomsgtext");
        // The texts of the messages with the position and kind of `previous`. The messages are
        // sorted by position and kind, so messages that differ only in the checker are in the same
        // group.
        Set<String> printedTexts = new HashSet<>();
        CheckerMessage previous = null;
        for (CheckerMessage msg : messageStore) {
            if (previous != null
                    && (msg.kind != previous.kind
                            || InternalUtils.compareDiagnosticPosition(msg.source, previous.source)
                                    != 0)) {
                printedTexts.clear();
            }
            previous = msg;
            if (printedTexts.add(msg.message) || printAll) {
                printOrStoreMessage(
                        msg.kind, msg.message, msg.source, unit, msg.path, msg.trace, msg.fixes);
            }
        }
    }

    @Override
    public Set<String> getSupportedOptions() {
        if (supportedOptions == null) {

            // Support all options provided with the standard {@link
            // javax.annotation.processing.SupportedOptions} annotation.
            Set<String> options = new HashSet<>(super.getSupportedOptions());

            // For the Checker Framework annotation
            // {@link org.checkerframework.framework.source.SupportedOptions}
            // we additionally add
            List<Class<?>> clazzPrefixes = getClassHierarchy();
            options.addAll(expandCFOptions(clazzPrefixes, getDeclaredOptions()));

            // Subcheckers also support options declared by enclosing parent checkers.
            SourceChecker parent = this.parentChecker;
            while (parent != null) {
                options.addAll(
                        expandCFOptions(parent.getClassHierarchy(), parent.getDeclaredOptions()));
                parent = parent.parentChecker;
            }

            // Options from subcheckers: support subchecker options directly and also
            // automatically prefixed with this parent checker's class hierarchy.
            for (SourceChecker checker : getSubcheckers()) {
                options.addAll(checker.getSupportedOptions());
                options.addAll(expandCFOptions(clazzPrefixes, checker.getAllDeclaredOptions()));
            }

            supportedOptions = Collections.unmodifiableSet(options);
        }

        return supportedOptions;
    }

    /**
     * Returns the class hierarchy of this checker, starting from its runtime class up to (but not
     * including) {@link AbstractTypeProcessor}.
     *
     * @return the class hierarchy of this checker
     */
    public final List<Class<?>> getClassHierarchy() {
        if (classHierarchy == null) {
            List<Class<?>> hierarchy = new ArrayList<>();
            Class<?> clazz = this.getClass();
            do {
                hierarchy.add(clazz);
                clazz = clazz.getSuperclass();
            } while (clazz != null
                    && !clazz.getName().equals(AbstractTypeProcessor.class.getCanonicalName()));
            classHierarchy = Collections.unmodifiableList(hierarchy);
        }
        return classHierarchy;
    }

    /**
     * Returns the raw (unprefixed) option names declared directly on this checker's class and its
     * superclasses via {@link SupportedOptions} or {@link
     * javax.annotation.processing.SupportedOptions}.
     *
     * @return the raw options declared on this checker's class hierarchy
     */
    private Set<String> getDeclaredOptions() {
        if (declaredOptions == null) {
            Set<String> declared = new HashSet<>();
            for (Class<?> clazz : getClassHierarchy()) {
                SupportedOptions so = clazz.getAnnotation(SupportedOptions.class);
                if (so != null) {
                    Collections.addAll(declared, so.value());
                }
                javax.annotation.processing.SupportedOptions jso =
                        clazz.getAnnotation(javax.annotation.processing.SupportedOptions.class);
                if (jso != null) {
                    Collections.addAll(declared, jso.value());
                }
            }
            declaredOptions = Collections.unmodifiableSet(declared);
        }
        return declaredOptions;
    }

    /**
     * Returns the raw (unprefixed) option names declared by this checker and all its subcheckers.
     *
     * @return all declared options across this checker and its subcheckers
     */
    private Set<String> getAllDeclaredOptions() {
        Set<String> all = new HashSet<>(getDeclaredOptions());
        for (SourceChecker sub : getSubcheckers()) {
            all.addAll(sub.getAllDeclaredOptions());
        }
        return all;
    }

    /**
     * Returns the set of Java classes specified by {@link RelevantJavaTypes} on this checker's
     * class hierarchy, or null if no {@link RelevantJavaTypes} annotation is present.
     *
     * @return the set of relevant Java classes, or null if unrestricted
     */
    public final @Nullable Set<Class<?>> getRelevantJavaTypes() {
        if (!relevantJavaTypesInitialized) {
            relevantJavaTypes = createRelevantJavaTypes();
            relevantJavaTypesInitialized = true;
        }
        return relevantJavaTypes;
    }

    /**
     * Computes the set of Java classes specified by {@link RelevantJavaTypes} on this checker's
     * class hierarchy. Subclasses can override this method to customize or extend the relevant Java
     * types programmatically.
     *
     * @return the set of relevant Java classes, or null if unrestricted
     */
    protected @Nullable Set<Class<?>> createRelevantJavaTypes() {
        Set<Class<?>> classes = null;
        for (Class<?> clazz : getClassHierarchy()) {
            RelevantJavaTypes anno = clazz.getDeclaredAnnotation(RelevantJavaTypes.class);
            if (anno != null) {
                if (classes == null) {
                    classes = new LinkedHashSet<>();
                }
                Collections.addAll(classes, anno.value());
            }
        }
        return classes == null ? null : Collections.unmodifiableSet(classes);
    }

    /**
     * Generate the possible command-line option names by prefixing each class name from {@code
     * classPrefixes} to {@code options}, separated by {@link #OPTION_SEPARATOR}.
     *
     * @param clazzPrefixes the classes to prefix
     * @param options the option names
     * @return the possible combinations that should be supported
     */
    protected Collection<String> expandCFOptions(
            List<? extends Class<?>> clazzPrefixes, String[] options) {
        return expandCFOptions(clazzPrefixes, Arrays.asList(options));
    }

    /**
     * Generate the possible command-line option names by prefixing each class name from {@code
     * classPrefixes} to {@code options}, separated by {@link #OPTION_SEPARATOR}.
     *
     * @param clazzPrefixes the classes to prefix
     * @param options the option names
     * @return the possible combinations that should be supported
     */
    protected Collection<String> expandCFOptions(
            List<? extends Class<?>> clazzPrefixes, Collection<String> options) {
        Set<String> res =
                new HashSet<>(MapsP.mapCapacity(options.size() * (1 + clazzPrefixes.size())));
        for (String option : options) {
            res.add(option);
            for (Class<?> clazz : clazzPrefixes) {
                res.add(clazz.getCanonicalName() + OPTION_SEPARATOR + option);
                res.add(clazz.getSimpleName() + OPTION_SEPARATOR + option);
            }
        }
        return res;
    }

    /**
     * Overrides the default implementation to always return a singleton set containing only "*".
     *
     * <p>javac uses this list to determine which classes process; javac only runs an annotation
     * processor on classes that contain at least one of the mentioned annotations. Thus, the effect
     * of returning "*" is as if the checker were annotated by
     * {@code @SupportedAnnotationTypes("*")}: javac runs the checker on every class mentioned on
     * the javac command line. This method also checks that subclasses do not contain a {@link
     * SupportedAnnotationTypes} annotation.
     *
     * <p>To specify the annotations that a checker recognizes as type qualifiers, see {@link
     * AnnotatedTypeFactory#createSupportedTypeQualifiers()}.
     *
     * @throws Error if a subclass is annotated with {@link SupportedAnnotationTypes}
     */
    @Override
    public final Set<String> getSupportedAnnotationTypes() {
        SupportedAnnotationTypes supported =
                this.getClass().getAnnotation(SupportedAnnotationTypes.class);
        if (supported != null) {
            throw new BugInCF(
                    "@SupportedAnnotationTypes should not be written on any checker;"
                            + " supported annotation types are inherited from SourceChecker.");
        }
        return Collections.singleton("*");
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Warning suppression and unneeded warnings
    //

    /**
     * Returns the argument to {@code -AsuppressWarnings}, split on commas, or null if no such
     * argument. Only ever called once; the value is cached in field {@link
     * #suppressWarningsStringsFromOption}.
     *
     * @return the argument to {@code -AsuppressWarnings}, split on commas, or null if no such
     *     argument
     */
    private String @Nullable [] getSuppressWarningsStringsFromOption() {
        if (!computedSuppressWarningsStringsFromOption) {
            computedSuppressWarningsStringsFromOption = true;
            Map<String, String> options = getAllOptions();
            if (options.containsKey("suppressWarnings")) {
                String swStrings = options.get("suppressWarnings");
                if (swStrings != null) {
                    this.suppressWarningsStringsFromOption = swStrings.split(",");
                }
            }
        }

        return this.suppressWarningsStringsFromOption;
    }

    /**
     * Returns the options passed to this checker and all its ancestor parent checkers.
     *
     * @return the options passed to this checker and all its ancestor parent checkers
     */
    private Map<String, String> getAllOptions() {
        if (parentChecker == null) {
            return getOptions();
        }
        Map<String, String> allOptions = new HashMap<>(this.getOptions());
        for (SourceChecker parent = this.parentChecker;
                parent != null;
                parent = parent.parentChecker) {
            parent.getOptions()
                    .forEach((parentOptKey, parentOptVal) -> {
                        if (parentOptVal != null) {
                            allOptions.merge(parentOptKey, parentOptVal, this::combineOptionValues);
                        }
                    });
        }
        return Collections.unmodifiableMap(allOptions);
    }

    /**
     * Combines two comma-delimited strings into a single comma-delimited string that does not
     * contain duplicates.
     *
     * <p>Checker option values are comma-delimited. This method combines two option values while
     * discarding possible duplicates.
     *
     * @param optionValueA the first comma-delimited string
     * @param optionValueB the second comma-delimited string
     * @return a comma-delimited string containing values from the first and second string, with no
     *     duplicates
     */
    private String combineOptionValues(String optionValueA, String optionValueB) {
        Set<String> optionValueASet =
                Arrays.stream(optionValueA.split(",")).collect(Collectors.toSet());
        Set<String> optionValueBSet =
                Arrays.stream(optionValueB.split(",")).collect(Collectors.toSet());
        optionValueASet.addAll(optionValueBSet);
        return String.join(",", optionValueASet);
    }

    /**
     * Issues a warning about any {@code @SuppressWarnings} that didn't suppress a warning, but
     * starts with this checker name or "allcheckers".
     */
    protected void warnUnneededSuppressions() {
        if (parentChecker != null) {
            return;
        }

        if (!warnUnneededSuppressions) {
            return;
        }
        Set<Element> allElementsWithSuppressedWarnings =
                new HashSet<>(this.elementsWithSuppressedWarnings);
        this.elementsWithSuppressedWarnings.clear();

        Set<String> prefixes = new HashSet<>(getSuppressWarningsPrefixes());
        Set<String> errorKeys = new HashSet<>(messagesProperties.stringPropertyNames());
        // Normally, the visitors of this checker and of its subcheckers collect the same trees.
        // But this checker's visitor may skip the compilation unit, as the Initialization
        // Checker's visitor does under -AassumeInitialized, so also use the subcheckers' trees.
        List<Tree> treesWithSuppressWarnings = getVisitor().treesWithSuppressWarnings;
        Set<Tree> knownTrees = Collections.newSetFromMap(new IdentityHashMap<>());
        knownTrees.addAll(treesWithSuppressWarnings);
        for (SourceChecker subChecker : subcheckers) {
            allElementsWithSuppressedWarnings.addAll(subChecker.elementsWithSuppressedWarnings);
            subChecker.elementsWithSuppressedWarnings.clear();
            prefixes.addAll(subChecker.getSuppressWarningsPrefixes());
            errorKeys.addAll(subChecker.messagesProperties.stringPropertyNames());
            for (Tree tree : subChecker.getVisitor().treesWithSuppressWarnings) {
                if (knownTrees.add(tree)) {
                    treesWithSuppressWarnings.add(tree);
                }
            }
            subChecker.getVisitor().treesWithSuppressWarnings.clear();
        }
        warnUnneededSuppressions(allElementsWithSuppressedWarnings, prefixes, errorKeys);

        getVisitor().treesWithSuppressWarnings.clear();
    }

    /**
     * Issues a warning about any {@code @SuppressWarnings} string that didn't suppress a warning,
     * but starts with one of the given prefixes (checker names). Does nothing if the string doesn't
     * start with a checker name.
     *
     * @param elementsSuppress elements with a {@code @SuppressWarnings} that actually suppressed a
     *     warning
     * @param prefixes the SuppressWarnings prefixes that suppress all warnings from this checker
     * @param allErrorKeys all error keys that can be issued by this checker
     */
    protected void warnUnneededSuppressions(
            Set<Element> elementsSuppress, Set<String> prefixes, Set<String> allErrorKeys) {
        for (Tree tree : getVisitor().treesWithSuppressWarnings) {
            Element elt = TreeUtils.elementFromTree(tree);
            // TODO: This test is too coarse.  The fact that this @SuppressWarnings suppressed
            // *some* warning doesn't mean that every value in it did so.
            if (elementsSuppress.contains(elt)) {
                continue;
            }
            // tree has a @SuppressWarnings annotation that didn't suppress any warnings.
            SuppressWarnings suppressAnno = elt.getAnnotation(SuppressWarnings.class);
            String[] suppressWarningsStrings = suppressAnno.value();
            for (String suppressWarningsString : suppressWarningsStrings) {
                if (warnUnneededSuppressionsExceptions != null
                        && warnUnneededSuppressionsExceptions
                                .matcher(suppressWarningsString)
                                .find(0)) {
                    continue;
                }
                for (String prefix : prefixes) {
                    if (suppressWarningsString.equals(prefix)
                            || (suppressWarningsString.startsWith(prefix + ":")
                                    && !suppressWarningsString.equals(
                                            prefix + ":" + UNNEEDED_SUPPRESSION_KEY))) {
                        reportUnneededSuppression(tree, suppressWarningsString);
                        break; // Don't report the same warning string more than once.
                    }
                }
            }
        }
    }

    /**
     * Issues a warning that the string in a {@code @SuppressWarnings} on {@code tree} isn't needed.
     *
     * @param tree has unneeded {@code @SuppressWarnings}
     * @param suppressWarningsString the SuppressWarnings string that isn't needed
     */
    private void reportUnneededSuppression(Tree tree, String suppressWarningsString) {
        Tree swTree = findSuppressWarningsAnnotationTree(tree);
        report(
                swTree,
                Diagnostic.Kind.MANDATORY_WARNING,
                SourceChecker.UNNEEDED_SUPPRESSION_KEY,
                "\"" + suppressWarningsString + "\"",
                getClass().getSimpleName());
    }

    /** The name of the @SuppressWarnings annotation. */
    private static final @CanonicalName String suppressWarningsClassName =
            SuppressWarnings.class.getCanonicalName();

    /**
     * Finds the tree that is a {@code @SuppressWarnings} annotation.
     *
     * @param tree a class, method, or variable tree annotated with {@code @SuppressWarnings}
     * @return tree for {@code @SuppressWarnings} or {@code default} if one isn't found
     */
    private Tree findSuppressWarningsAnnotationTree(Tree tree) {
        List<? extends AnnotationTree> annotations;
        if (TreeUtils.isClassTree(tree)) {
            annotations = ((ClassTree) tree).getModifiers().getAnnotations();
        } else if (tree instanceof MethodTree) {
            annotations = ((MethodTree) tree).getModifiers().getAnnotations();
        } else {
            annotations = ((VariableTree) tree).getModifiers().getAnnotations();
        }

        for (AnnotationTree annotationTree : annotations) {
            if (AnnotationUtils.areSameByName(
                    TreeUtils.annotationFromAnnotationTree(annotationTree),
                    suppressWarningsClassName)) {
                return annotationTree;
            }
        }
        throw new BugInCF("Did not find @SuppressWarnings: " + tree);
    }

    /**
     * The message key of the warning that a declaration carries both an {@code @AnnotatedFor} and
     * an {@code @UnannotatedFor} naming this checker. {@link #shouldSuppressWarnings} exempts it
     * from {@code @AnnotatedFor}-scope suppression; see the comment there.
     */
    private static final String CONFLICTING_ANNOTATED_FOR_KEY = "conflicting.annotatedfor";

    /**
     * Returns true if all the warnings pertaining to the given source should be suppressed. This
     * implementation just delegates to an overloaded, more specific version of {@code
     * shouldSuppressWarnings()}.
     *
     * @param src the position object to test; may be an Element, a Tree, or a TreePath. Null means
     *     the message has no source position, so no {@code @SuppressWarnings} annotation can apply
     *     to it and only {@code -AsuppressWarnings} can suppress it.
     * @param errKey the error key the checker is emitting
     * @return true if all warnings pertaining to the given source should be suppressed
     * @see #shouldSuppressWarnings(Element, String)
     * @see #shouldSuppressWarnings(Tree, String)
     */
    private boolean shouldSuppressWarnings(@Nullable Object src, String errKey) {
        if (src == null) {
            // There is no declaration on which a @SuppressWarnings annotation could be written.
            return shouldSuppress(getSuppressWarningsStringsFromOption(), errKey);
        } else if (src instanceof Element) {
            return shouldSuppressWarnings((Element) src, errKey);
        } else if (src instanceof Tree) {
            return shouldSuppressWarnings((Tree) src, errKey);
        } else if (src instanceof TreePath) {
            // The only caller of this method currently does not pass TreePaths, but there is an
            // overload.
            return shouldSuppressWarnings((TreePath) src, errKey);
        } else {
            throw new BugInCF("Unexpected source [" + src.getClass() + "] " + src);
        }
    }

    /**
     * Returns true if all the warnings pertaining to a given tree should be suppressed. Returns
     * true if the tree is within the scope of a @SuppressWarnings annotation, one of whose values
     * suppresses the checker's warning. Also, returns true if the {@code errKey} matches a string
     * in {@code -AsuppressWarnings}.
     *
     * @param tree the tree that might be a source of a warning
     * @param errKey the error key the checker is emitting
     * @return true if no warning should be emitted for the given tree because it is contained by a
     *     declaration with an appropriately-valued {@literal @}SuppressWarnings annotation; false
     *     otherwise
     */
    public boolean shouldSuppressWarnings(Tree tree, String errKey) {
        assert this.currentRoot != null : "this.currentRoot == null";
        TreePath path = pathToTree(tree);

        return shouldSuppressWarnings(path, errKey);
    }

    /**
     * Returns the path to {@code tree} within the current compilation unit. Uses the visitor's
     * current path as a search-start hint when available, so the lookup is local rather than
     * rescanning the whole compilation unit from its root. {@code tree} is almost always at or
     * under the tree the visitor is currently processing (e.g. when reporting a warning on it), so
     * the hint avoids an O(compilation unit) scan; without it, reporting many warnings is quadratic
     * in the file size.
     *
     * @param tree a tree in the current compilation unit
     * @return the path to {@code tree}, or null if it is not in the current compilation unit
     */
    private @Nullable TreePath pathToTree(Tree tree) {
        TreePath hint = visitor == null ? null : visitor.getCurrentPath();
        if (hint != null && hint.getCompilationUnit() == currentRoot) {
            return getTreePathCacher().getPath(hint, tree);
        }
        return getTreePathCacher().getPath(currentRoot, tree);
    }

    /**
     * Returns true if all the warnings pertaining to a given tree path should be suppressed.
     * Returns true if the path is within the scope of a @SuppressWarnings annotation, one of whose
     * values suppresses the checker's warning.
     *
     * <p>This overload also accounts for source-position-based suppression from unchecked code: if
     * no matching {@code @SuppressWarnings} is found, then warnings outside a relevant {@link
     * AnnotatedFor} scope are suppressed when {@code
     * -AuseConservativeDefaultsForUncheckedCode=source}, {@code
     * -AusePermissiveDefaultsForUncheckedCode=source}, or {@code -AonlyAnnotatedFor} is in effect.
     *
     * @param path the TreePath that might be a source of, or related to, a warning
     * @param errKey the error key the checker is emitting
     * @return true if no warning should be emitted for the given path, either because it is
     *     contained by a declaration with an appropriately-valued {@code @SuppressWarnings}
     *     annotation, because it is suppressed by command-line arguments, or because it is outside
     *     an {@link AnnotatedFor} scope when source-based unchecked defaults are enabled; false
     *     otherwise
     */
    public boolean shouldSuppressWarnings(TreePath path, String errKey) {
        if (shouldSuppress(getSuppressWarningsStringsFromOption(), errKey)) {
            return true;
        }

        // The innermost declaration enclosing path, which is asked about after the loop.
        Element innermostDecl = null;

        // iterate through the path; continue until path contains no declarations
        for (TreePath declPath = TreePathUtil.enclosingDeclarationPath(path);
                declPath != null;
                declPath = TreePathUtil.enclosingDeclarationPath(declPath.getParentPath())) {
            Tree decl = declPath.getLeaf();

            Element elt;
            if (decl instanceof VariableTree) {
                elt = TreeUtils.elementFromDeclaration((VariableTree) decl);
            } else if (decl instanceof MethodTree) {
                elt = TreeUtils.elementFromDeclaration((MethodTree) decl);
            } else if (TreeUtils.classTreeKinds().contains(decl.getKind())) {
                elt = TreeUtils.elementFromDeclaration((ClassTree) decl);
            } else {
                throw new BugInCF("Unexpected declaration kind: " + decl.getKind() + " " + decl);
            }

            if (hasSuppressWarningsAnnotationForErrorKey(elt, errKey)) {
                return true;
            }
            if (innermostDecl == null) {
                innermostDecl = elt;
            }

            Element packageElement = elt.getEnclosingElement();
            if (packageElement != null
                    && packageElement.getKind() == ElementKind.PACKAGE
                    && hasSuppressWarningsAnnotationForErrorKey(packageElement, errKey)) {
                return true;
            }
        }

        if (innermostDecl == null) {
            // No declaration encloses path, so it is outside every @AnnotatedFor scope; see the
            // Element overload for these conditions.
            return !errKey.equals(CONFLICTING_ANNOTATED_FOR_KEY)
                    && (useConservativeDefaultsSource
                            || usePermissiveDefaultsSource
                            || onlyAnnotatedFor);
        }
        // The rest is decided as for the innermost declaration: its @AnnotatedFor scope, and an
        // override of the Element overload, which thus applies to a diagnostic reported on a tree
        // as well as to one reported on an element.  The loop above checks the declarations that
        // lexically enclose path; the Element overload checks the enclosing elements.
        return shouldSuppressWarnings(innermostDecl, errKey);
    }

    /**
     * Determine whether conservative defaults should be used for the kind of unchecked code
     * indicated by the command line arguments.
     *
     * @param kindOfCode source or bytecode
     * @return true if conservative defaults should be used
     */
    public boolean useConservativeDefault(String kindOfCode) {
        return useUncheckedDefault("useConservativeDefaultsForUncheckedCode", kindOfCode);
    }

    /**
     * Determine whether permissive defaults should be used for the kind of unchecked code indicated
     * by the command line arguments.
     *
     * @param kindOfCode source or bytecode
     * @return whether permissive defaults should be used
     */
    public boolean usePermissiveDefault(String kindOfCode) {
        return useUncheckedDefault("usePermissiveDefaultsForUncheckedCode", kindOfCode);
    }

    /**
     * Throws a {@link UserError} if a kind of code is to be defaulted both permissively and
     * conservatively. The two are opposites, so applying both is always a mistake.
     */
    private void checkPermissiveAndConservativeDefaults() {
        for (String kindOfCode : new String[] {"source", "bytecode"}) {
            if (usePermissiveDefault(kindOfCode) && useConservativeDefault(kindOfCode)) {
                throw new UserError(
                        "Both -AusePermissiveDefaultsForUncheckedCode and"
                                + " -AuseConservativeDefaultsForUncheckedCode were supplied for "
                                + kindOfCode
                                + "; a kind of code can be defaulted only one way.");
            }
        }
    }

    /**
     * Returns whether an unchecked-code defaulting option enables defaults for a kind of code.
     *
     * @param optionName the option to parse
     * @param kindOfCode source or bytecode
     * @return whether the option enables defaults for the kind of code
     */
    private boolean useUncheckedDefault(String optionName, String kindOfCode) {
        if (!kindOfCode.equals("source") && !kindOfCode.equals("bytecode")) {
            throw new UserError("SourceChecker: unexpected kind of code: " + kindOfCode);
        }
        if (!hasOption(optionName)) {
            return false;
        }

        String optionValue = getOption(optionName);
        if (optionValue == null) {
            throw new UserError("Option -A" + optionName + " requires a value.");
        }

        boolean found = false;
        boolean result = false;
        for (String rawArg : optionValue.split(",", -1)) {
            if (rawArg.isEmpty()) {
                throw new UserError("Option -A" + optionName + " contains an empty value.");
            }
            boolean value = rawArg.charAt(0) != '-';
            String arg = value ? rawArg : rawArg.substring(1);
            if (!arg.equals("source") && !arg.equals("bytecode")) {
                throw new UserError(
                        "Invalid value \""
                                + rawArg
                                + "\" for -A"
                                + optionName
                                + "; expected source, -source, bytecode, or -bytecode.");
            }
            if (arg.equals(kindOfCode)) {
                if (!found) {
                    found = true;
                    result = value;
                } else if (result != value) {
                    throw new UserError(
                            "Option -A"
                                    + optionName
                                    + " contains conflicting values for "
                                    + kindOfCode
                                    + ".");
                }
            }
        }
        return result;
    }

    /**
     * Elements with a {@code @SuppressWarnings} that actually suppressed a warning for this
     * checker.
     */
    private final Set<Element> elementsWithSuppressedWarnings = new HashSet<>();

    /**
     * Returns true if all the warnings pertaining to a given element should be suppressed. Returns
     * true if the element is within the scope of a @SuppressWarnings annotation, one of whose
     * values suppresses all the checker's warnings.
     *
     * <p>This overload also accounts for source-position-based suppression from unchecked code: if
     * no matching {@code @SuppressWarnings} is found, then warnings outside a relevant {@link
     * AnnotatedFor} scope are suppressed when {@code
     * -AuseConservativeDefaultsForUncheckedCode=source}, {@code
     * -AusePermissiveDefaultsForUncheckedCode=source}, or {@code -AonlyAnnotatedFor} is in effect.
     *
     * <p>{@link #shouldSuppressWarnings(TreePath, String)} also calls this method, with the
     * innermost declaration enclosing the tree, so an override applies to a diagnostic reported on
     * a tree as well as to one reported on an element.
     *
     * @param elt the Element that might be a source of, or related to, a warning
     * @param errKey the error key the checker is emitting
     * @return true if no warning should be emitted for the given Element, either because it is
     *     contained by a declaration with an appropriately-valued {@code @SuppressWarnings}
     *     annotation, because it is suppressed by command-line arguments, or because it is outside
     *     an {@link AnnotatedFor} scope when source-based unchecked defaults are enabled; false
     *     otherwise
     */
    public boolean shouldSuppressWarnings(Element elt, String errKey) {
        if (shouldSuppress(getSuppressWarningsStringsFromOption(), errKey)) {
            return true;
        }

        for (Element currElt = elt; currElt != null; currElt = currElt.getEnclosingElement()) {
            if (hasSuppressWarningsAnnotationForErrorKey(currElt, errKey)) {
                return true;
            }
        }

        // A diagnostic about the @AnnotatedFor/@UnannotatedFor pair itself must not be silenced
        // by the scope those annotations define: when the @UnannotatedFor wins, the declaration is
        // outside the scope, and suppressing here would leave the contradiction unreported in
        // exactly one of its two orders. An explicit @SuppressWarnings, handled above, still
        // silences it.
        if (errKey.equals(CONFLICTING_ANNOTATED_FOR_KEY)) {
            return false;
        }

        // Fast path: both branches below return false when neither flag is set, so the
        // @AnnotatedFor scope resolution -- a walk that reads declaration annotations off every
        // enclosing element -- would be discarded. This method runs for every reported diagnostic.
        if (!useConservativeDefaultsSource && !usePermissiveDefaultsSource && !onlyAnnotatedFor) {
            return false;
        }

        // Ask only about elt: isElementAnnotatedForThisCheckerOrUpstreamChecker already resolves
        // the enclosing scope, and asking about an enclosing element separately would ignore an
        // @UnannotatedFor that excludes elt from that scope.
        // The fast path above guarantees a flag is set here, so code outside an @AnnotatedFor scope
        // has its warning suppressed.
        return !isElementAnnotatedForThisCheckerOrUpstreamChecker(elt);
    }

    /**
     * Returns true if the given element has a {@code @SuppressWarnings} annotation that suppresses
     * the given error key.
     *
     * @param elt the element whose annotations to check
     * @param errKey the error key the checker is emitting
     * @return true if {@code elt} has a corresponding {@code @SuppressWarnings} annotation
     */
    private boolean hasSuppressWarningsAnnotationForErrorKey(Element elt, String errKey) {
        SuppressWarnings suppressWarningsAnno = elt.getAnnotation(SuppressWarnings.class);
        if (suppressWarningsAnno != null) {
            String[] suppressWarningsStrings = suppressWarningsAnno.value();
            if (shouldSuppress(suppressWarningsStrings, errKey)) {
                if (warnUnneededSuppressions) {
                    elementsWithSuppressedWarnings.add(elt);
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if an error (whose message key is {@code messageKey}) should be suppressed. It
     * is suppressed if any of the given SuppressWarnings strings suppresses it.
     *
     * <p>A SuppressWarnings string may be of the following pattern:
     *
     * <ol>
     *   <li>{@code "prefix"}, where prefix is a SuppressWarnings prefix, as specified by {@link
     *       #getSuppressWarningsPrefixes()}. For example, {@code "nullness"} and {@code
     *       "initialization"} for the Nullness Checker, {@code "regex"} for the Regex Checker.
     *   <li>{@code "partial-message-key"}, where partial-message-key is a prefix or suffix of the
     *       message key that it may suppress. So "generic.argument" would suppress any errors whose
     *       message key contains "generic.argument".
     *   <li>{@code "prefix:partial-message-key}, where the prefix and partial-message-key is as
     *       above. So "nullness:generic.argument", would suppress any errors in the Nullness
     *       Checker with a message key that contains "generic.argument".
     * </ol>
     *
     * {@code "allcheckers"} is a prefix that suppresses a warning from any checker. {@code "all"}
     * is a partial-message-key that suppresses a warning with any message key.
     *
     * <p>If the {@code -ArequirePrefixInWarningSuppressions} command-line argument was supplied,
     * then {@code "partial-message-key"} has no effect; {@code "prefix"} and {@code
     * "prefix:partial-message-key"} are the only SuppressWarnings strings that have an effect.
     *
     * @param suppressWarningsInEffect the SuppressWarnings strings that are in effect. May be null,
     *     in which case this method returns false.
     * @param messageKey the message key of the error the checker is emitting; a lowercase string,
     *     without any "checkername:" prefix
     * @return true if an element of {@code suppressWarningsInEffect} suppresses the error
     */
    private boolean shouldSuppress(
            String @Nullable [] suppressWarningsInEffect, String messageKey) {
        Set<String> prefixes = this.getSuppressWarningsPrefixes();
        return shouldSuppress(prefixes, suppressWarningsInEffect, messageKey);
    }

    /**
     * Helper method for {@link #shouldSuppress(String[], String)}.
     *
     * @param prefixes the SuppressWarnings prefixes used by this checker
     * @param suppressWarningsInEffect the SuppressWarnings strings that are in effect. May be null,
     *     in which case this method returns false.
     * @param messageKey the message key of the error the checker is emitting; a lowercase string,
     *     without any "checkername:" prefix
     * @return true if one of the {@code suppressWarningsInEffect} suppresses the error
     */
    private boolean shouldSuppress(
            Set<String> prefixes, String @Nullable [] suppressWarningsInEffect, String messageKey) {
        if (suppressWarningsInEffect == null) {
            return false;
        }

        for (String currentSuppressWarningsInEffect : suppressWarningsInEffect) {
            int colonPos = currentSuppressWarningsInEffect.indexOf(':');
            String messageKeyInSuppressWarningsString;
            if (colonPos == -1) {
                // The SuppressWarnings string has no colon, so it is not of the form
                // prefix:partial-message-key.
                if (prefixes.contains(currentSuppressWarningsInEffect)) {
                    // The value in the @SuppressWarnings is exactly a prefix.
                    // Suppress the warning unless its message key is "unneeded.suppression".
                    boolean result = !messageKey.equals(UNNEEDED_SUPPRESSION_KEY);
                    return result;
                } else if (requirePrefixInWarningSuppressions) {
                    // A prefix is required, but this SuppressWarnings string does not have a
                    // prefix; check the next SuppressWarnings string.
                    continue;
                } else if (currentSuppressWarningsInEffect.equals(SUPPRESS_ALL_MESSAGE_KEY)) {
                    // Prefixes aren't required and the SuppressWarnings string is "all".
                    // Suppress the warning unless its message key is "unneeded.suppression".
                    boolean result = !messageKey.equals(UNNEEDED_SUPPRESSION_KEY);
                    return result;
                }
                // The currentSuppressWarningsInEffect is not a prefix or a prefix:message-key, so
                // it might be a message key.
                messageKeyInSuppressWarningsString = currentSuppressWarningsInEffect;
            } else {
                // The SuppressWarnings string has a colon; that is, it has a prefix.
                String currentSuppressWarningsPrefix =
                        currentSuppressWarningsInEffect.substring(0, colonPos);
                if (!prefixes.contains(currentSuppressWarningsPrefix)) {
                    // The prefix of this SuppressWarnings string is a not a prefix supported by
                    // this checker. Proceed to the next SuppressWarnings string.
                    continue;
                }
                messageKeyInSuppressWarningsString =
                        currentSuppressWarningsInEffect.substring(colonPos + 1);
            }
            // Check if the message key in the warning suppression is part of the message key that
            // the checker is emiting.
            if (messageKeyMatches(messageKey, messageKeyInSuppressWarningsString)) {
                return true;
            }
        }

        // None of the SuppressWarnings strings suppresses this error.
        return false;
    }

    /**
     * Does the given messageKey match a messageKey that appears in a SuppressWarnings? Subclasses
     * should override this method if they need additional logic to compare message keys.
     *
     * @param messageKey the message key of the error that is being emitted, without any "checker:"
     *     prefix
     * @param messageKeyInSuppressWarningsString the message key in a {@code @SuppressWarnings}
     *     annotation
     * @return true if the arguments match
     */
    protected boolean messageKeyMatches(
            String messageKey, String messageKeyInSuppressWarningsString) {
        return messageKey.equals(messageKeyInSuppressWarningsString)
                || messageKey.startsWith(messageKeyInSuppressWarningsString + ".")
                || messageKey.endsWith("." + messageKeyInSuppressWarningsString)
                || messageKey.contains("." + messageKeyInSuppressWarningsString + ".");
    }

    /**
     * Returns true if the element is in the scope of an {@code @AnnotatedFor} annotation for this
     * checker or an upstream checker that called this one. The annotation may be on the element
     * itself or on an enclosing element; an {@code @UnannotatedFor} that applies to this checker
     * subtracts the element from an enclosing {@code @AnnotatedFor} scope, so this method returns
     * false for such an element even though an enclosing element is annotated.
     *
     * <p>This implementation always returns false, which is correct for a checker that does not
     * type-check, such as an aggregate checker or one of the counting checkers. {@link
     * org.checkerframework.common.basetype.BaseTypeChecker} overrides it.
     *
     * @param elt the source code element to check, or null
     * @return true if the element is in the scope of an {@code @AnnotatedFor} for this checker or
     *     an upstream checker
     */
    public boolean isElementAnnotatedForThisCheckerOrUpstreamChecker(@Nullable Element elt) {
        return false;
    }

    /**
     * Returns a modifiable set of lower-case strings that are prefixes for SuppressWarnings
     * strings.
     *
     * <p>The collection must not be empty and must not contain only {@link #SUPPRESS_ALL_PREFIX}.
     *
     * <p>This method is related to {@link #getUpstreamCheckerNames()}. By default, the returned set
     * includes lower-case prefixes derived from all checker names returned by {@link
     * #getUpstreamCheckerNames()}, unless this checker class has a {@link SuppressWarningsPrefix}
     * meta-annotation.
     *
     * @return non-empty modifiable set of lower-case prefixes for SuppressWarnings strings
     * @see #getUpstreamCheckerNames()
     */
    public NavigableSet<String> getSuppressWarningsPrefixes() {
        return getStandardSuppressWarningsPrefixes();
    }

    /**
     * Returns a sorted set of SuppressWarnings prefixes read from the {@link
     * SuppressWarningsPrefix} meta-annotation on the checker class. Or if no {@link
     * SuppressWarningsPrefix} is used, prefixes are inferred from the upstream checker names.
     * {@link #SUPPRESS_ALL_PREFIX} is also added, at the end, unless {@link #useAllcheckersPrefix}
     * is false.
     *
     * @return a sorted set of SuppressWarnings prefixes
     */
    protected final NavigableSet<String> getStandardSuppressWarningsPrefixes() {
        if (standardSuppressWarningsPrefixes == null) {
            NavigableSet<String> prefixes = new TreeSet<>();
            if (useAllcheckersPrefix) {
                prefixes.add(SUPPRESS_ALL_PREFIX);
            }

            Set<String> declared = getDeclaredSuppressWarningsPrefixes();
            if (!declared.isEmpty()) {
                prefixes.addAll(declared);
            } else {
                prefixes.add(getDefaultSuppressWarningsPrefix(this.getClass().getSimpleName()));
            }

            // Subcheckers also inherit SuppressWarnings prefixes from enclosing parent checkers.
            SourceChecker parent = this.parentChecker;
            while (parent != null) {
                SuppressWarningsPrefix parentAnno =
                        parent.getClass().getAnnotation(SuppressWarningsPrefix.class);
                if (parentAnno != null) {
                    for (String prefix : parentAnno.value()) {
                        prefixes.add(prefix.toLowerCase(Locale.ROOT));
                    }
                } else {
                    prefixes.add(
                            getDefaultSuppressWarningsPrefix(parent.getClass().getSimpleName()));
                }
                parent = parent.parentChecker;
            }

            // Upstream checker names may include additional classes added by overrides of
            // getUpstreamCheckerNames().
            for (String checkerName : getUpstreamCheckerNames()) {
                prefixes.add(getDefaultSuppressWarningsPrefix(checkerName));
            }

            standardSuppressWarningsPrefixes = Collections.unmodifiableNavigableSet(prefixes);
        }
        return new TreeSet<>(standardSuppressWarningsPrefixes);
    }

    /**
     * Returns the raw SuppressWarnings prefixes declared directly on this checker's class and its
     * superclasses via {@link SuppressWarningsPrefix}.
     *
     * @return the raw SuppressWarnings prefixes declared on this checker's class hierarchy
     */
    private Set<String> getDeclaredSuppressWarningsPrefixes() {
        if (declaredSuppressWarningsPrefixes == null) {
            Set<String> declared = new TreeSet<>();
            for (Class<?> clazz : getClassHierarchy()) {
                SuppressWarningsPrefix prefixMetaAnno =
                        clazz.getDeclaredAnnotation(SuppressWarningsPrefix.class);
                if (prefixMetaAnno != null) {
                    for (String prefix : prefixMetaAnno.value()) {
                        declared.add(prefix.toLowerCase(Locale.ROOT));
                    }
                }
            }
            declaredSuppressWarningsPrefixes = Collections.unmodifiableSet(declared);
        }
        return declaredSuppressWarningsPrefixes;
    }

    /**
     * Returns the default SuppressWarnings prefix for this checker based on the checker name.
     *
     * @return the default SuppressWarnings prefix for this checker based on the checker name
     */
    private String getDefaultSuppressWarningsPrefix() {
        return getDefaultSuppressWarningsPrefix(this.getClass().getSimpleName());
    }

    /**
     * Returns the default SuppressWarnings prefix for the given checker name.
     *
     * @param checkerName a fully-qualified or simple checker class name
     * @return the default SuppressWarnings prefix for the given checker name
     */
    private static String getDefaultSuppressWarningsPrefix(String checkerName) {
        int lastDot = checkerName.lastIndexOf('.');
        String className = lastDot == -1 ? checkerName : checkerName.substring(lastDot + 1);
        int indexOfChecker = className.lastIndexOf("Checker");
        if (indexOfChecker == -1) {
            indexOfChecker = className.lastIndexOf("Subchecker");
        }
        String result = (indexOfChecker == -1) ? className : className.substring(0, indexOfChecker);
        return result.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the prefix that should be added when issuing an error or warning if the {@code
     * -AshowPrefixInWarningMessages} command-line option was passed.
     *
     * <p>The default implementation uses the default prefix based on the class name if that default
     * prefix is contained in {@link #getSuppressWarningsPrefixes()}. Otherwise, it uses the first
     * element of {@link #getSuppressWarningsPrefixes()}.
     *
     * @return the prefix that should be added when issuing an error or warning if the * {@code
     *     -AshowPrefixInWarningMessages} command-line option was passed
     */
    protected String getWarningMessagePrefix() {
        Collection<String> prefixes = this.getSuppressWarningsPrefixes();
        String defaultPrefix = getDefaultSuppressWarningsPrefix();
        if (prefixes.contains(defaultPrefix)) {
            return defaultPrefix;
        }
        for (String prefix : prefixes) {
            if (!prefix.equals(SUPPRESS_ALL_PREFIX)) {
                return prefix;
            }
        }
        // The set contained only SUPPRESS_ALL_PREFIX, in violation of the documented contract.
        throw new BugInCF(
                "getSuppressWarningsPrefixes() returned a set with no non-SUPPRESS_ALL entry");
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Skipping uses and defs
    //

    /**
     * Cache for {@link #shouldSkipUses(Element)}. Maps the qualified name of an enclosing class to
     * whether its uses should be skipped. An anonymous class, whose qualified name is empty, is not
     * cached.
     */
    private final IdentityHashMap<javax.lang.model.element.Name, Boolean> shouldSkipUsesCache =
            new IdentityHashMap<>();

    /**
     * Tests whether the class owner of the passed element matches the pattern specified in the
     * {@code checker.skipUses} property.
     *
     * <p>For the constructor of an anonymous class, this tests the class or interface that the
     * anonymous class extends or implements: the only use of the constructor is the class instance
     * creation, which names that class or interface.
     *
     * @param element the element
     * @return true iff the enclosing class of element should be skipped
     */
    public final boolean shouldSkipUses(@Nullable Element element) {
        if (element == null) {
            return false;
        }
        TypeElement typeElement = ElementUtils.enclosingTypeElement(element);
        if (typeElement == null) {
            throw new BugInCF(
                    "enclosingTypeElement(%s [%s]) => null%n", element, element.getClass());
        }
        if (ElementUtils.isAnonymousConstructor(element)) {
            DeclaredType supertype = ElementUtils.getAnonymousSupertype(typeElement);
            if (supertype != null) {
                typeElement = (TypeElement) supertype.asElement();
            }
        }
        javax.lang.model.element.Name qualifiedName = typeElement.getQualifiedName();
        boolean cacheable = qualifiedName.length() != 0;
        if (cacheable) {
            Boolean cached = shouldSkipUsesCache.get(qualifiedName);
            if (cached != null) {
                return cached;
            }
        }

        @SuppressWarnings("signature:assignment.type.incompatible" // TypeElement.toString():
        // @FullyQualifiedName
        )
        @FullyQualifiedName String name = typeElement.toString();
        boolean result = shouldSkipUses(name);
        if (cacheable) {
            shouldSkipUsesCache.put(qualifiedName, result);
        }
        return result;
    }

    /**
     * Returns true if the class owner of the passed type matches the pattern specified in the
     * {@code checker.skipUses} property. In contrast to {@link #shouldSkipUses(Element)} this
     * version can also be used from primitive types, which don't have an element.
     *
     * <p>Checkers that require their annotations not to be checked on certain JDK classes may
     * override this method to skip them. They shall call {@code super.shouldSkipUses(typeName)} to
     * also skip the classes matching the pattern.
     *
     * @param typeName the fully-qualified name of a type
     * @return true iff the enclosing class of element should be skipped
     */
    public boolean shouldSkipUses(@FullyQualifiedName String typeName) {
        // System.out.printf("shouldSkipUses(%s) %s%nskipUses %s%nonlyUses %s%nresult %s%n",
        //                   element,
        //                   name,
        //                   skipUsesPattern.matcher(name).find(),
        //                   onlyUsesPattern.matcher(name).find(),
        //                   (skipUsesPattern.matcher(name).find()
        //                    || ! onlyUsesPattern.matcher(name).find()));
        // StackTraceElement[] stea = new Throwable().getStackTrace();
        // for (int i=0; i<3; i++) {
        //     System.out.println("  " + stea[i]);
        // }
        // System.out.println();
        if (skipUsesPattern == null) {
            skipUsesPattern = getSkipUsesPattern(getOptions());
        }
        if (onlyUsesPattern == null) {
            onlyUsesPattern = getOnlyUsesPattern(getOptions());
        }
        return skipUsesPattern.matcher(typeName).find()
                || !onlyUsesPattern.matcher(typeName).find();
    }

    /**
     * Returns true if the class definition should not be checked because it matches the {@code
     * checker.skipDefs} property, or does not match the {@code checker.onlyDefs} property. An
     * anonymous or local class, which has no fully-qualified name, is checked if and only if its
     * innermost enclosing class with a fully-qualified name is.
     *
     * @param tree class to potentially skip
     * @return true if checker should not type-check {@code tree}
     */
    public boolean shouldSkipDefs(ClassTree tree) {
        String qualifiedName =
                namedEnclosingClass(TreeUtils.elementFromDeclaration(tree)).asType().toString();
        // System.out.printf("shouldSkipDefs(%s) %s%nskipDefs %s%nonlyDefs %s%nresult %s%n%n",
        //                   tree,
        //                   qualifiedName,
        //                   skipDefsPattern.matcher(qualifiedName).find(),
        //                   onlyDefsPattern.matcher(qualifiedName).find(),
        //                   (skipDefsPattern.matcher(qualifiedName).find()
        //                    || ! onlyDefsPattern.matcher(qualifiedName).find()));
        if (skipDefsPattern == null) {
            skipDefsPattern = getSkipDefsPattern(getOptions());
        }
        if (onlyDefsPattern == null) {
            onlyDefsPattern = getOnlyDefsPattern(getOptions());
        }

        return skipDefsPattern.matcher(qualifiedName).find()
                || !onlyDefsPattern.matcher(qualifiedName).find();
    }

    /**
     * Returns the innermost class that encloses {@code type}, or is {@code type}, and is not
     * enclosed in an anonymous or local class, nor is one itself. Its type, unlike that of an
     * anonymous or local class, prints as a fully-qualified name.
     *
     * @param type a class
     * @return the innermost class enclosing or equal to {@code type} that has a fully-qualified
     *     name
     */
    private static TypeElement namedEnclosingClass(TypeElement type) {
        @Nullable TypeElement named = null;
        for (@Nullable TypeElement t = type;
                t != null;
                t = ElementUtils.strictEnclosingTypeElement(t)) {
            NestingKind kind = t.getNestingKind();
            if (kind == NestingKind.ANONYMOUS || kind == NestingKind.LOCAL) {
                named = null;
            } else if (named == null) {
                named = t;
            }
        }
        // The outermost class is a top-level class, which is neither anonymous nor local.
        assert named != null : "@AssumeAssertion(nullness): a top-level class is named";
        return named;
    }

    /**
     * Returns true if the method definition should not be checked. The default implementation
     * returns false; subclasses may override it.
     *
     * @param tree method to potentially skip
     * @return true if checker should not type-check {@code tree}
     */
    public boolean shouldSkipDefs(MethodTree tree) {
        return false;
    }

    /**
     * Returns true if the variable declaration should not be checked: neither the declaration nor
     * its initializer, including any lambda or class in the initializer. Code that uses the
     * variable is still checked against its type. The default implementation returns false;
     * subclasses may override it.
     *
     * @param tree variable declaration to potentially skip
     * @return true if checker should not type-check {@code tree}
     */
    public boolean shouldSkipDefs(VariableTree tree) {
        return false;
    }

    /**
     * Returns true if the method definition should not be checked, because {@link
     * #shouldSkipDefs(ClassTree)} is true for its class or {@link #shouldSkipDefs(MethodTree)} is
     * true for the method.
     *
     * @param cls class to potentially skip
     * @param meth method to potentially skip
     * @return true if checker should not type-check {@code cls} or {@code meth}
     */
    public final boolean shouldSkipDefs(ClassTree cls, MethodTree meth) {
        return shouldSkipDefs(cls) || shouldSkipDefs(meth);
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Skipping files
    //

    /**
     * Returns true if the enclosing file path of the passed tree matches the pattern specified in
     * the {@code checker.skipFiles} property.
     *
     * @param tree a tree
     * @return true iff the enclosing directory of the tree should be skipped
     */
    public final boolean shouldSkipFiles(ClassTree tree) {
        if (tree == null) {
            return false;
        }
        TypeElement typeElement = TreeUtils.elementFromDeclaration(tree);
        if (typeElement == null) {
            throw new BugInCF("elementFromDeclaration(%s [%s]) => null%n", tree, tree.getClass());
        }
        String sourceFilePathForElement = ElementUtils.getSourceFilePath(typeElement);
        return shouldSkipFiles(sourceFilePathForElement);
    }

    /**
     * Returns true if the file at the file path should be not be checked because it matches the
     * {@code checker.skipFiles} property.
     *
     * @param path the path to the file to potentially skip
     * @return true iff the checker should not check the file at {@code path}
     */
    private boolean shouldSkipFiles(String path) {
        if (skipFilesPattern == null) {
            skipFilesPattern = getSkipFilesPattern(getOptions());
        }
        if (onlyFilesPattern == null) {
            onlyFilesPattern = getOnlyFilesPattern(getOptions());
        }

        return skipFilesPattern.matcher(path).find() || !onlyFilesPattern.matcher(path).find();
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Errors other than type-checking errors
    //

    /**
     * Log (that is, print) a user error.
     *
     * @param ce the user error to output
     */
    private void logUserError(UserError ce) {
        String msg = ce.getMessage();
        printMessage(msg);
    }

    /**
     * Log (that is, print) a type system error.
     *
     * @param ce the type system error to output
     */
    private void logTypeSystemError(TypeSystemError ce) {
        logBug(
                ce,
                "A type system implementation is buggy.  Please report the crash to the maintainer.");
    }

    /**
     * Log (that is, print) an internal error in the framework or a checker.
     *
     * @param ce the internal error to output
     */
    private void logBugInCF(BugInCF ce) {
        String checkerVersion;
        checkerVersion = getCheckerVersion();
        String msg = "The Checker Framework crashed.  Please report the crash.  ";
        if (checkerVersion != null) {
            msg += String.format("Version: Checker Framework %s. ", checkerVersion);
        }
        logBug(ce, msg);
    }

    /**
     * Log (that is, print) an internal error in the framework or a checker.
     *
     * @param ce the internal error to output
     * @param culprit a message to print about the cause
     */
    private void logBug(Throwable ce, String culprit) {
        String lineSeparator =
                getOptions().getOrDefault("exceptionLineSeparator", System.lineSeparator());
        StringJoiner msg = new StringJoiner(lineSeparator);
        if (ce.getCause() != null && ce.getCause() instanceof OutOfMemoryError) {
            msg.add(
                    String.format(
                            "OutOfMemoryError (max memory = %d, total memory = %d, free memory ="
                                    + " %d)",
                            Runtime.getRuntime().maxMemory(),
                            Runtime.getRuntime().totalMemory(),
                            Runtime.getRuntime().freeMemory()));
        } else {
            String message;
            if (getOptions().containsKey("exceptionLineSeparator")) {
                message = ce.getMessage().replaceAll(System.lineSeparator(), lineSeparator);
            } else {
                message = ce.getMessage();
            }
            msg.add(message);
            boolean noPrintErrorStack = getBooleanOption("noPrintErrorStack");

            msg.add("; " + culprit);
            if (noPrintErrorStack) {
                msg.add(
                        " To see the full stack trace, don't invoke the compiler with"
                                + " -AnoPrintErrorStack");
            } else {
                msg.add("Checker: " + this.getClass());
                if (this.visitor != null) {
                    msg.add("Visitor: " + this.visitor.getClass());
                }
                if (this.currentRoot != null && this.currentRoot.getSourceFile() != null) {
                    msg.add("Compilation unit: " + this.currentRoot.getSourceFile().getName());
                }

                DiagnosticPosition pos = null;
                if ((ce instanceof BugInCF) && ((BugInCF) ce).getLocation() != null) {
                    pos = (DiagnosticPosition) ((BugInCF) ce).getLocation();
                } else if (this.visitor != null) {
                    pos = (DiagnosticPosition) this.visitor.lastVisited;
                }
                if (pos != null) {
                    DiagnosticSource source =
                            new DiagnosticSource(this.currentRoot.getSourceFile(), null);
                    int linenr = source.getLineNumber(pos.getStartPosition());
                    int col = source.getColumnNumber(pos.getStartPosition(), true);
                    String line = source.getLine(pos.getStartPosition());

                    msg.add("Last visited tree at line " + linenr + " column " + col + ":");
                    msg.add(line);
                }

                Throwable forStackTrace = ce.getCause() != null ? ce.getCause() : ce;
                if (forStackTrace != null) {
                    msg.add(
                            "Exception: "
                                    + forStackTrace
                                    + "; "
                                    + UtilPlume.stackTraceToString(forStackTrace));
                    boolean printClasspath = forStackTrace instanceof NoClassDefFoundError;
                    Throwable cause = forStackTrace.getCause();
                    while (cause != null) {
                        msg.add(
                                "Underlying Exception: "
                                        + cause
                                        + "; "
                                        + UtilPlume.stackTraceToString(cause));
                        printClasspath |= cause instanceof NoClassDefFoundError;
                        cause = cause.getCause();
                    }

                    if (printClasspath) {
                        msg.add("Inspect your classpath, as there was a NoClassDefFoundError.");
                        /*
                          msg.add("Classpath:");
                          for (URI uri : new ClassGraph().getClasspathURIs()) {
                              msg.add(uri.toString());
                          }
                        */
                    }
                }
            }
        }

        printMessage(msg.toString());
    }

    /**
     * Reports {@code t}, thrown by {@code methodName}, as a compiler diagnostic rather than letting
     * it propagate out of the annotation processor.
     *
     * @param methodName the name of the method that threw {@code t}
     * @param t the throwable that {@code methodName} threw
     * @param p the path to the tree being processed, or null if none is being processed
     */
    private void logThrowable(String methodName, Throwable t, @Nullable TreePath p) {
        if (t instanceof UserError) {
            logUserError((UserError) t);
        } else if (t instanceof TypeSystemError) {
            logTypeSystemError((TypeSystemError) t);
        } else if (t instanceof BugInCF) {
            logBugInCF((BugInCF) t);
        } else {
            logBugInCF(wrapThrowableAsBugInCF(methodName, t, p));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Reports the throwable as a compiler diagnostic. {@link #typeProcessingOver()} is
     * overridable, and five checkers override it, so {@link AbstractTypeProcessor} wrapping the
     * call is what puts their work under this handler.
     */
    @Override
    protected void handleProcessingError(String methodName, Throwable t) {
        logThrowable("SourceChecker." + methodName, t, null);
    }

    /**
     * Converts a throwable to a BugInCF.
     *
     * @param methodName the method that caught the exception (redundant with stack trace)
     * @param t the throwable to be converted to a BugInCF
     * @param p what source code was being processed
     * @return a BugInCF that wraps the given throwable
     */
    private BugInCF wrapThrowableAsBugInCF(String methodName, Throwable t, @Nullable TreePath p) {
        return new BugInCF(
                methodName
                        + ": unexpected Throwable ("
                        + t.getClass().getSimpleName()
                        + ")"
                        + ((p == null)
                                ? ""
                                : " while processing "
                                        + p.getCompilationUnit().getSourceFile().getName())
                        + (t.getMessage() == null ? "" : "; message: " + t.getMessage()),
                t);
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Shutdown
    //

    /**
     * Returns true to indicate that method {@link #shutdownHook} should be added as a shutdownHook
     * of the JVM.
     *
     * @return true to add {@link #shutdownHook} as a shutdown hook of the JVM
     */
    protected boolean shouldAddShutdownHook() {
        return getBooleanOption("resourceStats");
    }

    /**
     * Method that gets called exactly once at shutdown time of the JVM. Checkers can override this
     * method to customize the behavior.
     *
     * <p>If you override this, you must also override {@link #shouldAddShutdownHook} to return
     * true.
     */
    protected void shutdownHook() {
        if (getBooleanOption("resourceStats")) {
            // Check for the "resourceStats" option and don't call shouldAddShutdownHook
            // to allow subclasses to override shouldXXX and shutdownHook and simply
            // call the super implementations.
            printStats();
        }
    }

    /** Print resource usage statistics. */
    protected void printStats() {
        List<MemoryPoolMXBean> memoryPools = ManagementFactory.getMemoryPoolMXBeans();
        for (MemoryPoolMXBean memoryPool : memoryPools) {
            System.out.println("Memory pool " + memoryPool.getName() + " statistics");
            System.out.println("  Pool type: " + memoryPool.getType());
            System.out.println("  Peak usage: " + memoryPool.getPeakUsage());
        }
    }

    // ///////////////////////////////////////////////////////////////////////////
    // Miscellaneous
    //

    /**
     * A helper function to parse a Properties file.
     *
     * @param cls the class whose location is the base of the file path
     * @param filePath the name/path of the file to be read
     * @param permitNonExisting if true, return an empty Properties if the file does not exist or
     *     cannot be parsed; if false, issue an error
     * @return the properties
     */
    protected Properties getProperties(Class<?> cls, String filePath, boolean permitNonExisting) {
        Properties prop = new Properties();
        try (InputStream base = cls.getResourceAsStream(filePath)) {
            if (base == null) {
                // The property file was not found.
                if (permitNonExisting) {
                    return prop;
                } else {
                    throw new BugInCF("Couldn't locate properties file " + filePath);
                }
            }

            prop.load(base);
        } catch (IOException e) {
            throw new BugInCF("Couldn't parse properties file: " + filePath, e);
        }
        return prop;
    }

    @Override
    public final SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latest();
    }

    /** True if the git.properties file has been printed. */
    private static boolean gitPropertiesPrinted = false;

    /** Print information about the git repository from which the Checker Framework was compiled. */
    private void printGitProperties() {
        if (gitPropertiesPrinted) {
            return;
        }
        gitPropertiesPrinted = true;

        try (InputStream in = getClass().getResourceAsStream("/git.properties");
                BufferedReader reader =
                        new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)); ) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        } catch (IOException e) {
            System.out.println("IOException while reading git.properties: " + e.getMessage());
        }
    }

    /**
     * Returns the version of the Checker Framework.
     *
     * @return the Checker Framework version, or null if not available
     */
    private @Nullable String getCheckerVersion() {
        // The file does not exist if a checker is run without the Checker Framework's jar file, as
        // in some JUnit tests.
        try {
            return checkerVersion(getProperties(SourceChecker.class, "/git.properties", true));
        } catch (BugInCF e) {
            // The file cannot be read.  Do not hide the crash that the version is printed for.
            return null;
        }
    }

    /**
     * Returns the version of the Checker Framework that the given properties describe. For a
     * release, this is only the version number. For a snapshot, or if the build had uncommitted
     * changes, it also contains the commit that was built and, for a snapshot, its branch.
     *
     * @param gitProperties the contents of the git.properties file; see the keys in
     *     checker/build.gradle
     * @return the Checker Framework version, or null if the properties do not contain it
     */
    /*package-private*/ static @Nullable String checkerVersion(Properties gitProperties) {
        String version = gitProperties.getProperty("git.build.version");
        if (version == null) {
            return null;
        }
        // git.dirty indicates modified tracked files and staged changes.  Untracked content doesn't
        // count, so not being dirty doesn't mean that exactly the printed commit is being run.
        boolean dirty = "true".equals(gitProperties.getProperty("git.dirty"));
        if (!version.endsWith("-SNAPSHOT") && !dirty) {
            return version;
        }
        StringBuilder result = new StringBuilder(version);
        // Only a snapshot has this property.  It is "HEAD" if no branch was checked out.
        String branch = gitProperties.getProperty("git.branch");
        if (branch != null && !branch.isEmpty() && !branch.equals("HEAD")) {
            result.append(", branch ").append(branch);
        }
        String commitTime = gitProperties.getProperty("git.commit.time");
        if (commitTime != null) {
            // For brevity, only date but not time of day.
            result.append(", ").append(commitTime.split("T", 2)[0]);
        }
        String commit = gitProperties.getProperty("git.commit.id.abbrev");
        if (commit != null) {
            result.append(", commit ").append(commit);
        }
        if (dirty) {
            result.append(", dirty=true");
        }
        return result.toString();
    }

    /**
     * Gradle and IntelliJ wrap the processing environment to gather information about modifications
     * done by annotation processor during incremental compilation. But the Checker Framework calls
     * methods from javac that require the processing environment to be {@code
     * com.sun.tools.javac.processing.JavacProcessingEnvironment}. They fail if given a proxy. This
     * method unwraps a proxy if one is used.
     *
     * @param env a processing environment
     * @return unwrapped environment if the argument is a proxy created by IntelliJ or Gradle;
     *     original value (the argument) if the argument is a javac processing environment
     * @throws BugInCF if method fails to retrieve {@code
     *     com.sun.tools.javac.processing.JavacProcessingEnvironment}
     */
    private static ProcessingEnvironment unwrapProcessingEnvironment(ProcessingEnvironment env) {
        if (env.getClass().getName()
                == "com.sun.tools.javac.processing.JavacProcessingEnvironment") { // interned
            return env;
        }
        // IntelliJ >2020.3 wraps the processing environment in a dynamic proxy.
        ProcessingEnvironment unwrappedIntelliJ = unwrapIntelliJ(env);
        if (unwrappedIntelliJ != null) {
            return unwrapProcessingEnvironment(unwrappedIntelliJ);
        }
        // Gradle incremental build also wraps the processing environment.
        for (Class<?> envClass = env.getClass();
                envClass != null;
                envClass = envClass.getSuperclass()) {
            ProcessingEnvironment unwrappedGradle = unwrapGradle(envClass, env);
            if (unwrappedGradle != null) {
                return unwrapProcessingEnvironment(unwrappedGradle);
            }
        }
        throw new BugInCF("Unexpected processing environment: %s %s", env, env.getClass());
    }

    /**
     * Tries to unwrap ProcessingEnvironment from proxy in IntelliJ 2020.3 or later.
     *
     * @param env possibly a dynamic proxy wrapping processing environment
     * @return unwrapped processing environment, null if not successful
     */
    private static @Nullable ProcessingEnvironment unwrapIntelliJ(ProcessingEnvironment env) {
        if (!Proxy.isProxyClass(env.getClass())) {
            return null;
        }
        InvocationHandler handler = Proxy.getInvocationHandler(env);
        try {
            Field field = handler.getClass().getDeclaredField("val$delegateTo");
            field.setAccessible(true);
            Object o = field.get(handler);
            if (o instanceof ProcessingEnvironment) {
                return (ProcessingEnvironment) o;
            }
            return null;
        } catch (NoSuchFieldException | IllegalAccessException e) {
            return null;
        }
    }

    /**
     * Tries to unwrap processing environment in Gradle incremental processing. Inspired by project
     * Lombok.
     *
     * @param delegateClass a class in which to find a {@code delegate} field
     * @param env a processing environment wrapper
     * @return unwrapped processing environment, null if not successful
     */
    private static @Nullable ProcessingEnvironment unwrapGradle(
            Class<?> delegateClass, ProcessingEnvironment env) {
        try {
            Field field = delegateClass.getDeclaredField("delegate");
            field.setAccessible(true);
            Object o = field.get(env);
            if (o instanceof ProcessingEnvironment) {
                return (ProcessingEnvironment) o;
            }
            return null;
        } catch (NoSuchFieldException | IllegalAccessException e) {
            return null;
        }
    }

    /**
     * Returns the path to the current compilation unit.
     *
     * @return path to the current compilation unit
     */
    public TreePath getPathToCompilationUnit() {
        return getTreePathCacher().getPath(currentRoot, currentRoot);
    }

    /**
     * Index of this checker {@link #getSubcheckers()} or the size of {@link #getSubcheckers()} if
     * this is the ultimate ancestor checker. Do not use this field directly. Call {@link
     * #getSubCheckerIndex()} instead.
     */
    private int subcheckerIndex = -1;

    /**
     * Index of this checker in {@link #getSubcheckers()} (when {@link #getSubcheckers()} is called
     * on the ultimate ancestor), or the size of {@link #getSubcheckers()} if this is the ancestor
     * checker.
     *
     * @return index of this checker in the ultimate ancestor's {@link #getSubcheckers()}, or the
     *     size of {@link #getSubcheckers()} if this is the ancestor checker
     */
    @SuppressWarnings("interning:not.interned") // Checking if ancestor is exactly this.
    protected int getSubCheckerIndex() {
        if (subcheckerIndex == -1) {
            SourceChecker ancestor = this;
            while (ancestor.parentChecker != null) {
                ancestor = ancestor.parentChecker;
            }
            if (ancestor == this) {
                subcheckerIndex = ancestor.getSubcheckers().size();
            } else {
                subcheckerIndex = ancestor.getSubcheckers().indexOf(this);
            }
            if (subcheckerIndex == -1) {
                throw new BugInCF("Checker not found in getSubcheckers.");
            }
        }
        return subcheckerIndex;
    }

    /** Represents a message (e.g., an error message) issued by a checker. */
    protected static class CheckerMessage implements Comparable<CheckerMessage> {
        /** The severity of the message. */
        final Diagnostic.Kind kind;

        /** The message itself. */
        final String message;

        /** The source code that the message is about. */
        final @InternedDistinct Tree source;

        /**
         * The path to {@link #source}, or null. Captured when the message is created, while the
         * path cache still holds it; only a {@link DiagnosticSink} consumes it.
         */
        final @Nullable TreePath path;

        /**
         * The checker that issued this message. The compound checker that depends on this checker
         * uses this to sort the messages.
         */
        final @InternedDistinct SourceChecker checker;

        /** The stack trace when the message was created. */
        final StackTraceElement[] trace;

        /** Machine-applicable suggested fixes for this message (possibly empty). */
        final List<SuggestedFixData> fixes;

        /**
         * Create a new CheckerMessage.
         *
         * @param kind kind of diagnostic, for example, error or warning
         * @param message error message that needs to be printed
         * @param source tree node causing the error
         * @param checker the type-checker in use
         * @param trace the stack trace when the message is created
         */
        protected CheckerMessage(
                Diagnostic.Kind kind,
                String message,
                @FindDistinct Tree source,
                @FindDistinct SourceChecker checker,
                StackTraceElement[] trace) {
            this(kind, message, source, null, checker, trace, Collections.emptyList());
        }

        /**
         * Create a new CheckerMessage with suggested fixes.
         *
         * @param kind kind of diagnostic, for example, error or warning
         * @param message error message that needs to be printed
         * @param source tree node causing the error
         * @param path the path to {@code source}, or null
         * @param checker the type-checker in use
         * @param trace the stack trace when the message is created
         * @param fixes machine-applicable suggested fixes (possibly empty)
         */
        protected CheckerMessage(
                Diagnostic.Kind kind,
                String message,
                @FindDistinct Tree source,
                @Nullable TreePath path,
                @FindDistinct SourceChecker checker,
                StackTraceElement[] trace,
                List<SuggestedFixData> fixes) {
            this.kind = kind;
            this.message = message;
            this.source = source;
            this.path = path;
            this.checker = checker;
            this.trace = trace;
            this.fixes = fixes;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }

            CheckerMessage that = (CheckerMessage) o;
            return this.kind == that.kind
                    && this.message.equals(that.message)
                    && this.source == that.source
                    && this.checker == that.checker;
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, message, source, checker);
        }

        @Override
        public String toString() {
            return "CheckerMessage{"
                    + "kind="
                    + kind
                    + ", checker="
                    + checker.getClass().getSimpleName()
                    + ", message='"
                    + message
                    + '\''
                    + ", source="
                    + source
                    + '}';
        }

        /**
         * Compares {@code other} with {@code this} {@link CheckerMessage}. Compares first by
         * position at which the error will be printed, then by kind of message, then the order in
         * which the checkers run, and finally by the message string.
         *
         * @param other the other CheckerMessage
         * @return a negative integer, zero, or a positive integer if this CheckerMessage is less
         *     than, equal to, or greater than {@code other}
         */
        @Override
        public int compareTo(CheckerMessage other) {
            int byPos = InternalUtils.compareDiagnosticPosition(this.source, other.source);
            if (byPos != 0) {
                return byPos;
            }

            int kind = this.kind.compareTo(other.kind);
            if (kind != 0) {
                return kind;
            }

            // Sort by order in which the checkers are run. (All the subcheckers,
            // followed by the checker.)
            int thisIndex = this.checker.getSubCheckerIndex();
            int otherIndex = other.checker.getSubCheckerIndex();
            if (thisIndex != otherIndex) {
                return Integer.compare(thisIndex, otherIndex);
            }

            return this.message.compareTo(other.message);
        }
    }
}
