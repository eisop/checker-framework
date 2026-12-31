package org.checkerframework.framework.stub;

import com.sun.source.tree.CompilationUnitTree;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.CanonicalNameOrEmpty;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.framework.qual.FromStubFile;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.stub.AnnotationFileParser.AnnotationFileAnnotations;
import org.checkerframework.framework.stub.AnnotationFileParser.RecordComponentStub;
import org.checkerframework.framework.stub.AnnotationFileUtil.AnnotationFileType;
import org.checkerframework.framework.stubifier.BinaryStubFileGenerator;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.visitor.DoubleAnnotatedTypeScanner;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.SystemUtil;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.UserError;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.SystemPlume;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.lang.ProcessBuilder.Redirect;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.JarURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;

// import io.github.classgraph.ClassGraph;

/**
 * Holds information about types parsed from annotation files (stub files or ajava files). When
 * using an ajava file, only holds information on public elements as with stub files.
 */
public class AnnotationFileElementTypes {

    /** Name of the annotated JDK directory inside {@code checker.jar}. */
    private static final String ANNOTATED_JDK_PATH = "annotated-jdk";

    /**
     * The directory segment that separates a JDK module directory from the package hierarchy below
     * it, in the annotated JDK's {@code src/<module>/share/classes/<package>} layout.
     */
    private static final String SHARE_CLASSES = "/share/classes/";

    /** Annotations from annotation files (but not from annotated JDK files). */
    final AnnotationFileAnnotations annotationFileAnnos;

    /** The number of ongoing parsing tasks. */
    private int parsingCount;

    /** AnnotatedTypeFactory. */
    private final AnnotatedTypeFactory atypeFactory;

    /**
     * Mapping from fully-qualified class name to corresponding JDK stub file from the file system
     * that have not yet been read. When a file is read, its mapping is removed from this map.
     *
     * <p>By contrast, {@link #remainingJdkStubFilesJar} contains JDK stub files from checker.jar.
     */
    private final Map<String, Path> remainingJdkStubFiles = new HashMap<>();

    /**
     * Mapping from fully-qualified class name to the corresponding JDK stub file name inside
     * checker.jar that has not yet been read. When a file is read, its mapping is removed from this
     * map.
     *
     * <p>By contrast, {@link #remainingJdkStubFiles} contains JDK stub files from the file system.
     * When the binary stub path is active, both maps are also pruned for any class handled via
     * {@link BinaryStubReader}, so the text parser is not invoked for classes already loaded from
     * the binary format.
     */
    private final Map<String, String> remainingJdkStubFilesJar = new HashMap<>();

    /**
     * Mapping from fully-qualified package name to the path of the file system {@code
     * package-info.java} declaring it, for every package the annotated JDK gives declaration
     * annotations to. Unlike {@link #remainingJdkStubFiles}, entries are not removed as they are
     * read: this map exists only for {@code BinaryStubDiffChecker} to re-parse a package's text
     * source for comparison against the binary {@link BinaryStubData#packages} record; production
     * code never text-parses {@code package-info.java} once the binary stub is loaded (see {@link
     * #prepJdkFromFile}).
     */
    private final Map<String, Path> packageInfoPathsByPackage = new HashMap<>();

    /**
     * Mapping from fully-qualified package name to the corresponding {@code package-info.java} jar
     * entry name inside checker.jar. The jar counterpart of {@link #packageInfoPathsByPackage}; see
     * its documentation.
     */
    private final Map<String, String> packageInfoJarEntriesByPackage = new HashMap<>();

    /**
     * Mapping from fully-qualified module name to the path of the file system {@code
     * module-info.java} declaring it, for every module the annotated JDK gives declaration
     * annotations to. The module counterpart of {@link #packageInfoPathsByPackage}; see its
     * documentation.
     */
    private final Map<String, Path> moduleInfoPathsByModule = new HashMap<>();

    /**
     * Mapping from fully-qualified module name to the corresponding {@code module-info.java} jar
     * entry name inside checker.jar. The jar counterpart of {@link #moduleInfoPathsByModule}; see
     * its documentation.
     */
    private final Map<String, String> moduleInfoJarEntriesByModule = new HashMap<>();

    /**
     * Cache for binary stub data and its associated metadata (e.g., inner classes mapping). This
     * cache is stored in the compilation context to be shared across all checker and factory
     * instances in the same compilation run.
     *
     * <p>The {@link BinaryStubData} itself contains no javac objects (only strings and primitives),
     * so it is additionally cached per JVM in {@link #loadedBinaryStubData}; only this wrapper,
     * whose caches hold javac {@code Element}s and {@code AnnotationMirror}s, is per-compilation.
     */
    static class BinaryStubDataCache {
        /** The loaded binary stub data. */
        final BinaryStubData data;

        /**
         * A map from the fully-qualified name of an outermost class to the records of its inner
         * classes. Computed lazily.
         */
        Map<String, List<BinaryStubData.ClassRecord>> innerClassesMap = null;

        /**
         * Cache of parsed annotation mirrors. Shared across all factories in the same compilation
         * to avoid repeatedly creating identical annotation mirrors for the same record. Keyed by
         * identity: each {@link BinaryStubData} creates one canonical {@code AnnotationRecord}
         * instance per pool entry, and structural equality must not be used because records from
         * different binary files (the annotated JDK, per-checker {@code .astub} binaries) contain
         * indices into different string pools.
         *
         * <p>A null value memoises "this record cannot be resolved" -- the annotation's type is not
         * on the annotation-processor classpath. Use {@code containsKey} to tell such an entry from
         * an absent one; see {@code BinaryStubReader#getAnnotationMirror}.
         */
        final IdentityHashMap<BinaryStubData.AnnotationRecord, @Nullable AnnotationMirror>
                annoCache = new IdentityHashMap<>();

        /**
         * Cache of parsed annotation mirrors for records containing name literals. These records
         * are resolved in the context of the enclosing class name.
         */
        final IdentityHashMap<
                        BinaryStubData.AnnotationRecord, Map<String, @Nullable AnnotationMirror>>
                nameLiteralAnnoCache = new IdentityHashMap<>();

        /** Cache of resolved {@code Class} literal types to avoid repeated element lookups. */
        final Map<String, TypeMirror> resolvedClassTypesCache = new HashMap<>();

        /**
         * Cache of resolved constant values to avoid repeated class hierarchy lookups.
         *
         * <p>The outer map is keyed by the fully-qualified name of the class containing the
         * constant. The inner map is keyed by the simple name of the constant, and its value is the
         * resolved constant object (e.g., an {@code Element} or a primitive value). A null value in
         * the inner map indicates that the constant could not be resolved.
         */
        final Map<String, Map<String, Object>> resolvedConstantsCache = new HashMap<>();

        /**
         * Map from fully-qualified class name to the name of the jar entry containing its text
         * stub, shared across all factories in the compilation so the checker.jar entry list is
         * enumerated only once per compilation rather than once per factory. {@code null} until the
         * first factory performs the enumeration. Only used when the JDK stubs come from a jar; see
         * {@link #jdkStubPathsByClass} for the directory case.
         */
        @Nullable Map<String, String> jdkJarEntriesByClass = null;

        /**
         * Map from fully-qualified class name to the path of the file containing its text stub,
         * shared across all factories in the compilation so the JDK directory is walked only once
         * per compilation rather than once per factory. {@code null} until the first factory
         * performs the walk. Only used when the JDK stubs come from a directory; see {@link
         * #jdkJarEntriesByClass} for the jar case.
         */
        @Nullable Map<String, Path> jdkStubPathsByClass = null;

        /**
         * Map from fully-qualified package name to the name of the jar entry containing its {@code
         * package-info.java}, shared across all factories in the compilation like {@link
         * #jdkJarEntriesByClass}. {@code null} until the first factory performs the enumeration.
         * Only used when the JDK stubs come from a jar and only by {@code BinaryStubDiffChecker}
         * (production code never text-parses {@code package-info.java} once the binary stub is
         * loaded); see {@link #jdkPackageInfoPathsByPackage} for the directory case.
         */
        @Nullable Map<String, String> jdkPackageInfoJarEntriesByPackage = null;

        /**
         * Map from fully-qualified package name to the path of the file containing its {@code
         * package-info.java}, shared across all factories in the compilation like {@link
         * #jdkStubPathsByClass}. {@code null} until the first factory performs the walk. Only used
         * when the JDK stubs come from a directory and only by {@code BinaryStubDiffChecker}; see
         * {@link #jdkPackageInfoJarEntriesByPackage} for the jar case.
         */
        @Nullable Map<String, Path> jdkPackageInfoPathsByPackage = null;

        /**
         * Map from fully-qualified module name to the name of the jar entry containing its {@code
         * module-info.java}, shared across all factories in the compilation like {@link
         * #jdkPackageInfoJarEntriesByPackage}; see {@link #jdkModuleInfoPathsByModule} for the
         * directory case.
         */
        @Nullable Map<String, String> jdkModuleInfoJarEntriesByModule = null;

        /**
         * Map from fully-qualified module name to the path of the file containing its {@code
         * module-info.java}, shared across all factories in the compilation like {@link
         * #jdkPackageInfoPathsByPackage}; see {@link #jdkModuleInfoJarEntriesByModule} for the jar
         * case.
         */
        @Nullable Map<String, Path> jdkModuleInfoPathsByModule = null;

        /**
         * Constructs a new cache holding the given binary stub data.
         *
         * @param data the binary stub data to cache
         */
        BinaryStubDataCache(BinaryStubData data) {
            this.data = data;
        }
    }

    /**
     * Binary stub data parsed from {@code annotated-jdk.bin.gz}, cached for the lifetime of the
     * JVM, keyed by the URL of the binary stub resource. {@link BinaryStubData} is immutable after
     * construction and contains only strings and primitives (no javac objects), so it can safely be
     * shared across compilations — e.g. across the many in-process compilations of a test-suite
     * run, or across builds in a persistent Gradle worker — avoiding a re-read and re-parse of the
     * ~340 KB compressed file for every compilation.
     */
    private static final Map<String, BinaryStubData> loadedBinaryStubData =
            new ConcurrentHashMap<>(2);

    /**
     * The key used to store and retrieve the {@link BinaryStubDataCache} from the compilation
     * context.
     */
    private static final com.sun.tools.javac.util.Context.Key<BinaryStubDataCache>
            BINARY_STUB_DATA_KEY = new com.sun.tools.javac.util.Context.Key<>();

    /**
     * The key used to store and retrieve, from the compilation context, the text-parsing warnings
     * that have already been issued; see {@link #warnOnce}. The set lives in the context, not in
     * this object or in {@link BinaryStubDataCache}, for two reasons: a compound checker such as
     * the Nullness Checker has several sub-checker factories, each with its own
     * AnnotationFileElementTypes, which would otherwise each issue the same warning; and the
     * warning that matters most -- that an annotated JDK has no binary stub at all -- is issued
     * exactly when there is no {@code BinaryStubDataCache} to hold the set.
     */
    private static final com.sun.tools.javac.util.Context.Key<Set<String>>
            TEXT_PARSING_WARNINGS_KEY = new com.sun.tools.javac.util.Context.Key<>();

    /**
     * The key used to store and retrieve, from the compilation context, the cache of resolved
     * {@code -Astubs} binary-stub state; see {@link #getCommandLineStubLocationCache}. Lives in the
     * context, like {@link #TEXT_PARSING_WARNINGS_KEY}, because {@code -Astubs} is a single,
     * compilation-wide option: every sub-checker factory processes exactly the same files and would
     * otherwise each redo the same directory walk, bundle parse, and per-file read-and-digest.
     */
    private static final com.sun.tools.javac.util.Context.Key<
                    Map<String, CommandLineStubLocationCache>>
            COMMAND_LINE_STUB_CACHE_KEY = new com.sun.tools.javac.util.Context.Key<>();

    /** Message key: the annotated JDK has no binary stub, or it could not be read. */
    private static final @CompilerMessageKey String TEXT_PARSING_JDK_KEY = "text.parsing.jdk";

    /** Message key: a JDK class has no record in the binary stub that was loaded. */
    private static final @CompilerMessageKey String TEXT_PARSING_JDK_CLASS_KEY =
            "text.parsing.jdk.class";

    /** Message key: a stub file that a checker ships has no binary stub. */
    private static final @CompilerMessageKey String TEXT_PARSING_STUB_KEY = "text.parsing.stub";

    /**
     * Message key: a user-supplied {@code -Astubs} file's binary stub (a bundle entry, or a
     * per-file sibling) does not match the file's current content.
     */
    private static final @CompilerMessageKey String STALE_BINARY_STUB_KEY = "stale.binary.stub";

    /**
     * Message key: a {@code -Astubs} location has an incomplete binary stub setup -- some, but not
     * all, of its {@code .astub} files were read from a pre-parsed binary form.
     */
    private static final @CompilerMessageKey String TEXT_PARSING_COMMAND_LINE_STUB_KEY =
            "text.parsing.command.line.stub";

    /**
     * Locally cached reference to the compilation-context {@link BinaryStubDataCache}, avoiding
     * repeated casts through the processing environment on every call.
     */
    private @Nullable BinaryStubDataCache cachedBinaryStubDataCache = null;

    /**
     * True once {@link #prepJdkStubs()} has finished running for this factory. Used to memoize a
     * negative {@link #getBinaryStubDataCache()} lookup: {@link #prepJdkStubs()} is this factory's
     * only opportunity to load the binary JDK stub (it runs exactly once, from {@link
     * #parseStubFiles()}), so if it completes without ever calling {@link #setBinaryStubDataCache},
     * no later call will find one in the compilation context either -- the classpath resource that
     * would produce one cannot appear partway through a single JVM's compilation. Only ever set
     * from {@code false} to {@code true}.
     */
    private boolean binaryStubCacheChecked = false;

    /**
     * Retrieves the {@link BinaryStubDataCache} from the compilation context.
     *
     * @return the cached binary stub data, or {@code null} if it has not been loaded yet
     */
    @Nullable BinaryStubDataCache getBinaryStubDataCache() {
        if (cachedBinaryStubDataCache != null || binaryStubCacheChecked) {
            return cachedBinaryStubDataCache;
        }
        com.sun.tools.javac.util.Context context =
                ((com.sun.tools.javac.processing.JavacProcessingEnvironment)
                                atypeFactory.getChecker().getProcessingEnvironment())
                        .getContext();
        cachedBinaryStubDataCache = context.get(BINARY_STUB_DATA_KEY);
        return cachedBinaryStubDataCache;
    }

    /**
     * Stores the {@link BinaryStubDataCache} in the compilation context.
     *
     * @param cache the cache to store
     */
    private void setBinaryStubDataCache(BinaryStubDataCache cache) {
        com.sun.tools.javac.util.Context context =
                ((com.sun.tools.javac.processing.JavacProcessingEnvironment)
                                atypeFactory.getChecker().getProcessingEnvironment())
                        .getContext();
        context.put(BINARY_STUB_DATA_KEY, cache);
        cachedBinaryStubDataCache = cache;
    }

    /**
     * Set of fully-qualified class names whose annotations have already been applied from the
     * binary JDK stub. Used to ensure each class is only processed once via the binary path,
     * without interfering with {@link #processingClasses} which is managed by {@link
     * AnnotationFileParser}.
     */
    private final Set<String> processedBinaryClasses = new HashSet<>();

    /**
     * Retrieves all inner class records for a given outermost class name from the binary data.
     *
     * @param outermostClass the fully-qualified name of the outermost class
     * @return the list of inner class records, or an empty list if none are found
     */
    List<BinaryStubData.ClassRecord> getInnerClassesFromBinary(String outermostClass) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        if (cache == null) {
            return Collections.emptyList();
        }
        if (cache.innerClassesMap == null) {
            cache.innerClassesMap = new HashMap<>();
            for (BinaryStubData.ClassRecord cr : cache.data.classes.values()) {
                if (cr.outerNameIndex != 0) {
                    String outerName = cache.data.stringPool[cr.outerNameIndex];
                    cache.innerClassesMap
                            .computeIfAbsent(outerName, x -> new ArrayList<>())
                            .add(cr);
                }
            }
        }
        return cache.innerClassesMap.getOrDefault(outermostClass, Collections.emptyList());
    }

    /** Which version number of the annotated JDK should be used? */
    private final String annotatedJdkVersion;

    /** Should the JDK be parsed? */
    private final boolean shouldParseJdk;

    /**
     * True if this is the stub-types AFET ({@code stubTypes}); false if it is an ajava-types AFET
     * ({@code ajavaTypes} or {@code currentFileAjavaTypes}). Binary JDK stub loading is only
     * performed for stub-types AFETs; loading via an ajava-types AFET would happen during {@code
     * AnnotatedTypeFactory.fromElement()} before user-supplied stub files are fully parsed, causing
     * the binary's annotations to override the user stubs.
     */
    private final boolean isStubTypes;

    /** Parse all JDK files at startup rather than as needed. */
    private final boolean parseAllJdkFiles;

    /** True if -ApermitMissingJdk was passed on the command line. */
    private final boolean permitMissingJdk;

    /** True if -Aignorejdkastub was passed on the command line. */
    private final boolean ignorejdkastub;

    /** True if -AstubDebug was passed on the command line. */
    private final boolean stubDebug;

    /**
     * Stores the fully qualified name of top-level classes (from any type of stub file) that are
     * currently being parsed. This can stop recursively parsing an annotated JDK class that is
     * currently being processed, which prevents conflicts of definition and infinite loops.
     */
    private final Set<String> processingClasses = new LinkedHashSet<>();

    /**
     * Cache from TypeElement to (method simple-signature → ExecutableElement) for methods declared
     * directly in that TypeElement. Shared across all {@link AnnotationFileParser} instances within
     * this factory so that the O(N) index-build cost is paid at most once per class per
     * compilation.
     */
    private final IdentityHashMap<TypeElement, Map<String, ExecutableElement>> methodSigIndexCache =
            new IdentityHashMap<>();

    /**
     * Cache from TypeElement to (constructor simple-signature → ExecutableElement) for constructors
     * declared directly in that TypeElement.
     */
    private final IdentityHashMap<TypeElement, Map<String, ExecutableElement>>
            constructorSigIndexCache = new IdentityHashMap<>();

    /**
     * Returns a map from simple signature to ExecutableElement for all methods declared directly in
     * {@code typeElt}. The map is built once per TypeElement and reused across stub files.
     *
     * @param typeElt the type element
     * @return map from method simple signature to ExecutableElement
     */
    Map<String, ExecutableElement> methodSigIndex(TypeElement typeElt) {
        return methodSigIndexCache.computeIfAbsent(
                typeElt,
                t ->
                        buildSigIndex(
                                ElementFilter.methodsIn(t.getEnclosedElements()),
                                stubDebug,
                                atypeFactory.getProcessingEnv()));
    }

    /**
     * Returns a map from simple signature to ExecutableElement for all constructors declared
     * directly in {@code typeElt}. The map is built once per TypeElement and reused across stub
     * files.
     *
     * @param typeElt the type element
     * @return map from constructor simple signature to ExecutableElement
     */
    Map<String, ExecutableElement> constructorSigIndex(TypeElement typeElt) {
        return constructorSigIndexCache.computeIfAbsent(
                typeElt,
                t ->
                        buildSigIndex(
                                ElementFilter.constructorsIn(t.getEnclosedElements()),
                                stubDebug,
                                atypeFactory.getProcessingEnv()));
    }

    /**
     * Builds a map from simple signature to element for the given executables, with debug printing
     * disabled. Package-private (rather than private) so that {@code
     * AnnotationFileElementTypesTest} can exercise it directly with a constructed list of
     * executables, without needing a full {@link AnnotatedTypeFactory}.
     *
     * @param executables the methods or constructors to index
     * @return map from simple signature to element
     */
    static Map<String, ExecutableElement> buildSigIndex(List<ExecutableElement> executables) {
        return buildSigIndex(executables, false, null);
    }

    /**
     * Builds a map from simple signature to element for the given executables.
     *
     * @param executables the methods or constructors to index
     * @param stubDebug true if {@code -AstubDebug} was passed on the command line; if so, an
     *     executable that is skipped because its signature cannot be computed is reported via
     *     {@code processingEnv}
     * @param processingEnv the processing environment to report skipped executables through; may be
     *     null if {@code stubDebug} is false
     * @return map from simple signature to element
     */
    static Map<String, ExecutableElement> buildSigIndex(
            List<ExecutableElement> executables,
            boolean stubDebug,
            @Nullable ProcessingEnvironment processingEnv) {
        Map<String, ExecutableElement> index = new HashMap<>(executables.size() * 2);
        for (ExecutableElement executable : executables) {
            try {
                index.put(ElementUtils.getSimpleSignature(executable), executable);
            } catch (BugInCF e) {
                // Skip executables whose signature cannot be computed, e.g. because a parameter
                // type is an unresolvable (error) type -- TypesUtils.simpleTypeName throws
                // BugInCF for exactly that case, e.g. a JDK-internal parameter type like
                // sun.util.locale.provider.LocaleResources that is not exported to the annotation
                // processor's module. Such executables cannot be matched by any stub record anyway.
                if (stubDebug) {
                    AnnotationFileParser.stubDebugStatic(
                            processingEnv,
                            "buildSigIndex: skipping %s, signature could not be computed: %s",
                            executable,
                            e.getMessage());
                }
            }
        }
        return index;
    }

    /**
     * Creates an empty annotation source.
     *
     * @param atypeFactory a type factory
     * @param isStubTypes true if this AFET holds stub-file annotations (it is the stub-types field
     *     of {@link AnnotatedTypeFactory}); false if it holds ajava-file annotations ({@code
     *     ajavaTypes} or {@code currentFileAjavaTypes}). Binary JDK stub loading is only performed
     *     when this is true; see {@link #isStubTypes}.
     */
    public AnnotationFileElementTypes(AnnotatedTypeFactory atypeFactory, boolean isStubTypes) {
        this.atypeFactory = atypeFactory;
        this.isStubTypes = isStubTypes;
        this.annotationFileAnnos = new AnnotationFileAnnotations();
        this.parsingCount = 0;
        String release = SystemUtil.getReleaseValue(atypeFactory.getProcessingEnv());
        this.annotatedJdkVersion =
                release != null ? release : String.valueOf(SystemUtil.jreVersion);

        SourceChecker checker = atypeFactory.getChecker();
        this.ignorejdkastub = checker.getBooleanOption("ignorejdkastub");
        this.shouldParseJdk = !ignorejdkastub;
        this.parseAllJdkFiles = checker.getBooleanOption("parseAllJdk");
        this.permitMissingJdk = checker.getBooleanOption("permitMissingJdk");
        this.stubDebug = checker.getBooleanOption("stubDebug");
    }

    /**
     * Returns true if files are currently being parsed; otherwise, false.
     *
     * @return true if files are currently being parsed; otherwise, false
     */
    public boolean isParsing() {
        return parsingCount > 0;
    }

    /**
     * The {@code @FromStubFile} mirror used to mark elements loaded from binary built-in stub
     * files, built lazily by {@link #getFromStubFileAnno}.
     */
    private @Nullable AnnotationMirror fromStubFileAnno = null;

    /**
     * Returns the {@code @FromStubFile} mirror, building it on first use.
     *
     * @return the {@code @FromStubFile} mirror
     */
    private AnnotationMirror getFromStubFileAnno() {
        if (fromStubFileAnno == null) {
            fromStubFileAnno =
                    AnnotationBuilder.fromClass(atypeFactory.getElementUtils(), FromStubFile.class);
        }
        return fromStubFileAnno;
    }

    /**
     * Returns the parsed binary stub data for the given resource, reading and parsing it on the
     * first request in this JVM and returning the cached copy afterwards (see {@link
     * #loadedBinaryStubData}).
     *
     * @param binURL the URL of the {@code .bin.gz} resource
     * @return the parsed binary stub data
     * @throws IOException if the resource cannot be read or has an invalid format
     */
    private static BinaryStubData loadBinaryStubData(URL binURL) throws IOException {
        try {
            return loadedBinaryStubData.computeIfAbsent(
                    binURL.toString(),
                    key -> {
                        try (InputStream in = binURL.openStream()) {
                            return BinaryStubData.read(in);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /**
     * Fully-qualified name of the differential checker, which lives in the published {@code
     * framework-test} artifact rather than in {@code checker.jar}: it is a verification tool, and a
     * checker that ships its own annotated JDK can put {@code framework-test} on its
     * annotation-processor classpath to check that JDK with {@code -AbinaryStubDiffCheck}. It stays
     * in this package so it can keep reading this class's package-private state.
     */
    private static final String DIFF_CHECKER_CLASS =
            "org.checkerframework.framework.stub.BinaryStubDiffChecker";

    /**
     * Invokes a static method of {@code BinaryStubDiffChecker} reflectively.
     *
     * <p>If the class is absent -- the ordinary case, since it is not on a released {@code
     * checker.jar} -- reports a {@code UserError} rather than failing obscurely.
     *
     * @param methodName the static method to invoke
     * @param parameterTypes the method's parameter types
     * @param args the arguments to pass
     */
    private void invokeDiffChecker(String methodName, Class<?>[] parameterTypes, Object[] args) {
        Method method;
        try {
            method = Class.forName(DIFF_CHECKER_CLASS).getMethod(methodName, parameterTypes);
        } catch (ClassNotFoundException e) {
            throw new UserError(
                    "-AbinaryStubDiffCheck requires "
                            + DIFF_CHECKER_CLASS
                            + " on the annotation-processor classpath. It ships in the"
                            + " framework-test artifact, not in checker.jar.");
        } catch (NoSuchMethodException e) {
            throw new BugInCF("Cannot find " + DIFF_CHECKER_CLASS + "." + methodName, e);
        }
        try {
            method.invoke(null, args);
        } catch (IllegalAccessException e) {
            throw new BugInCF("Cannot call " + DIFF_CHECKER_CLASS + "." + methodName, e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new BugInCF("Cannot call " + DIFF_CHECKER_CLASS + "." + methodName, cause);
        }
    }

    /**
     * Loads a built-in stub file from its pre-parsed binary form and applies all of it eagerly,
     * marking matched elements with {@code @FromStubFile} exactly as the text parser does for
     * built-in stub files. The parsed binary is cached per JVM.
     *
     * <p>When the {@code -AbinaryStubDiffCheck} option is set, the same stub file is also text
     * parsed into a scratch container and compared against the binary result; see {@code
     * BinaryStubDiffChecker#diffBuiltinStub}. That class is not on this source set's classpath, so
     * it is named, not linked, and reached through {@link #invokeDiffChecker}.
     *
     * @param binURL the URL of the {@code .bin.gz} resource
     * @param textResourceURL the URL of the corresponding {@code .astub} resource, used by the
     *     differential check; may be {@code null} if unknown
     * @param description resource description for diagnostics
     * @return true if the binary was loaded and applied; false if it could not be read (the caller
     *     should fall back to text parsing)
     */
    private boolean loadBuiltinBinaryStub(
            URL binURL, @Nullable URL textResourceURL, String description) {
        BinaryStubData data;
        try {
            data = loadBinaryStubData(binURL);
        } catch (IOException e) {
            atypeFactory
                    .getChecker()
                    .message(
                            Diagnostic.Kind.NOTE,
                            "Could not read "
                                    + binURL
                                    + ", falling back to text parsing. Error: "
                                    + e.getMessage());
            return false;
        }
        applyBinaryStub(data, textResourceURL, description);
        return true;
    }

    /**
     * Applies a binary stub's data eagerly, and runs the differential check against its text form
     * if {@code -AbinaryStubDiffCheck} is set. Shared by builtin stub files ({@link
     * #loadBuiltinBinaryStub}) and user-supplied {@code -Astubs} binary stubs ({@link
     * #commandLineBinaryStub}, {@link #commandLineBinaryStubFromJarEntry}): all are read eagerly
     * and in full, unlike the annotated JDK's lazy, per-class binary loading.
     *
     * <p>Applying the data is not guarded: a failure here is a bug in this framework's own reader
     * or writer, not a recoverable property of the input, and falling back to text parsing would
     * merge the text annotations on top of a partially applied binary stub.
     *
     * <p>The differential check always compares against a {@code BUILTIN_STUB} text parse, even for
     * a command-line stub, which is ordinarily parsed as {@code COMMAND_LINE_STUB}. The two file
     * types diverge only in {@code AnnotationFileParser#skipNode} under {@code
     * -AmergeStubsWithSource}, which {@link #useBinaryForCommandLineStubs} excludes from the binary
     * path entirely; a future file-type distinction elsewhere would need this revisited.
     *
     * @param data the binary stub data to apply
     * @param textResourceURL the URL of the corresponding {@code .astub} resource, used by the
     *     differential check; may be {@code null} if unknown
     * @param description resource description for diagnostics
     */
    private void applyBinaryStub(
            BinaryStubData data, @Nullable URL textResourceURL, String description) {
        applyBinaryStubData(data, annotationFileAnnos);
        if (isStubTypes
                && textResourceURL != null
                && atypeFactory.getChecker().getBooleanOption("binaryStubDiffCheck")) {
            invokeDiffChecker(
                    "diffBuiltinStub",
                    new Class<?>[] {
                        String.class,
                        URL.class,
                        BinaryStubData.class,
                        AnnotationFileElementTypes.class,
                        AnnotatedTypeFactory.class
                    },
                    new Object[] {description, textResourceURL, data, this, atypeFactory});
        }
    }

    /**
     * Returns true if a {@code -Astubs} file may be read from its pre-parsed binary form (a bundle
     * entry, or a per-file {@code .astub.bin.gz} sibling) instead of being text-parsed.
     *
     * <p>False whenever an option is set that changes text parsing's own behavior or diagnostics in
     * a way the binary reader cannot reproduce:
     *
     * <ul>
     *   <li>{@code -AmergeStubsWithSource}: the text parser applies annotations on private
     *       declarations in this mode; {@code BinaryStubWriter} always omits them.
     *   <li>{@code -AstubWarnIfNotFound}, {@code -AstubWarnIfNotFoundIgnoresClasses}, {@code
     *       -AstubWarnIfOverwritesBytecode}, {@code -AstubWarnIfRedundantWithBytecode}: the text
     *       parser can issue these diagnostics; the binary reader never does (it only applies
     *       records the writer already resolved).
     *   <li>{@code -AstubDebug}: debugging traces the text parser emits, with no binary-reader
     *       equivalent.
     * </ul>
     *
     * <p>{@code -AstubWarnIfNotFound}'s absence from the command line does not itself mean that
     * diagnostic is off: {@code AnnotationFileParser} defaults it on for command-line stubs unless
     * {@code -AstubNoWarnIfNotFound} is also given. That default is not gated on here, since doing
     * so would disable the binary path for nearly every {@code -Astubs} invocation; see the manual.
     *
     * @return true if binary {@code -Astubs} files may be used for this compilation
     */
    private boolean useBinaryForCommandLineStubs() {
        BaseTypeChecker checker = atypeFactory.getChecker();
        return !stubDebug
                && !checker.getBooleanOption("mergeStubsWithSource")
                && !checker.getBooleanOption("stubWarnIfNotFound")
                && !checker.getBooleanOption("stubWarnIfNotFoundIgnoresClasses")
                && !checker.getBooleanOption("stubWarnIfOverwritesBytecode")
                && !checker.getBooleanOption("stubWarnIfRedundantWithBytecode");
    }

    /**
     * Looks for a binary stub bundle beside {@code dir}, i.e. at {@code dir}'s own path with {@link
     * BinaryStubBundle#SUFFIX} appended.
     *
     * @param dir a directory passed to {@code -Astubs}
     * @return the bundle, or {@code null} if there is none beside {@code dir}: no such file exists
     *     (the ordinary case), or one exists but is not a bundle (a name collision with a per-file
     *     binary stub; see {@code BinaryStubWriter#BUNDLE_SUFFIX}) -- silent either way, since
     *     neither is damage -- or one looks like a bundle but cannot be read, which issues a NOTE
     */
    private @Nullable BinaryStubBundle binaryStubBundleFor(File dir) {
        File bundleFile = new File(dir.getPath() + BinaryStubBundle.SUFFIX);
        if (!bundleFile.isFile() || !looksLikeBundle(bundleFile)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(bundleFile.toPath())) {
            return new BinaryStubBundle(in);
        } catch (IOException e) {
            noteCouldNotRead(bundleFile.toString(), "per-file binary stubs or text parsing", e);
            return null;
        }
    }

    /**
     * Issues a NOTE that a binary stub could not be read, so something else is used instead. Not
     * deduplicated, unlike {@link #warnStaleBinaryStub}: each unreadable file is resolved by a
     * single factory (see {@link CommandLineStubLocationCache}), so it is named once anyway.
     *
     * @param what the binary that could not be read, as a file path or {@code jar!entry} pair
     * @param fallback what is used instead, e.g. {@code "text parsing"}
     * @param e the failure
     */
    private void noteCouldNotRead(String what, String fallback, IOException e) {
        atypeFactory
                .getChecker()
                .message(
                        Diagnostic.Kind.NOTE,
                        "Could not read "
                                + what
                                + ", falling back to "
                                + fallback
                                + ". Error: "
                                + e.getMessage());
    }

    /**
     * Issues a NOTE that an annotation file's own content could not be read, so it is skipped
     * entirely. Reports the same message the text-only path in {@link #parseAnnotationFiles} does.
     *
     * @param resource the resource that could not be read
     */
    private void noteCouldNotReadResource(AnnotationFileResource resource) {
        atypeFactory
                .getChecker()
                .message(
                        Diagnostic.Kind.NOTE,
                        "Could not read annotation resource: " + resource.getDescription());
    }

    /**
     * Returns true if {@code file}'s first four bytes are {@link BinaryStubBundle#MAGIC}. A
     * bundle's magic sits at the start of its raw bytes -- the container itself is not
     * gzip-compressed, unlike a per-file binary stub, whose raw bytes start with a GZIP header --
     * so this distinguishes the two, in either direction, without parsing either. Their names can
     * collide; see {@code BinaryStubWriter#BUNDLE_SUFFIX}.
     *
     * @param file the file to check
     * @return true if {@code file} looks like a binary stub bundle
     */
    private static boolean looksLikeBundle(File file) {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(file.toPath()))) {
            return in.readInt() == BinaryStubBundle.MAGIC;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Returns {@code file}'s {@code file:} URL, or {@code null} if it cannot be converted (which
     * does not happen in practice: {@link File#toURI} always returns an absolute URI).
     *
     * @param file a file
     * @return {@code file}'s URL, or {@code null}
     */
    private static @Nullable URL fileToURL(File file) {
        try {
            return file.toURI().toURL();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /**
     * Returns {@code entry}'s {@code jar:} URL within {@code jarFile}, or {@code null} if it cannot
     * be constructed, which does not happen in practice; see {@link #fileToURL}.
     *
     * @param jarFile a JAR file
     * @param entry an entry within {@code jarFile}
     * @return {@code entry}'s URL, or {@code null}
     */
    private static @Nullable URL jarEntryToURL(JarFile jarFile, JarEntry entry) {
        URL fileURL = fileToURL(new File(jarFile.getName()));
        if (fileURL == null) {
            return null;
        }
        try {
            // fileURL is already validly percent-encoded; only the entry name -- which can contain
            // characters like a space that are illegal in a URI -- needs encoding here. Not the
            // URI(scheme, schemeSpecificPart, fragment) constructor, which quotes the *whole*
            // scheme-specific part, re-quoting fileURL's own valid "%" escapes into "%25..." and
            // corrupting the file path.
            return new URI("jar:" + fileURL + "!/" + encodeJarEntryPath(entry.getName())).toURL();
        } catch (URISyntaxException | MalformedURLException e) {
            return null;
        }
    }

    /**
     * Percent-encodes each {@code '/'}-separated segment of a JAR entry's name for use in a URI,
     * leaving {@code '/'} itself as a literal path separator.
     *
     * @param entryName a JAR entry's name
     * @return {@code entryName}, percent-encoded segment by segment
     */
    private static String encodeJarEntryPath(String entryName) {
        String[] segments = entryName.split("/", -1);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                result.append('/');
            }
            try {
                // application/x-www-form-urlencoded encodes a space as "+", not "%20"; a URI
                // path needs the latter.
                @SuppressWarnings("JdkObsolete")
                String encoded =
                        URLEncoder.encode(segments[i], StandardCharsets.UTF_8.name())
                                .replace("+", "%20");
                result.append(encoded);
            } catch (UnsupportedEncodingException e) {
                throw new BugInCF("UTF-8 is not supported. Your VM is borked.", e);
            }
        }
        return result.toString();
    }

    /**
     * Per-compilation cache of everything {@link #parseCommandLineStubLocation} computes for one
     * top-level {@code -Astubs} location: its bundle (if any), the resources found under it, its
     * root, and each file's resolved binary-or-text decision. Keyed by the location's resolved
     * absolute path in {@link #getCommandLineStubLocationCache}, so two {@code -Astubs} entries
     * that overlap each get their own entry. Populated once, by whichever sub-checker factory
     * reaches a given location first; every later factory reuses it.
     *
     * <p>Holds only javac-independent state (bytes, parsed {@link BinaryStubData}, {@link File}s)
     * -- never an {@code AnnotationMirror} or other object tied to a specific factory's {@code
     * Elements}/qualifier hierarchy, which {@link #applyBinaryStub} still produces once per
     * factory.
     */
    private static class CommandLineStubLocationCache {
        /** The location's bundle, or {@code null} if it is a single file or has none. */
        final @Nullable BinaryStubBundle bundle;

        /** Every resource found under the location (the recursive walk result). */
        final List<AnnotationFileResource> resources;

        /**
         * The directory {@link #bundle} was looked up beside, or (if the location is a single file)
         * that file's own parent directory; used to compute each resource's path relative to the
         * location.
         */
        final File root;

        /**
         * Each resource's resolved binary-or-text decision, keyed by its file's absolute path or,
         * for a resource inside a {@code .jar}, by {@code jarPath + "!" + entryName}. Populated
         * lazily; a resource with no binary candidate at all is never added, since deciding that
         * costs only a map lookup and a {@code File#isFile}.
         */
        final Map<String, FileBinaryDecision> decisions = new HashMap<>();

        /**
         * Constructs a cache entry for one top-level {@code -Astubs} location.
         *
         * @param bundle the location's bundle, or {@code null}
         * @param resources every resource found under the location
         * @param root the directory {@code bundle} was looked up beside, or the location file's own
         *     parent directory
         */
        CommandLineStubLocationCache(
                @Nullable BinaryStubBundle bundle,
                List<AnnotationFileResource> resources,
                File root) {
            this.bundle = bundle;
            this.resources = resources;
            this.root = root;
        }
    }

    /**
     * One {@code -Astubs} file's resolved binary-or-text decision, cached so that only the first
     * sub-checker factory to ask about a given file reads it and verifies its freshness.
     */
    private static class FileBinaryDecision {
        /**
         * The file's raw content, read once regardless of how many factories ask about it, and
         * {@code null} once {@link #data} is non-null: the bytes were needed only to verify
         * freshness, and this cache is reachable from the compilation context for the whole
         * compilation, not just one call.
         */
        final byte @Nullable [] sourceBytes;

        /**
         * The file's binary stub data, or {@code null} if no candidate turned out to be fresh (a
         * warning has already been issued in that case; see {@link #commandLineBinaryStub}), in
         * which case {@link #sourceBytes} is the content to text-parse from.
         */
        final @Nullable BinaryStubData data;

        /**
         * Constructs a decision.
         *
         * @param sourceBytes the file's raw content
         * @param data the file's binary stub data, or {@code null} to text-parse from {@code
         *     sourceBytes} instead
         */
        FileBinaryDecision(byte[] sourceBytes, @Nullable BinaryStubData data) {
            this.sourceBytes = data == null ? sourceBytes : null;
            this.data = data;
        }
    }

    /**
     * Retrieves the per-compilation {@code -Astubs} binary-stub cache from the compilation context,
     * creating and storing an empty one on the first call. See {@link
     * CommandLineStubLocationCache}.
     *
     * @return the cache, keyed by a top-level {@code -Astubs} location's resolved absolute path
     */
    private Map<String, CommandLineStubLocationCache> getCommandLineStubLocationCache() {
        com.sun.tools.javac.util.Context context =
                ((com.sun.tools.javac.processing.JavacProcessingEnvironment)
                                atypeFactory.getProcessingEnv())
                        .getContext();
        Map<String, CommandLineStubLocationCache> cache = context.get(COMMAND_LINE_STUB_CACHE_KEY);
        if (cache == null) {
            cache = new HashMap<>();
            context.put(COMMAND_LINE_STUB_CACHE_KEY, cache);
        }
        return cache;
    }

    /**
     * Parses one {@code -Astubs} location -- a single {@code .astub} file, a {@code .jar} file, or
     * (recursively) a directory of either -- preferring pre-parsed binary forms over text parsing
     * wherever a fresh one is available. Only called when {@link #useBinaryForCommandLineStubs} is
     * true.
     *
     * <p>For a directory, looks first for a whole-directory bundle beside {@code location} (see
     * {@link #binaryStubBundleFor}; there is no bundle equivalent for a {@code .jar}), then falls
     * back, file by file, to a per-file {@code .astub.bin.gz} sibling, and finally to text parsing.
     * Warns once, for the whole location, if some but not all of its files ended up read from a
     * binary form -- an incomplete binary stub setup -- but never merely because no binary form
     * exists at all, which is the ordinary case.
     *
     * @param location the resolved file, jar, or directory a {@code -Astubs} entry names
     * @param description the original, unresolved {@code -Astubs} entry, for diagnostics
     */
    private void parseCommandLineStubLocation(File location, String description) {
        // Absolute for two reasons. Path#relativize below requires both paths to be absolute or
        // both relative, and a bare relative filename (e.g. "Foo.astub") would have a null parent.
        // And this is the cache key: every sub-checker factory's -Astubs entries resolve
        // identically (it is one compilation-wide option), naming the same entry for all of them.
        File absLocation = location.getAbsoluteFile();
        Map<String, CommandLineStubLocationCache> cacheMap = getCommandLineStubLocationCache();
        CommandLineStubLocationCache locationCache = cacheMap.get(absLocation.getPath());
        if (locationCache == null) {
            boolean isDirectory = absLocation.isDirectory();
            BinaryStubBundle bundle = isDirectory ? binaryStubBundleFor(absLocation) : null;
            // getParentFile() is null only for a filesystem root, which absLocation -- an absolute
            // path to a real file or directory being processed -- cannot be. This class carries no
            // @AnnotatedFor("nullness"), so the assertion is what documents that invariant.
            File root = isDirectory ? absLocation : absLocation.getParentFile();
            assert root != null
                    : "@AssumeAssertion(nullness): absLocation is not a filesystem root";
            List<AnnotationFileResource> resources =
                    AnnotationFileUtil.allAnnotationFiles(
                            absLocation, AnnotationFileType.COMMAND_LINE_STUB);
            locationCache = new CommandLineStubLocationCache(bundle, resources, root);
            cacheMap.put(absLocation.getPath(), locationCache);
        }

        boolean anyBinary = false;
        boolean anyTextFallback = false;
        for (AnnotationFileResource resource : locationCache.resources) {
            if (parseCommandLineStubResource(resource, locationCache)) {
                anyBinary = true;
            } else {
                anyTextFallback = true;
            }
        }
        if (anyBinary && anyTextFallback) {
            warnTextParsingCommandLineStub(description);
        }
    }

    /**
     * Parses one resource found under a binary-eligible {@code -Astubs} location: applies its
     * pre-parsed binary form if a fresh one is available, otherwise text-parses it. Called once per
     * sub-checker factory, but reads and verifies each file at most once, via {@code
     * locationCache}.
     *
     * @param resource the resource to process: a {@link FileAnnotationFileResource} (a plain file
     *     on disk) or a {@link JarEntryAnnotationFileResource} (an entry inside a {@code .jar}
     *     passed to, or found under a directory passed to, {@code -Astubs}) -- {@link
     *     AnnotationFileResource} has exactly these two implementations
     * @param locationCache the enclosing {@code -Astubs} location's cache, shared across every
     *     sub-checker factory
     * @return true if {@code resource} was applied from a binary form; false if it was text-parsed
     */
    private boolean parseCommandLineStubResource(
            AnnotationFileResource resource, CommandLineStubLocationCache locationCache) {
        if (resource instanceof FileAnnotationFileResource) {
            return parseCommandLineStubFileResource(
                    (FileAnnotationFileResource) resource, locationCache);
        }
        if (resource instanceof JarEntryAnnotationFileResource) {
            return parseCommandLineStubJarResource(
                    (JarEntryAnnotationFileResource) resource, locationCache);
        }
        throw new BugInCF(
                "Unexpected AnnotationFileResource implementation: " + resource.getClass());
    }

    /**
     * The {@link FileAnnotationFileResource} case of {@link #parseCommandLineStubResource}: looks
     * for a per-file {@code .astub.bin.gz} sibling, or an entry in a whole-directory bundle, beside
     * the resource's file on disk.
     *
     * @param resource the resource to process
     * @param locationCache the enclosing {@code -Astubs} location's cache
     * @return true if {@code resource} was applied from a binary form; false if it was text-parsed
     */
    private boolean parseCommandLineStubFileResource(
            FileAnnotationFileResource resource, CommandLineStubLocationCache locationCache) {
        File astubFile = resource.getFile();
        String relativePath =
                locationCache
                        .root
                        .toPath()
                        .relativize(astubFile.toPath())
                        .toString()
                        .replace(File.separatorChar, '/');

        FileBinaryDecision decision = locationCache.decisions.get(astubFile.getPath());
        if (decision == null) {
            BinaryStubBundle bundle = locationCache.bundle;
            File sibling = binaryStubSibling(astubFile);
            if (sibling == null && (bundle == null || !bundle.contains(relativePath))) {
                // No binary form exists for this file at all -- the ordinary case -- so skip
                // straight to text parsing without reading the file into memory here:
                // AnnotationFileParser streams it instead. Not cached: the check itself is only a
                // hash-map lookup and/or a single File#isFile.
                parseCommandLineStubAsText(resource, null);
                return false;
            }
            byte[] sourceBytes;
            try {
                sourceBytes = Files.readAllBytes(astubFile.toPath());
            } catch (IOException e) {
                noteCouldNotReadResource(resource);
                // Not cached: a transient read failure (e.g. a concurrent edit) might not recur
                // for a later factory, and there is nothing expensive to save by remembering it.
                return false;
            }
            BinaryStubData data =
                    commandLineBinaryStub(astubFile, sourceBytes, bundle, relativePath, sibling);
            decision = new FileBinaryDecision(sourceBytes, data);
            locationCache.decisions.put(astubFile.getPath(), decision);
        }
        return applyDecision(decision, resource, fileToURL(astubFile));
    }

    /**
     * The {@link JarEntryAnnotationFileResource} case of {@link #parseCommandLineStubResource}:
     * looks for a per-entry {@code .astub.bin.gz} sibling entry inside the same {@code .jar}. There
     * is no bundle equivalent for a jar; see {@code BinaryStubFileGenerator}'s class documentation
     * for why one is not needed.
     *
     * @param resource the resource to process
     * @param locationCache the enclosing {@code -Astubs} location's cache
     * @return true if {@code resource} was applied from a binary form; false if it was text-parsed
     */
    @SuppressWarnings(
            "resourceleak:required.method.not.called" // `jarFile` is never closed here: it is the
    // same JarFile every other resource of this JAR was built from (see AnnotationFileUtil#
    // addAnnotationFilesToList's suppression for the same rationale under a different checker's
    // key), so closing it would invalidate every other JarEntryAnnotationFileResource sharing it,
    // including those a later sub-checker factory will process via CommandLineStubLocationCache.
    )
    private boolean parseCommandLineStubJarResource(
            JarEntryAnnotationFileResource resource, CommandLineStubLocationCache locationCache) {
        JarFile jarFile = resource.getJarFile();
        JarEntry astubEntry = resource.getEntry();
        String cacheKey = jarFile.getName() + "!" + astubEntry.getName();

        FileBinaryDecision decision = locationCache.decisions.get(cacheKey);
        if (decision == null) {
            JarEntry binEntry =
                    jarFile.getJarEntry(astubEntry.getName() + BinaryStubData.BIN_SUFFIX);
            if (binEntry == null || binEntry.isDirectory()) {
                // Absent, or (JarFile#getEntry falls back to name + "/") a directory entry that
                // coincidentally has this exact name -- not a binary form either way, so skip
                // straight to text parsing. Not cached, for the same reason as the file case.
                parseCommandLineStubAsText(resource, null);
                return false;
            }
            byte[] sourceBytes;
            try (InputStream in = jarFile.getInputStream(astubEntry)) {
                sourceBytes = BinaryStubFileGenerator.readAllBytes(in);
            } catch (IOException e) {
                noteCouldNotReadResource(resource);
                return false;
            }
            BinaryStubData data =
                    commandLineBinaryStubFromJarEntry(jarFile, binEntry, astubEntry, sourceBytes);
            decision = new FileBinaryDecision(sourceBytes, data);
            locationCache.decisions.put(cacheKey, decision);
        }
        return applyDecision(decision, resource, jarEntryToURL(jarFile, astubEntry));
    }

    /**
     * The shared tail of {@link #parseCommandLineStubFileResource} and {@link
     * #parseCommandLineStubJarResource}: applies a resolved decision's binary form, or falls back
     * to text-parsing its already-read source bytes.
     *
     * @param decision the resolved binary-or-text decision
     * @param resource the resource {@code decision} was resolved for
     * @param textResourceURL the URL of the corresponding {@code .astub} resource, used by {@code
     *     -AbinaryStubDiffCheck} if {@code decision.data} is applied; may be {@code null} if
     *     unknown
     * @return true if {@code decision.data} was applied; false if text-parsed instead
     */
    private boolean applyDecision(
            FileBinaryDecision decision,
            AnnotationFileResource resource,
            @Nullable URL textResourceURL) {
        if (decision.data != null) {
            commandLineBinaryStubDescription = resource.getDescription();
            try {
                applyBinaryStub(decision.data, textResourceURL, resource.getDescription());
            } finally {
                commandLineBinaryStubDescription = null;
            }
            return true;
        }
        parseCommandLineStubAsText(resource, decision.sourceBytes);
        return false;
    }

    /**
     * The description of the {@code -Astubs} file whose binary form is being applied, or null while
     * none is. Read by {@link #warnUnresolvedBinaryStubValue}.
     */
    private @Nullable String commandLineBinaryStubDescription = null;

    /**
     * Warns that the binary form of a {@code -Astubs} file has an annotation with a value that does
     * not resolve, so that the annotation is skipped -- as {@code AnnotationFileParser} warns when
     * it text-parses such a file. Does nothing for a built-in stub file or the annotated JDK, for
     * which the text parser does not warn either.
     *
     * @param annotationName the fully-qualified name of the skipped annotation
     * @param elementName the name of the annotation element whose value does not resolve
     */
    void warnUnresolvedBinaryStubValue(String annotationName, String elementName) {
        if (commandLineBinaryStubDescription == null) {
            return;
        }
        Diagnostic.Kind kind =
                atypeFactory.getChecker().getBooleanOption("stubWarnNote")
                        ? Diagnostic.Kind.NOTE
                        : Diagnostic.Kind.WARNING;
        atypeFactory
                .getProcessingEnv()
                .getMessager()
                .printMessage(
                        kind,
                        commandLineBinaryStubDescription
                                + ": for annotation @"
                                + annotationName
                                + ", could not add a value for "
                                + elementName
                                + ", so the annotation is skipped");
    }

    /**
     * Returns {@code astubFile}'s per-file {@code .astub.bin.gz} sibling, if it has one. Existence
     * only: whether that sibling is <em>fresh</em> is decided later, by {@link
     * #commandLineBinaryStub}, after {@code astubFile}'s content has been read and hashed.
     *
     * @param astubFile the source {@code .astub} file on disk
     * @return the sibling binary stub file beside {@code astubFile}, or {@code null} if there is
     *     none
     */
    private static @Nullable File binaryStubSibling(File astubFile) {
        File sibling = new File(astubFile.getPath() + BinaryStubData.BIN_SUFFIX);
        // A sibling that is actually a directory-level bundle, which can share this file's sibling
        // name (see BinaryStubWriter#BUNDLE_SUFFIX), is not a per-file binary and is not damage.
        // Report it as absent, as binaryStubBundleFor does for the reverse collision.
        return sibling.isFile() && !looksLikeBundle(sibling) ? sibling : null;
    }

    /**
     * Returns the binary stub data for {@code astubFile}, if a fresh one is available: an entry in
     * {@code bundle} if it has one for {@code relativePath}, otherwise a per-file {@code
     * astubFile.astub.bin.gz} sibling on disk. "Fresh" means its recorded source fingerprint
     * matches {@code sourceBytes} exactly (see {@link BinaryStubData#matchesSource}); mtimes are
     * never consulted, since a fresh checkout, an archive extraction, or a CI cache restore all
     * defeat mtime comparison silently, in the unsafe direction.
     *
     * @param astubFile the source {@code .astub} file on disk
     * @param sourceBytes {@code astubFile}'s current raw content, already read by the caller
     * @param bundle {@code astubFile}'s enclosing directory's bundle, or {@code null} if there is
     *     none
     * @param relativePath {@code astubFile}'s path, relative to the enclosing {@code -Astubs}
     *     location, with {@code '/'} as separator -- {@code bundle}'s key for this file
     * @param sibling {@code astubFile}'s per-file binary stub sibling, or {@code null} if it has
     *     none; already located by {@link #binaryStubSibling}
     * @return the binary stub data, or {@code null} if none is available or fresh (in the latter
     *     case, a warning has already been issued)
     */
    private @Nullable BinaryStubData commandLineBinaryStub(
            File astubFile,
            byte[] sourceBytes,
            @Nullable BinaryStubBundle bundle,
            String relativePath,
            @Nullable File sibling) {
        if (bundle != null) {
            try {
                BinaryStubData data = bundle.get(relativePath);
                if (data != null) {
                    // A stale bundle entry is warned about either way -- the bundle needs
                    // regenerating -- but a per-file sibling is still tried below, in case the
                    // user regenerated just this file without regenerating the bundle.
                    BinaryStubData fresh =
                            freshBinaryStub(
                                    data,
                                    sourceBytes,
                                    "bundle entry " + relativePath,
                                    astubFile.getPath());
                    if (fresh != null) {
                        return fresh;
                    }
                }
                // No entry for this file (e.g. it was added to the directory after the bundle was
                // generated), or a stale one: fall back to a per-file sibling, if any.
            } catch (IOException e) {
                noteCouldNotRead("binary stub for " + astubFile, "text parsing", e);
                return null;
            }
        }
        if (sibling == null) {
            return null;
        }
        try (InputStream in = Files.newInputStream(sibling.toPath())) {
            return freshBinaryStub(
                    BinaryStubData.read(in), sourceBytes, sibling.getPath(), astubFile.getPath());
        } catch (IOException e) {
            noteCouldNotRead(sibling.toString(), "text parsing", e);
            return null;
        }
    }

    /**
     * Returns the binary stub data from {@code binEntry}, a JAR entry beside {@code astubEntry}
     * named {@code astubEntry.getName() + BinaryStubData.BIN_SUFFIX}, if it is fresh. The JAR-entry
     * analogue of {@link #commandLineBinaryStub}'s per-file sibling case, with no bundle-collision
     * check to make, since there is no bundle format for a JAR.
     *
     * @param jarFile the JAR file {@code binEntry} and {@code astubEntry} both belong to
     * @param binEntry the candidate binary entry
     * @param astubEntry the source {@code .astub} entry {@code binEntry} is claimed to correspond
     *     to, used only for diagnostics
     * @param sourceBytes {@code astubEntry}'s current raw content
     * @return the entry's binary stub data, or {@code null} if it cannot be read or is stale (in
     *     the latter case, a warning has already been issued)
     */
    private @Nullable BinaryStubData commandLineBinaryStubFromJarEntry(
            JarFile jarFile, JarEntry binEntry, JarEntry astubEntry, byte[] sourceBytes) {
        try (InputStream in = jarFile.getInputStream(binEntry)) {
            return freshBinaryStub(
                    BinaryStubData.read(in),
                    sourceBytes,
                    jarFile.getName() + "!" + binEntry.getName(),
                    jarFile.getName() + "!" + astubEntry.getName());
        } catch (IOException e) {
            noteCouldNotRead(jarFile.getName() + "!" + binEntry.getName(), "text parsing", e);
            return null;
        }
    }

    /**
     * Returns {@code data} if it was generated from source bytes identical to {@code sourceBytes},
     * and otherwise {@code null}, having warned that the binary is stale. The one place a {@code
     * -Astubs} binary's freshness is decided, whichever of the three forms -- bundle entry,
     * per-file sibling, or JAR entry -- it came from.
     *
     * @param data the candidate binary stub data
     * @param sourceBytes the current raw content of the {@code .astub} file {@code data} is claimed
     *     to correspond to
     * @param binaryDescription description of the binary, for the staleness warning
     * @param astubDescription description of the source {@code .astub} file, for the staleness
     *     warning
     * @return {@code data} if it is fresh, otherwise {@code null}
     */
    private @Nullable BinaryStubData freshBinaryStub(
            BinaryStubData data,
            byte[] sourceBytes,
            String binaryDescription,
            String astubDescription) {
        if (data.matchesSource(sourceBytes)) {
            return data;
        }
        warnStaleBinaryStub(binaryDescription, astubDescription);
        return null;
    }

    /**
     * Text-parses one command-line stub resource.
     *
     * @param resource the resource to parse
     * @param sourceBytes {@code resource}'s content, if the caller already read it (to compute a
     *     source fingerprint) -- reused here so the file is not read from disk a second time; if
     *     {@code null}, the content is read via {@code resource.getInputStream()}
     */
    @SuppressWarnings(
            "resourceleak:required.method.not.called" // `annotationFileStream` is never closed, for
    // the same reason `parseAnnotationFiles` does not close the equivalent stream it builds: a
    // `JarEntryAnnotationFileResource`'s stream shares one `ZipFile` with every other entry of the
    // same jar, so closing it would invalidate them all, including those a later sub-checker
    // factory will process. When `sourceBytes` is non-null the stream is a `ByteArrayInputStream`,
    // for which not calling `close()` has no effect.
    )
    private void parseCommandLineStubAsText(
            AnnotationFileResource resource, byte @Nullable [] sourceBytes) {
        BufferedInputStream annotationFileStream;
        try {
            annotationFileStream =
                    new BufferedInputStream(
                            sourceBytes != null
                                    ? new ByteArrayInputStream(sourceBytes)
                                    : resource.getInputStream());
        } catch (IOException e) {
            noteCouldNotReadResource(resource);
            return;
        }
        AnnotationFileParser.parseStubFile(
                resource.getDescription(),
                annotationFileStream,
                atypeFactory,
                atypeFactory.getProcessingEnv(),
                annotationFileAnnos,
                AnnotationFileType.COMMAND_LINE_STUB,
                this);
    }

    /**
     * Warns that a user-supplied {@code -Astubs} file's binary stub does not match the file's
     * current content, so the file is being text-parsed instead.
     *
     * @param binaryDescription description of the stale binary (a bundle entry path, or a sibling
     *     file's path), for the message
     * @param astubDescription description of the source {@code .astub} file; also the deduplication
     *     key, so this warning fires at most once per source file per compilation
     * @see #warnOnce
     */
    private void warnStaleBinaryStub(String binaryDescription, String astubDescription) {
        warnOnce(STALE_BINARY_STUB_KEY, astubDescription, astubDescription, binaryDescription);
    }

    /**
     * Warns that a {@code -Astubs} location has an incomplete binary stub setup: some, but not all,
     * of its {@code .astub} files were read from a pre-parsed binary form.
     *
     * @param description description of the {@code -Astubs} location; also the deduplication key
     * @see #warnOnce
     */
    private void warnTextParsingCommandLineStub(String description) {
        warnOnce(TEXT_PARSING_COMMAND_LINE_STUB_KEY, description, description);
    }

    /**
     * Applies every record of a built-in stub file's binary data into {@code target}: package and
     * module annotations, then every class record, with {@code @FromStubFile} marking.
     *
     * <p>Unlike the annotated JDK, built-in stub files are small and are parsed eagerly by the text
     * parser, so the binary form is also applied eagerly rather than per requested class.
     *
     * @param data the binary stub data of one built-in stub file
     * @param target the annotation container to apply into
     */
    void applyBinaryStubData(BinaryStubData data, AnnotationFileAnnotations target) {
        BinaryStubReader.applyPackageAndModuleRecords(
                data, atypeFactory, this, target, /* fromLazyJdk= */ false);
        AnnotationMirror fromStubFile = getFromStubFileAnno();
        for (Map.Entry<String, BinaryStubData.ClassRecord> entry : data.classes.entrySet()) {
            BinaryStubReader.applyClassTypeParamRecords(
                    entry.getValue(),
                    entry.getKey(),
                    atypeFactory,
                    this,
                    data,
                    target,
                    fromStubFile);
        }
        for (Map.Entry<String, BinaryStubData.ClassRecord> entry : data.classes.entrySet()) {
            BinaryStubReader.applyClassRecord(
                    entry.getValue(),
                    entry.getKey(),
                    atypeFactory,
                    this,
                    data,
                    target,
                    fromStubFile);
        }
    }

    /**
     * Parses the stub files in the following order:
     *
     * <ol>
     *   <li>{@code jdk.astub} in the same directory as the checker, if it exists and the {@code
     *       ignorejdkastub} option is not supplied;
     *   <li>{@code jdkN.astub} (where N is the current Java version or any higher value) in the
     *       same directory as the checker, if it exists and the {@code ignorejdkastub} option is
     *       not supplied;
     *   <li>If parsing the annotated JDK as stub files, all {@code package-info.java} files under
     *       the {@code jdk/} directory;
     *   <li>Stub files listed in a {@code @StubFiles} annotation on the checker; these files must
     *       be in same directory as the checker;
     *   <li>Stub files returned by {@link BaseTypeChecker#getExtraStubFiles} (treated like those
     *       listed in a {@code @StubFiles} annotation on the checker);
     *   <li>Stub files provided via the {@code -Astubs} compiler option.
     * </ol>
     *
     * <p>If a type is annotated with a qualifier from the same hierarchy in more than one stub
     * file, the qualifier in the last stub file is applied.
     *
     * <p>If using JDK 11, then the JDK stub files are only parsed if a type or declaration
     * annotation is requested from a class in that file.
     */
    // TODO: it's unclear for what Java versions a jdkN.astub is parsed.
    public void parseStubFiles() {
        assert parsingCount == 0;
        ++parsingCount;
        try {
            BaseTypeChecker checker = atypeFactory.getChecker();
            if (stubDebug) {
                System.out.printf(
                        "entered parseStubFiles() for %s, ignorejdkastub=%s%n",
                        atypeFactory.getClass().getSimpleName(), ignorejdkastub);
            }
            if (!ignorejdkastub) {
                // 1. Annotated JDK
                // This preps but does not parse the JDK files (except package-info.java files).
                // The JDK source code files will be parsed later, on demand.
                prepJdkStubs();

                // 2. jdk.astub
                // Only look in .jar files, and parse it right away.
                String[] jdkVersions = {"", annotatedJdkVersion};
                for (String jdkVersion : jdkVersions) {
                    String jdkVersionStub = "jdk" + jdkVersion + ".astub";
                    parseOneStubFile(this.getClass(), jdkVersionStub);
                    parseOneStubFile(checker.getClass(), jdkVersionStub);
                }
                // This needs to be special-cased for every jdkX.astub for which files exist. :-(
                // TODO: not clear what this is supposed to mean - if we are on Java 8, why parse
                // Java 11 stub files?
                // It would make more sense to parse this if we're e.g. on Java 12.
                if (annotatedJdkVersion.equals("8")) {
                    String jdk11Stub = "jdk11.astub";
                    parseOneStubFile(this.getClass(), jdk11Stub);
                    parseOneStubFile(checker.getClass(), jdk11Stub);
                }
            }

            // 3. Stub files declared on the checker, its superclasses, its parent/subcheckers,
            // or returned by getExtraStubFiles()
            parseAnnotationFiles(checker.getStubFiles(), AnnotationFileType.BUILTIN_STUB);

            // 5. Stub files provided via -Astubs command-line option
            String stubsOption = checker.getOption("stubs");
            if (stubsOption != null) {
                parseAnnotationFiles(
                        SystemUtil.PATH_SEPARATOR_SPLITTER.splitToList(stubsOption),
                        AnnotationFileType.COMMAND_LINE_STUB);
            }
        } finally {
            --parsingCount;
            assert parsingCount == 0;
            atypeFactory.clearParsePhaseCache();

            if (stubDebug) {
                System.out.printf(
                        "exited parseStubFiles() for %s%n",
                        atypeFactory.getClass().getSimpleName());
            }
        }
    }

    /**
     * Parse one .astub file.
     *
     * @param checkerClass the location of the resource in the checker.jar file
     * @param stubFileName the basename of the .astub file
     */
    private void parseOneStubFile(Class<?> checkerClass, String stubFileName) {
        BaseTypeChecker checker = atypeFactory.getChecker();
        ProcessingEnvironment processingEnv = atypeFactory.getProcessingEnv();
        URL binURL = checkerClass.getResource(stubFileName + BinaryStubData.BIN_SUFFIX);
        if (binURL != null
                && loadBuiltinBinaryStub(
                        binURL,
                        checkerClass.getResource(stubFileName),
                        checkerClass.getSimpleName() + "/" + stubFileName)) {
            return;
        }
        try (InputStream jdkVersionStubIn = checkerClass.getResourceAsStream(stubFileName)) {
            if (jdkVersionStubIn != null) {
                if (stubDebug) {
                    AnnotationFileParser.stubDebugStatic(
                            processingEnv,
                            "parseOneStubFile(%s, %s): jdkVersionStubIn = %s%n",
                            checkerClass.getSimpleName(),
                            stubFileName,
                            jdkVersionStubIn);
                }
                warnTextParsingBuiltinStub(checkerClass.getSimpleName() + "/" + stubFileName);
                AnnotationFileParser.parseStubFile(
                        checkerClass.getResource(stubFileName).toString(),
                        jdkVersionStubIn,
                        atypeFactory,
                        processingEnv,
                        annotationFileAnnos,
                        AnnotationFileType.BUILTIN_STUB,
                        this);
            }
        } catch (IOException e) {
            checker.message(
                    Diagnostic.Kind.NOTE,
                    "Could not read annotation resource from "
                            + checkerClass
                            + ": "
                            + stubFileName);
        }
    }

    /** Parses the ajava files passed through the -Aajava command-line option. */
    public void parseAjavaFiles() {
        assert parsingCount == 0;
        ++parsingCount;
        try {
            // TODO: Error if this is called more than once?
            SourceChecker checker = atypeFactory.getChecker();
            List<String> ajavaFiles = SystemUtil.splitPaths(checker.getOption("ajava"));

            parseAnnotationFiles(ajavaFiles, AnnotationFileType.AJAVA);
        } finally {
            --parsingCount;
            assert parsingCount == 0;
            atypeFactory.clearParsePhaseCache();
        }
    }

    /**
     * Parses the ajava file at {@code ajavaPath} assuming {@code root} represents the compilation
     * unit of that file. Uses {@code root} to get information from javac on specific elements of
     * {@code ajavaPath}, enabling storage of more detailed annotation information than with just
     * the ajava file.
     *
     * @param ajavaPath path to an ajava file
     * @param root javac tree for the compilation unit stored in {@code ajavaFile}
     */
    public void parseAjavaFileWithTree(String ajavaPath, CompilationUnitTree root) {
        assert parsingCount == 0;
        SourceChecker checker = atypeFactory.getChecker();
        ProcessingEnvironment processingEnv = atypeFactory.getProcessingEnv();
        ++parsingCount;
        try (InputStream in = Files.newInputStream(Paths.get(ajavaPath))) {
            if (stubDebug) {
                AnnotationFileParser.stubDebugStatic(
                        processingEnv,
                        "parseAjavaFileWithTree(%s, %s): checker = %s, in = %s%n",
                        ajavaPath,
                        System.identityHashCode(root),
                        checker.getClass().getSimpleName(),
                        in);
            }
            AnnotationFileParser.parseAjavaFile(
                    ajavaPath, in, root, atypeFactory, processingEnv, annotationFileAnnos, this);
        } catch (IOException e) {
            checker.message(Diagnostic.Kind.NOTE, "Could not read ajava file: " + ajavaPath);
        } finally {
            --parsingCount;
            assert parsingCount == 0;
            atypeFactory.clearParsePhaseCache();
        }
    }

    /**
     * Parses the files in {@code annotationFiles} of the given file type. This includes files
     * listed directly in {@code annotationFiles} and for each listed directory, also includes all
     * files located in that directory (recursively).
     *
     * @param annotationFiles list of files and directories to parse
     * @param fileType the file type of files to parse
     */
    @SuppressWarnings("builder:required.method.not.called" // `allFiles` may contain multiple
    // JarEntryAnnotationFileResource.  Each of those references a zip file entry resource, which
    // itself references a ZipFile resource -- the same ZipFile for multiple zip file entries.
    // Closing any one of the zip file entries will close the ZipFile, which invalidates the
    // other zipfile entries.  Therefore, this code does not close any of them.  This code may
    // leak resources.
    )
    private void parseAnnotationFiles(List<String> annotationFiles, AnnotationFileType fileType) {
        SourceChecker checker = atypeFactory.getChecker();
        ProcessingEnvironment processingEnv = atypeFactory.getProcessingEnv();
        if (stubDebug) {
            AnnotationFileParser.stubDebugStatic(
                    processingEnv, "AFET.parseAnnotationFiles(%s, %s)", annotationFiles, fileType);
        }
        // Computed once per call, not per entry below: the options it reads do not change during
        // a single parseAnnotationFiles call.
        boolean useBinaryForCommandLineStubs =
                fileType == AnnotationFileType.COMMAND_LINE_STUB && useBinaryForCommandLineStubs();
        for (String path : annotationFiles) {
            // Special case when running in jtreg.
            String base = System.getProperty("test.src");
            String fullPath = (base == null) ? path : base + "/" + path;

            File resolvedLocation = AnnotationFileUtil.resolveAnnotationFileLocation(fullPath);
            if (resolvedLocation != null && useBinaryForCommandLineStubs) {
                parseCommandLineStubLocation(resolvedLocation, path);
                continue;
            }

            List<AnnotationFileResource> allFiles =
                    resolvedLocation == null
                            ? null
                            : AnnotationFileUtil.allAnnotationFiles(resolvedLocation, fileType);
            if (allFiles != null) {
                for (AnnotationFileResource resource : allFiles) {
                    // See note with the SuppressWarnings on this method for why this is not a
                    // try-with-resources.
                    BufferedInputStream annotationFileStream;
                    try {
                        annotationFileStream = new BufferedInputStream(resource.getInputStream());
                    } catch (IOException e) {
                        checker.message(
                                Diagnostic.Kind.NOTE,
                                "Could not read annotation resource: " + resource.getDescription());
                        continue;
                    }
                    // We use parseStubFile here even for ajava files because at this stage
                    // ajava files are parsed as stub files. The extra annotation data in an
                    // ajava file is parsed when type-checking the ajava file's corresponding
                    // Java file.
                    AnnotationFileParser.parseStubFile(
                            resource.getDescription(),
                            annotationFileStream,
                            atypeFactory,
                            processingEnv,
                            annotationFileAnnos,
                            fileType == AnnotationFileType.AJAVA
                                    ? AnnotationFileType.AJAVA_AS_STUB
                                    : fileType,
                            this);
                }
            } else {
                // We didn't find the files.
                // If the file has a prefix of "checker.jar/" then look for the file in the top
                // level directory of the jar that contains the checker.
                if (path.startsWith("checker.jar/")) {
                    // Note the missing `/` here - this makes sure that `path` starts with `/`.
                    path = path.substring("checker.jar".length());
                }
                boolean issueWarning;
                Class<?> resourceClass = findResourceClass(checker, path);
                URL builtinBinURL =
                        fileType == AnnotationFileType.BUILTIN_STUB
                                ? resourceClass.getResource(path + BinaryStubData.BIN_SUFFIX)
                                : null;
                URL textResourceURL = resourceClass.getResource(path);
                if (textResourceURL == null && builtinBinURL == null) {
                    issueWarning = true;
                } else if (builtinBinURL != null
                        && loadBuiltinBinaryStub(builtinBinURL, textResourceURL, path)) {
                    // The binary stub was loaded successfully; no need to open the (possibly
                    // decompressing) text stream at all.
                    issueWarning = false;
                } else {
                    // Fall back to text parsing: only now does the text stream need to be opened.
                    try (InputStream in = resourceClass.getResourceAsStream(path)) {
                        if (in != null) {
                            if (fileType == AnnotationFileType.BUILTIN_STUB) {
                                // A stub file the checker itself ships is expected to have been
                                // pre-parsed into the binary format; a user-supplied one never is.
                                warnTextParsingBuiltinStub(path);
                            }
                            AnnotationFileParser.parseStubFile(
                                    path,
                                    in,
                                    atypeFactory,
                                    processingEnv,
                                    annotationFileAnnos,
                                    fileType,
                                    this);
                            issueWarning = false;
                        } else {
                            issueWarning = true;
                        }
                    } catch (IOException e) {
                        issueWarning = true;
                        checker.message(
                                Diagnostic.Kind.NOTE,
                                "Could not read annotation resource: " + path);
                    }
                }

                if (issueWarning) {
                    // Didn't find the file.  Possibly issue a warning.
                    SourceChecker currentChecker = checker;
                    boolean findByParentCheckers = false;
                    while (currentChecker != null) {
                        // See whether the stub file is mis-placed and issue a helpful warning.
                        URL topLevelResource = currentChecker.getClass().getResource("/" + path);
                        if (topLevelResource != null) {
                            currentChecker.message(
                                    Diagnostic.Kind.WARNING,
                                    path
                                            + " should be in the same directory as "
                                            + currentChecker.getClass().getSimpleName()
                                            + ".class, but is at the top level of a jar file: "
                                            + topLevelResource);
                            findByParentCheckers = true;
                            break;
                        } else {
                            currentChecker = currentChecker.getParentChecker();
                        }
                    }
                    // If there exists one parent checker that can find this file, don't report
                    // a warning.
                    if (!findByParentCheckers) {
                        File parentPath = new File(path).getParentFile();
                        String parentPathDescription =
                                (parentPath == null
                                        ? "current directory"
                                        : "directory " + parentPath.getAbsolutePath());
                        String msg =
                                checker.getClass().getSimpleName()
                                        + " did not find annotation file or directory "
                                        + path
                                        + " on classpath or within "
                                        + parentPathDescription
                                        + (fullPath.equals(path) ? "" : (" or at " + fullPath));
                        StringJoiner sj = new StringJoiner(System.lineSeparator() + "  ");
                        sj.add(msg);
                        /*
                          sj.add("Classpath:");
                          for (URI uri : new ClassGraph().getClasspathURIs()) {
                              sj.add(uri.toString());
                          }
                        */
                        checker.message(Diagnostic.Kind.WARNING, sj.toString());
                    }
                }
            }
        }
    }

    /**
     * Finds a class in the checker hierarchy (current checker, parent checkers, or subcheckers)
     * that can locate the given stub file resource.
     *
     * @param checker the source checker
     * @param path the resource path
     * @return the class that can locate the resource, or {@code checker.getClass()} if not found
     */
    private Class<?> findResourceClass(SourceChecker checker, String path) {
        for (Class<?> clazz : checker.getClassHierarchy()) {
            if (clazz.getResource(path) != null
                    || clazz.getResource(path + BinaryStubData.BIN_SUFFIX) != null) {
                return clazz;
            }
        }
        for (SourceChecker parent = checker.getParentChecker();
                parent != null;
                parent = parent.getParentChecker()) {
            for (Class<?> clazz : parent.getClassHierarchy()) {
                if (clazz.getResource(path) != null
                        || clazz.getResource(path + BinaryStubData.BIN_SUFFIX) != null) {
                    return clazz;
                }
            }
        }
        for (SourceChecker sub : checker.getSubcheckers()) {
            for (Class<?> clazz : sub.getClassHierarchy()) {
                if (clazz.getResource(path) != null
                        || clazz.getResource(path + BinaryStubData.BIN_SUFFIX) != null) {
                    return clazz;
                }
            }
        }
        return checker.getClass();
    }

    /**
     * Returns the annotated type for {@code e} containing only annotations explicitly written in an
     * annotation file. Returns {@code null} if {@code e} does not appear in an annotation file.
     *
     * @param e an Element whose type is returned
     * @return an AnnotatedTypeMirror for {@code e} containing only annotations explicitly written
     *     in the annotation file and in the element. Returns {@code null} if {@code element} does
     *     not appear in an annotation file.
     */
    public @Nullable AnnotatedTypeMirror getAnnotatedTypeMirror(Element e) {
        maybeParseEnclosingJdkClass(e);
        AnnotatedTypeMirror type = annotationFileAnnos.atypes.get(e);
        return type == null ? null : type.deepCopy();
    }

    /**
     * Returns the set of declaration annotations for {@code e} containing only annotations
     * explicitly written in an annotation file or the empty set if {@code e} does not appear in an
     * annotation file.
     *
     * @param elt element for which annotations are returned
     * @return an AnnotatedTypeMirror for {@code e} containing only annotations explicitly written
     *     in the annotation file and in the element. {@code null} is returned if {@code element}
     *     does not appear in an annotation file.
     */
    public @Nullable AnnotationMirrorSet getDeclAnnotations(Element elt) {
        if (stubDebug) {
            if (isParsing()) {
                System.out.printf(
                        "AFET.getDeclAnnotations(%s [%s]): isParsing() => true, returning emptySet.%n",
                        elt, elt.getClass());
            } else {
                System.out.printf(
                        "AFET.getDeclAnnotations(%s [%s]): isParsing() => false, proceeding.%n",
                        elt, elt.getClass());
            }
        }

        maybeParseEnclosingJdkClass(elt);
        String eltName = ElementUtils.getQualifiedName(elt);
        AnnotationMirrorSet stored = annotationFileAnnos.declAnnos.get(eltName);
        if (stored != null) {
            return stored;
        }
        // Handle annotations on record declarations.
        boolean canTransferAnnotationsToSameName;
        Element enclosingType; // Do nothing unless this element is a record.
        switch (elt.getKind()) {
            case METHOD:
                // Annotations transfer to zero-arg accessor methods of same name:
                canTransferAnnotationsToSameName =
                        ((ExecutableElement) elt).getParameters().isEmpty();
                enclosingType = elt.getEnclosingElement();
                break;
            case FIELD:
                // Annotations transfer to fields of same name:
                canTransferAnnotationsToSameName = true;
                enclosingType = elt.getEnclosingElement();
                break;
            case PARAMETER:
                // Annotations transfer to compact canonical constructor parameter of same name:
                canTransferAnnotationsToSameName =
                        ElementUtils.isCompactCanonicalRecordConstructor(elt.getEnclosingElement())
                                && elt.getEnclosingElement().getKind() == ElementKind.CONSTRUCTOR;
                enclosingType = elt.getEnclosingElement().getEnclosingElement();
                break;
            default:
                canTransferAnnotationsToSameName = false;
                enclosingType = null;
                break;
        }

        if (canTransferAnnotationsToSameName && ElementUtils.isRecordElement(enclosingType)) {
            AnnotationFileParser.RecordStub recordStub =
                    annotationFileAnnos.records.get(ElementUtils.getQualifiedName(enclosingType));
            if (recordStub != null) {
                RecordComponentStub recordComponentStub =
                        recordStub.componentsByName.get(elt.getSimpleName().toString());
                if (recordComponentStub != null) {
                    return recordComponentStub.getAnnotationsForTarget(
                            elt.getKind(), annotationFileAnnos.declAnnos);
                }
            }
        }
        return AnnotationMirrorSet.emptySet();
    }

    /**
     * Adds annotations from stub files for the corresponding record components (if the given
     * constructor/method is the canonical constructor or a record accessor). Such transfer is
     * automatically done by javac usually, but not from stubs.
     *
     * @param types a Types instance used for checking type equivalence
     * @param elt a member. This method does nothing if it's not a method or constructor.
     * @param memberType the type corresponding to the element elt; side-effected by this method
     */
    public void injectRecordComponentType(
            Types types, Element elt, AnnotatedExecutableType memberType) {
        if (isParsing()) {
            throw new BugInCF("parsing while calling injectRecordComponentType");
        }

        if (elt.getKind() == ElementKind.METHOD) {
            if (((ExecutableElement) elt).getParameters().isEmpty()) {
                String recordName = ElementUtils.getQualifiedName(elt.getEnclosingElement());
                AnnotationFileParser.RecordStub recordComponentType =
                        annotationFileAnnos.records.get(recordName);
                if (recordComponentType != null) {
                    // If the record component has an annotation in the stub, the component
                    // annotation replaces any from the same hierarchy on the accessor method,
                    // unless there is an accessor in the stubs file (which may or may not have an
                    // annotation in the same hierarchy; the user may want to specify the annotation
                    // or deliberately not annotate the accessor).
                    // We thus only replace the method annotation with the component annotation
                    // if there is no accessor in the stubs file:
                    RecordComponentStub recordComponentStub =
                            recordComponentType.componentsByName.get(
                                    elt.getSimpleName().toString());
                    if (recordComponentStub != null && !recordComponentStub.hasAccessorInStubs()) {
                        AnnotatedTypeMirror compType =
                                annotationFileAnnos.atypes.get(recordComponentStub.elt);
                        if (compType != null) {
                            memberType
                                    .getReturnType()
                                    .replaceAnnotations(compType.getAnnotations());
                        }
                    }
                }
            }
        } else if (elt.getKind() == ElementKind.CONSTRUCTOR) {
            if (AnnotationFileUtil.isCanonicalConstructor((ExecutableElement) elt, types)) {
                TypeElement enclosing = (TypeElement) elt.getEnclosingElement();
                AnnotationFileParser.RecordStub recordComponentType =
                        annotationFileAnnos.records.get(ElementUtils.getQualifiedName(enclosing));
                if (recordComponentType != null) {
                    List<AnnotatedTypeMirror> componentsInCanonicalConstructor =
                            recordComponentType.getComponentsInCanonicalConstructor(
                                    annotationFileAnnos.atypes);
                    if (componentsInCanonicalConstructor != null) {
                        for (int i = 0; i < componentsInCanonicalConstructor.size(); i++) {
                            memberType
                                    .getParameterTypes()
                                    .get(i)
                                    .replaceAnnotations(
                                            componentsInCanonicalConstructor
                                                    .get(i)
                                                    .getAnnotations());
                        }
                    }
                }
            }
        }
    }

    /**
     * Returns the method type of the most specific fake override for the given element, when used
     * as a member of the given type.
     *
     * @param elt element for which annotations are returned
     * @param receiverType the type of the class that contains member (or a subtype of it)
     * @return the most specific AnnotatedTypeMirror for {@code elt} that is a fake override, or
     *     null if there are no fake overrides
     */
    public @Nullable AnnotatedExecutableType getFakeOverride(
            Element elt, AnnotatedTypeMirror receiverType) {
        if (isParsing()) {
            throw new BugInCF("parsing while calling getFakeOverride");
        }

        if (elt.getKind() != ElementKind.METHOD) {
            return null;
        }

        ExecutableElement method = (ExecutableElement) elt;

        // This is a list of pairs of (where defined, method type) for fake overrides.  The second
        // element of each pair is currently always an AnnotatedExecutableType.
        List<Pair<TypeMirror, AnnotatedTypeMirror>> candidates =
                annotationFileAnnos.fakeOverrides.get(method);

        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        TypeMirror receiverTypeMirror = receiverType.getUnderlyingType();

        // A list of fake receiver types.
        List<TypeMirror> applicableClasses = new ArrayList<>();
        List<TypeMirror> applicableInterfaces = new ArrayList<>();
        for (Pair<TypeMirror, AnnotatedTypeMirror> candidatePair : candidates) {
            TypeMirror fakeLocation = candidatePair.first;
            AnnotatedExecutableType candidate = (AnnotatedExecutableType) candidatePair.second;
            if (atypeFactory.types.isSameType(receiverTypeMirror, fakeLocation)) {
                return refreshFakeOverride(method, candidate);
            } else if (atypeFactory.types.isSubtype(receiverTypeMirror, fakeLocation)) {
                TypeElement fakeElement = TypesUtils.getTypeElement(fakeLocation);
                switch (fakeElement.getKind()) {
                    case CLASS:
                    case ENUM:
                        applicableClasses.add(fakeLocation);
                        break;
                    case INTERFACE:
                    case ANNOTATION_TYPE:
                        applicableInterfaces.add(fakeLocation);
                        break;
                    default:
                        throw new BugInCF(
                                "What type? %s %s %s",
                                fakeElement.getKind(), fakeElement.getClass(), fakeElement);
                }
            }
        }

        if (applicableClasses.isEmpty() && applicableInterfaces.isEmpty()) {
            return null;
        }
        TypeMirror fakeReceiverType =
                TypesUtils.mostSpecific(
                        !applicableClasses.isEmpty() ? applicableClasses : applicableInterfaces,
                        atypeFactory.getProcessingEnv());
        if (fakeReceiverType == null) {
            StringJoiner message = new StringJoiner(System.lineSeparator());
            message.add(
                    String.format(
                            "No most specific fake override found for %s with receiver %s."
                                    + " These fake overrides are applicable:",
                            elt, receiverTypeMirror));
            for (TypeMirror candidate : applicableClasses) {
                message.add("  class candidate: " + candidate);
            }
            for (TypeMirror candidate : applicableInterfaces) {
                message.add("  interface candidate: " + candidate);
            }
            throw new BugInCF(message.toString());
        }

        for (Pair<TypeMirror, AnnotatedTypeMirror> candidatePair : candidates) {
            TypeMirror candidateReceiverType = candidatePair.first;
            if (atypeFactory.types.isSameType(fakeReceiverType, candidateReceiverType)) {
                return refreshFakeOverride(method, (AnnotatedExecutableType) candidatePair.second);
            }
        }

        throw new BugInCF(
                "No match for %s in %s %s %s",
                fakeReceiverType, candidates, applicableClasses, applicableInterfaces);
    }

    /**
     * Returns a fresh {@code getAnnotatedType(overridden)} with {@code storedCandidate}'s
     * return-type annotations overlaid on top.
     *
     * <p>{@code storedCandidate} was computed once, during parsing (see {@code
     * AnnotationFileParser#processFakeOverride}, {@code BinaryStubReader#applyFakeOverride}), by
     * calling {@code getAnnotatedType(overridden)} and then unconditionally resetting the return
     * type's annotations to exactly what the fake-override declaration itself writes there -- which
     * is empty for a presence-only fake override; a fake override deliberately resets the return
     * type to the checker's default at that subtype rather than inheriting {@code overridden}'s,
     * even when it writes no explicit annotation (see the {@code NoExplicitAnnotations} test in
     * {@code checker/tests/stubparser-nullness}). That base call can run before {@code
     * overridden}'s own declaring class has been fully processed -- e.g., when the class is
     * declared later in the same stub file, or is a not-yet-loaded binary JDK class -- in which
     * case everything in {@code storedCandidate} other than the return type (parameter types,
     * receiver type, declaration annotations) may be stale. Recomputing the base type here is
     * always safe: {@link #getFakeOverride}, this method's only caller, runs only once parsing has
     * finished (see its {@code isParsing()} check), so {@code overridden}'s own type is guaranteed
     * complete by now. The return type is deliberately re-applied from {@code storedCandidate}
     * verbatim (clear-then-add, not merge) rather than left alone, to preserve that
     * reset-to-default behavior exactly -- structurally, at every position in the return type
     * (including type arguments, array component types, and wildcard/type-variable bounds), not
     * just the primary annotation: propagating only the primary annotation would silently drop an
     * explicit annotation on a fake override's return-type argument, e.g. {@code List<@Foo
     * String>}. {@link #returnTypeResetter} performs that structural clear-then-add. A plain
     * structural <em>replace</em> (only overwriting a position where {@code storedCandidate} has an
     * annotation, e.g. {@link org.checkerframework.framework.type.AnnotatedTypeReplacer}) is not
     * equivalent here and must not be used: {@code storedCandidate}'s return type is <em>not</em>
     * defaulted at parse time (see {@code AnnotationFileParser#annotate}'s {@code clearAnnotations}
     * call and this method's own Javadoc above -- a presence-only fake override's stored return
     * type is empty, not defaulted), so a position {@code storedCandidate} leaves bare must become
     * bare on {@code fresh} too, relying on the checker's normal defaulting once the type is read,
     * rather than keeping whatever {@code fresh} (i.e. {@code overridden}'s own declared type)
     * already had there.
     *
     * @param overridden the overridden method the fake override targets
     * @param storedCandidate the fake override's stored snapshot; only its return-type annotations
     *     are trusted
     * @return a fresh, non-stale fake override method type
     */
    private AnnotatedExecutableType refreshFakeOverride(
            ExecutableElement overridden, AnnotatedExecutableType storedCandidate) {
        AnnotatedExecutableType fresh = atypeFactory.getAnnotatedType(overridden);
        returnTypeResetter.visit(storedCandidate.getReturnType(), fresh.getReturnType());
        return fresh;
    }

    /**
     * Structurally resets every annotation position in the second ({@code to}) argument passed to
     * {@code visit(from, to)} to exactly what the first ({@code from}) argument has at the same
     * position: clearing {@code to}'s annotations there, then adding {@code from}'s. Unlike {@link
     * org.checkerframework.framework.type.AnnotatedTypeReplacer}, which leaves a position in {@code
     * to} unchanged wherever {@code from} has no annotation there, this always clears first, so a
     * position where {@code from} has nothing becomes bare on {@code to} too. Used by {@link
     * #refreshFakeOverride} to reset a fake override's return type to exactly what the fake
     * override declaration wrote, at every position, including positions the declaration left
     * unannotated (which must become bare, not retain {@code to}'s own prior annotation, so that
     * the checker's normal defaulting fills them in when the type is read).
     */
    private final DoubleAnnotatedTypeScanner<Void> returnTypeResetter =
            new DoubleAnnotatedTypeScanner<Void>() {
                @Override
                protected Void defaultAction(AnnotatedTypeMirror from, AnnotatedTypeMirror to) {
                    if (from != null && to != null) {
                        to.clearAnnotations();
                        to.addAnnotations(from.getAnnotations());
                    }
                    return null;
                }
            };

    //
    // End of public methods, private helper methods follow
    //

    /**
     * Parses the outermost enclosing class of {@code e} if it is in the annotated JDK and it has
     * not already been parsed.
     *
     * @param e element whose outermost enclosing class might be parsed, if it is in the JDK and has
     *     not already been parsed
     */
    private void maybeParseEnclosingJdkClass(Element e) {
        if (stubDebug) {
            System.out.printf(
                    "maybeParseEnclosingJdkClass(%s encloses %s), shouldParseJdk=%s%n",
                    getOutermostEnclosingClass(e), e, shouldParseJdk);
        }

        if (!shouldParseJdk
                || e.getKind() == ElementKind.PACKAGE
                || e.getKind() == ElementKind.MODULE) {
            return;
        }

        String className = getOutermostEnclosingClass(e);
        // `className` can be null if `e` is a package or module element.
        if (className == null || className.isEmpty()) {
            // TODO: maybe investigate other situations where the enclosing class is missing
            //            if (e.getKind() != ElementKind.PACKAGE && e.getKind() !=
            // ElementKind.MODULE) {
            //                atypeFactory.getChecker().reportWarning(e, "unexpected element " + e +
            // " of
            // kind " + e.getKind());
            //            }

            return;
        }

        if (processingClasses.contains(className)) {
            // TODO: some declaration annotations in the enclosing class may still
            //  be missing, we can revisit this part if it's causing issues
            return;
        }

        BinaryStubDataCache cache = getBinaryStubDataCache();
        if (cache != null) {
            // Only load binary JDK stubs from the stub-types AFET (stubTypes), not from the
            // ajava-types AFET (ajavaTypes). Loading from ajavaTypes would happen during
            // AnnotatedTypeFactory.fromElement() before user-supplied stub files are fully
            // parsed, causing the binary's annotations to override the user stubs.
            //
            // The text path below needs no such guard, and its absence there is not an
            // oversight: remainingJdkStubFiles and remainingJdkStubFilesJar are per-AFET fields,
            // populated only by prepJdkStubs, which runs only from parseStubFiles, which
            // AnnotatedTypeFactory calls only on stubTypes. For an ajava-types AFET both maps are
            // therefore always empty and everything below this block is already a no-op. The
            // binary cache is what changes that: it lives in the javac Context (see
            // BINARY_STUB_DATA_KEY), so every AFET of the compilation can see the JDK records the
            // moment stubTypes loads them, whether or not that AFET ever prepped the JDK itself.
            if (!isStubTypes) {
                return;
            }
            BinaryStubData.ClassRecord cr = cache.data.classes.get(className);
            if (cr != null) {
                // Bracket the whole outer-plus-inner application with `parsingCount`, mirroring
                // parseJdkStubFile/parseJdkJarEntry below. This call can be reentered: applying a
                // class record can call BinaryStubReader.applyFakeOverride, which calls
                // atypeFactory.getAnnotatedType on an overridden method, which can land back here
                // for a sibling (not-yet-applied) inner class. A counter (rather than a boolean)
                // is required so that the reentrant, still-in-progress outer call keeps
                // `isParsingAnnotationFile()` true, and only the outermost call clears the cache.
                // Without this bracket, `AnnotatedTypeFactory.fromElement`'s `elementCache.put`
                // and `cacheDeclAnnos.put` (both guarded only by `!isParsingAnnotationFile()`)
                // could freeze a type into those caches before its stub annotations are fully
                // applied.
                ++parsingCount;
                boolean appliedAny = false;
                try {
                    if (processedBinaryClasses.contains(className)) {
                        // Already processed via binary path; nothing more to do.
                        return;
                    }
                    // Also apply binary records for all inner classes in the same file.
                    // This mirrors the text parser's behavior of parsing the entire .java file at
                    // once (which includes all inner classes). Without this, inner-class
                    // annotations (e.g. @InternedDistinct on Symbol.Completer.NULL_COMPLETER) are
                    // missed. The type parameters of all of them come first; see
                    // BinaryStubReader.applyClassTypeParamRecords.
                    List<BinaryStubData.ClassRecord> innerCrs =
                            getInnerClassesFromBinary(className);
                    BinaryStubReader.applyClassTypeParamRecords(
                            cr,
                            className,
                            atypeFactory,
                            this,
                            cache.data,
                            annotationFileAnnos,
                            null);
                    for (BinaryStubData.ClassRecord innerCr : innerCrs) {
                        BinaryStubReader.applyClassTypeParamRecords(
                                innerCr,
                                cache.data.stringPool[innerCr.nameIndex],
                                atypeFactory,
                                this,
                                cache.data,
                                annotationFileAnnos,
                                null);
                    }
                    if (!applyBinaryClassRecord(className, cr, cache)) {
                        // Processed by a reentrant call while applying the type parameters.
                        return;
                    }
                    appliedAny = true;
                    for (BinaryStubData.ClassRecord innerCr : innerCrs) {
                        String innerName = cache.data.stringPool[innerCr.nameIndex];
                        applyBinaryClassRecord(innerName, innerCr, cache);
                    }
                    return;
                } finally {
                    --parsingCount;
                    // `parsePhasePrimaryDefaultsCache` (GenericAnnotatedTypeFactory ~2429) is
                    // populated only while isParsingAnnotationFile() is true, so bracketing this
                    // lazy application in `parsingCount` (above) makes this clear REQUIRED: without
                    // it, incomplete parse-phase defaults computed while this class's (or a
                    // reentrant sibling's) records were only partially applied would leak into
                    // checking. Only clear once the outermost call in a reentrant chain returns,
                    // and only if this call actually applied at least one record. The clear itself
                    // is cheap (a small IdentityHashMap).
                    if (parsingCount == 0 && appliedAny) {
                        atypeFactory.clearParsePhaseCache();
                    }
                }
            }
        }

        Path stubPath = remainingJdkStubFiles.remove(className);
        if (stubPath != null) {
            warnTextParsingJdkClass(className);
            parseJdkStubFile(stubPath);
        } else {
            String jarEntry = remainingJdkStubFilesJar.remove(className);
            if (jarEntry != null) {
                warnTextParsingJdkClass(className);
                parseJdkJarEntry(jarEntry);
            } else {
                if (stubDebug) {
                    System.out.printf("  not in remaining JDK stub files: %s%n", className);
                }
            }
        }
    }

    /**
     * Warns that {@code className} is being text-parsed from the annotated JDK's sources because
     * the loaded binary stub has no record for it. Reaching this with a binary stub loaded means
     * the binary and the JDK sources beside it disagree about which classes exist, which is a bug
     * in whatever generated the binary.
     *
     * <p>No warning is issued when no binary stub was loaded at all: {@link
     * #warnTextParsingAnnotatedJdk} has already said so once, and repeating it per class would bury
     * it. Nor when {@code -AparseAllJdkFiles} was given, which reaches neither of this method's
     * call sites (that option parses every JDK file eagerly in {@code prepJdkFrom*} without
     * populating {@code remainingJdkStubFiles}).
     *
     * @param className the fully-qualified name of the JDK class being text-parsed
     * @see #warnTextParsingAnnotatedJdk
     * @see #warnTextParsingBuiltinStub
     * @see #warnOnce
     */
    private void warnTextParsingJdkClass(String className) {
        if (getBinaryStubDataCache() == null) {
            // No binary stub was loaded at all. warnTextParsingAnnotatedJdk has already said so
            // once; repeating it for every JDK class the compilation touches would bury it.
            return;
        }
        warnOnce(TEXT_PARSING_JDK_CLASS_KEY, className, className, BinaryStubData.FILENAME);
    }

    /**
     * Issues the warning that {@code messageKey} names, unless the same warning was already issued
     * in this compilation. The shared implementation of the {@code warn...} methods below.
     *
     * <p>The warning is reported with a null source, because it is issued while the checker is
     * initializing, before any source file is processed: it has no source position, so there is no
     * declaration on which a {@code @SuppressWarnings} annotation could be written, and only {@code
     * -AsuppressWarnings} can suppress it.
     *
     * @param messageKey the message key, defined in {@code framework/source/messages.properties}
     * @param dedupKey distinguishes warnings that share a message key; the pair (messageKey,
     *     dedupKey) is issued at most once per compilation
     * @param args arguments to interpolate into the message
     * @see #warnTextParsingAnnotatedJdk
     * @see #warnTextParsingJdkClass
     * @see #warnTextParsingBuiltinStub
     * @see #warnTextParsingCommandLineStub
     * @see #warnStaleBinaryStub
     */
    private void warnOnce(@CompilerMessageKey String messageKey, String dedupKey, Object... args) {
        com.sun.tools.javac.util.Context context =
                ((com.sun.tools.javac.processing.JavacProcessingEnvironment)
                                atypeFactory.getProcessingEnv())
                        .getContext();
        Set<String> alreadyWarned = context.get(TEXT_PARSING_WARNINGS_KEY);
        if (alreadyWarned == null) {
            alreadyWarned = new HashSet<>();
            context.put(TEXT_PARSING_WARNINGS_KEY, alreadyWarned);
        }
        if (!alreadyWarned.add(messageKey + " " + dedupKey)) {
            // Already issued in this compilation, possibly by another of a compound checker's
            // sub-checker factories.
            return;
        }
        // Report through the checker the user requested, not through whichever of a compound
        // checker's sub-checkers happens to own this factory: a sub-checker may suppress its own
        // diagnostics because its parent re-reports them (InitializationFieldAccessSubchecker does
        // exactly that), and these warnings, which no one re-reports, would be swallowed if such a
        // sub-checker's factory were the one that reached warnOnce first.
        atypeFactory
                .getChecker()
                .getUltimateParentChecker()
                .reportWarning(/* source= */ null, messageKey, args);
    }

    /**
     * Applies a single binary class record for {@code className}, unless it was already applied by
     * an earlier call. Only does the processed-classes bookkeeping and the record application
     * itself; it does not manage any cache/parsing state (such as {@code parsingCount}), so a
     * caller that needs to bracket the outer-class-plus-inner-classes application in one such scope
     * (see the {@code parsingCount} coordination note on this file's binary-JDK loading) can still
     * do so around a sequence of calls to this method.
     *
     * @param className the fully-qualified name of the class to apply the record for
     * @param cr the binary class record to apply
     * @param cache the binary stub data cache {@code cr} was read from
     * @return true if the record was newly applied by this call, false if {@code className} had
     *     already been processed via the binary path (in which case this method does nothing)
     */
    private boolean applyBinaryClassRecord(
            String className, BinaryStubData.ClassRecord cr, BinaryStubDataCache cache) {
        // Use a separate set to track binary-processed classes, so we do not interfere with
        // processingClasses, which is managed by AnnotationFileParser and throws BugInCF if a
        // class is added twice.
        if (!processedBinaryClasses.add(className)) {
            return false;
        }
        remainingJdkStubFiles.remove(className);
        remainingJdkStubFilesJar.remove(className);
        BinaryStubReader.applyClassRecord(
                cr, className, atypeFactory, this, cache.data, annotationFileAnnos);
        return true;
    }

    /**
     * Returns the fully qualified name of the outermost enclosing class of {@code e} or {@code
     * null} if no such class exists for {@code e}, such as when {@code e} is a package or module
     * element.
     *
     * @param e an element whose outermost enclosing class to return
     * @return the canonical name of the outermost enclosing class of {@code e} or {@code null} if
     *     no class encloses {@code e}
     */
    private @Nullable @CanonicalNameOrEmpty String getOutermostEnclosingClass(Element e) {
        TypeElement enclosingClass = ElementUtils.enclosingTypeElement(e);
        if (enclosingClass == null) {
            return null;
        }
        while (true) {
            Element element = enclosingClass.getEnclosingElement();
            if (element == null || element.getKind() == ElementKind.PACKAGE) {
                break;
            }
            TypeElement t = ElementUtils.enclosingTypeElement(element);
            if (t == null) {
                break;
            }
            enclosingClass = t;
        }
        @CanonicalNameOrEmpty String result = ElementUtils.getQualifiedName(enclosingClass);
        return result;
    }

    /**
     * Parses the stub file in {@code path}.
     *
     * @param path path to file to parse
     */
    private void parseJdkStubFile(Path path) {
        ++parsingCount;
        try (InputStream jdkStub = Files.newInputStream(path)) {
            AnnotationFileParser.parseJdkFileAsStub(
                    path.toFile().getName(),
                    jdkStub,
                    atypeFactory,
                    atypeFactory.getProcessingEnv(),
                    annotationFileAnnos,
                    this);
        } catch (IOException e) {
            throw new BugInCF("cannot open the jdk stub file " + path, e);
        } finally {
            --parsingCount;
            if (parsingCount == 0) {
                atypeFactory.clearParsePhaseCache();
            }
        }
    }

    /**
     * Parses the stub file in the given jar entry.
     *
     * @param jarEntryName name of the jar entry to parse
     */
    private void parseJdkJarEntry(String jarEntryName) {
        if (stubDebug) {
            System.out.printf("entered parseJdkJarEntry(%s)%n", jarEntryName);
        }

        JarURLConnection connection = getJarURLConnectionToJdk();
        ++parsingCount;
        try (JarFile jarFile = connection.getJarFile()) {
            try (InputStream jdkStub = jarFile.getInputStream(jarFile.getJarEntry(jarEntryName))) {
                AnnotationFileParser.parseJdkFileAsStub(
                        jarEntryName,
                        jdkStub,
                        atypeFactory,
                        atypeFactory.getProcessingEnv(),
                        annotationFileAnnos,
                        this);
            } catch (IOException e) {
                throw new BugInCF("cannot open the jdk stub file " + jarEntryName, e);
            }
        } catch (IOException e) {
            throw new BugInCF("cannot open the Jar file " + connection.getEntryName(), e);
        } catch (BugInCF e) {
            throw new BugInCF("Exception while parsing " + jarEntryName + ": " + e.getMessage(), e);
        } finally {
            --parsingCount;
            if (parsingCount == 0) {
                atypeFactory.clearParsePhaseCache();
            }
        }

        if (stubDebug) {
            System.out.printf("exited parseJdkJarEntry(%s)%n", jarEntryName);
        }
    }

    /**
     * Returns the URL of the binary stub of the annotated JDK that is rooted at {@code
     * jdkResourceURL}, or null if that annotated JDK has no binary stub.
     *
     * <p>The binary is resolved <em>within</em> the jar (or directory) that supplied the annotated
     * JDK, rather than by a second classpath-wide {@code getResource} lookup. A downstream checker
     * may ship its own annotated JDK ahead of checker.jar on the classpath -- the JSpecify
     * reference checker does exactly that, packaging JSpecify's JDK as {@code annotated-jdk/src/}
     * in its own jar. A classpath-wide lookup for {@code "/annotated-jdk/annotated-jdk.bin.gz"}
     * would miss that checker's own JDK and find checker.jar's binary instead, which is a
     * serialization of <em>this</em> project's annotated JDK: its annotations would then be applied
     * on top of the other project's JDK sources.
     *
     * @param jdkResourceURL the URL of the annotated JDK's root directory or jar entry
     * @return the URL of that annotated JDK's binary stub, or null if it has none
     */
    private static @Nullable URL binaryStubURL(URL jdkResourceURL) {
        // Whether a directory URL ends with "/" depends on the class loader: CheckerMain's returns
        // "jar:file:/...!/annotated-jdk/", Gradle's test class loader
        // "jar:file:/...!/annotated-jdk".
        // Appending to the former without trimming yields a "//" that opens nothing, which would
        // silently text-parse the whole JDK.
        String base = jdkResourceURL.toExternalForm();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        URL binURL;
        try {
            binURL = new URI(base + "/" + BinaryStubData.FILENAME).toURL();
        } catch (URISyntaxException | MalformedURLException e) {
            return null;
        }
        // Probe this one URL, rather than asking the classloader whether the resource exists
        // anywhere on the classpath -- which is the question that must not be asked here.
        try {
            InputStream in = binURL.openStream();
            in.close();
            return binURL;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Warns that the annotated JDK will be text-parsed by JavaParser rather than read from its
     * binary stub, which is slow and is never intended: every annotated JDK is expected to ship a
     * binary stub, generated at build time.
     *
     * <p>The warning is not merely informational. A checker that ships its own annotated JDK gets
     * <em>no</em> annotated JDK annotations from this project's binary stub -- see {@link
     * #binaryStubURL} for why loading it would be wrong -- so this is the only signal that its
     * build is missing a step.
     *
     * <p>This warns that the annotated JDK as a whole has no usable binary stub. {@link
     * #warnTextParsingJdkClass} warns about a single JDK class that a loaded binary stub is
     * missing.
     *
     * @param reason why the binary stub could not be used, as a sentence fragment naming the JDK
     * @see #warnTextParsingJdkClass
     * @see #warnTextParsingBuiltinStub
     * @see #warnOnce
     */
    private void warnTextParsingAnnotatedJdk(String reason) {
        warnOnce(TEXT_PARSING_JDK_KEY, reason, reason, BinaryStubData.FILENAME);
    }

    /**
     * Warns that {@code stubDescription}, a stub file that a checker ships (rather than one a user
     * passed with {@code -Astubs}), will be text-parsed rather than read from its binary stub.
     *
     * <p>A checker's own stub files are expected to be pre-parsed into the binary format at build
     * time; see the {@code generateBinaryStubFiles} task in the top-level {@code build.gradle},
     * which does this for every {@code .astub} under a subproject's {@code src/main}. A
     * user-supplied stub file has no binary form and does not warn.
     *
     * <p>This is the stub-file counterpart of {@link #warnTextParsingAnnotatedJdk}, which warns
     * about the annotated JDK.
     *
     * @param stubDescription a description of the stub file, for diagnostics
     * @see #warnTextParsingAnnotatedJdk
     * @see #warnTextParsingJdkClass
     * @see #warnOnce
     */
    private void warnTextParsingBuiltinStub(String stubDescription) {
        warnOnce(TEXT_PARSING_STUB_KEY, stubDescription, stubDescription);
    }

    /**
     * Returns the root of the annotated JDK to use for the checker whose type factory is {@code
     * factoryClass}, or null if there is none.
     *
     * <p>If the jar (or directory) that {@code factoryClass} was loaded from contains an annotated
     * JDK, that one is used. Otherwise, if the jar (or directory) that {@code frameworkClass} was
     * loaded from contains one, that one is used. Otherwise this returns the first annotated JDK
     * that the class loader finds. {@link Class#getResource} alone is not enough: it searches the
     * whole processor path in order, and {@code CheckerMain} puts checker.jar ahead of the jars of
     * a downstream checker, so a checker that packages its own annotated JDK, such as the JSpecify
     * reference checker, would get checker.jar's instead. Conversely, the checkers of the {@code
     * checker} Maven artifact, whose jar has no annotated JDK, would get that of a downstream
     * checker earlier on the processor path instead of the one in {@code framework-all}.
     *
     * @param factoryClass the class of the checker's type factory
     * @param frameworkClass a class of the framework, whose jar contains its annotated JDK
     * @return the URL of the root directory of the annotated JDK, or null if there is none
     */
    static @Nullable URL findAnnotatedJdk(Class<?> factoryClass, Class<?> frameworkClass) {
        ClassLoader loader = factoryClass.getClassLoader();
        if (loader == null) {
            return factoryClass.getResource("/" + ANNOTATED_JDK_PATH);
        }
        String ownLocation = location(factoryClass);
        String frameworkLocation = location(frameworkClass);
        URL first = null;
        URL framework = null;
        try {
            Enumeration<URL> candidates = loader.getResources(ANNOTATED_JDK_PATH);
            while (candidates.hasMoreElements()) {
                URL candidate = candidates.nextElement();
                if (first == null) {
                    first = candidate;
                }
                String text = candidate.toExternalForm();
                if (isEntryOf(text, ownLocation)) {
                    return candidate;
                }
                if (framework == null && isEntryOf(text, frameworkLocation)) {
                    framework = candidate;
                }
            }
        } catch (IOException e) {
            throw new BugInCF("cannot search for the annotated JDK of " + factoryClass, e);
        }
        return framework != null ? framework : first;
    }

    /**
     * Returns the location of the jar or directory that {@code clazz} was loaded from, or null if
     * it is unknown.
     *
     * @param clazz a class
     * @return the location of the jar or directory of {@code clazz}, or null
     */
    private static @Nullable String location(Class<?> clazz) {
        CodeSource codeSource = clazz.getProtectionDomain().getCodeSource();
        if (codeSource == null || codeSource.getLocation() == null) {
            return null;
        }
        return codeSource.getLocation().toExternalForm();
    }

    /**
     * Returns true if the resource URL {@code text} is an entry of the jar or directory at {@code
     * location}.
     *
     * @param text the URL of a resource, as a string
     * @param location the location of a jar or directory, or null
     * @return true if {@code text} is an entry of {@code location}
     */
    private static boolean isEntryOf(String text, @Nullable String location) {
        // A jar's location is "file:/x.jar" and its entries are "jar:file:/x.jar!/...";
        // a directory's location "file:/x/" is a prefix of its entries.  Only a location
        // that ends with "/" is a directory, so that "file:/x.jar" does not match
        // "file:/x.jar2/...".
        return location != null
                && (text.startsWith("jar:" + location + "!/")
                        || (location.endsWith("/") && text.startsWith(location)));
    }

    /**
     * Returns a JarURLConnection to "/jdk*".
     *
     * @return a JarURLConnection to "/annotated-jdk"
     */
    private JarURLConnection getJarURLConnectionToJdk() {
        URL resourceURL =
                findAnnotatedJdk(atypeFactory.getClass(), AnnotationFileElementTypes.class);
        JarURLConnection connection;
        try {
            connection = (JarURLConnection) resourceURL.openConnection();

            // disable caching / connection sharing of the low level URLConnection to the Jarfile
            connection.setDefaultUseCaches(false);
            connection.setUseCaches(false);

            connection.connect();
        } catch (IOException e) {
            throw new BugInCF(
                    "cannot open a connection to the Jar file " + resourceURL.getFile(), e);
        }
        return connection;
    }

    /**
     * Returns true if the annotated JDK rooted at {@code jdkResourceURL} contains its source files.
     * A released jar of the Checker Framework contains only the binary stub file of the annotated
     * JDK.
     *
     * @param jdkResourceURL the URL of the annotated JDK's root directory or jar entry
     * @return true if the annotated JDK contains its source files
     */
    private boolean annotatedJdkHasSources(URL jdkResourceURL) {
        if (jdkResourceURL.getProtocol().contentEquals("jar")) {
            String prefix = ANNOTATED_JDK_PATH + "/src/";
            try (JarFile jarFile = getJarURLConnectionToJdk().getJarFile()) {
                return jarFile.stream()
                        .anyMatch(entry ->
                                entry.getName().startsWith(prefix)
                                        && entry.getName().endsWith(".java"));
            } catch (IOException e) {
                throw new BugInCF("cannot read the annotated JDK in " + jdkResourceURL, e);
            }
        }
        if (jdkResourceURL.getProtocol().contentEquals("file")) {
            try {
                return Files.isDirectory(Paths.get(jdkResourceURL.toURI()).resolve("src"));
            } catch (URISyntaxException e) {
                throw new BugInCF("cannot read the annotated JDK in " + jdkResourceURL, e);
            }
        }
        return false;
    }

    /**
     * Walk through the JDK directory and create a mapping, {@link #remainingJdkStubFiles}, from
     * file name to the class contained within it. Also, parses all {@code package-info.java} files.
     */
    private void prepJdkStubs() {
        if (!shouldParseJdk) {
            return;
        }
        try {
            prepJdkStubsImpl();
        } finally {
            // This method runs exactly once for this factory (see #binaryStubCacheChecked), so
            // regardless of which branch below returned or threw, this is the last chance to
            // observe a binary stub load; memoize a still-null cachedBinaryStubDataCache as
            // permanently absent.
            binaryStubCacheChecked = true;
        }
    }

    /**
     * Does the actual work of {@link #prepJdkStubs()}; split out so that {@link #prepJdkStubs()}
     * can bracket every exit path (normal return or exception) with the {@link
     * #binaryStubCacheChecked} bookkeeping in one {@code finally} block.
     */
    private void prepJdkStubsImpl() {
        URL resourceURL =
                findAnnotatedJdk(atypeFactory.getClass(), AnnotationFileElementTypes.class);
        URL binURL = resourceURL == null ? null : binaryStubURL(resourceURL);
        // -AparseAllJdk means "parse every JDK source file". Reading the binary stub file as well
        // would apply the same annotations a second time -- the text is parsed eagerly below, and
        // the binary would then be applied on top of it, class by class -- so the option would
        // silently be more expensive than the default rather than a way to run without the binary.
        // Skip it, which makes -AparseAllJdk the supported way to exercise the text path.
        //
        // -AbinaryStubDiffCheck is the exception: it compares what the binary and the text produce,
        // so it needs both. Passing the two options together is meaningful and stays supported.
        //
        // -AmergeStubsWithSource makes the text parser apply the annotations of the private
        // classes that the minimized annotated JDK keeps (AnnotationFileParser#skipNode), which
        // the binary stub file omits, so it uses the text path when the source files are there.
        // It matters only when checking the JDK's own source, which is the only code that can use
        // a private JDK class. A released jar contains only the binary stub file, which
        // -AmergeStubsWithSource then uses.
        SourceChecker checker = atypeFactory.getChecker();
        boolean binaryStubDiffCheck = checker.getBooleanOption("binaryStubDiffCheck");
        boolean mergeStubsWithSource = checker.getBooleanOption("mergeStubsWithSource");
        boolean hasSources = true;
        if (binURL != null && (parseAllJdkFiles || binaryStubDiffCheck || mergeStubsWithSource)) {
            hasSources = annotatedJdkHasSources(resourceURL);
            if (!hasSources && (parseAllJdkFiles || binaryStubDiffCheck)) {
                throw new UserError(
                        "%s needs the source files of the annotated JDK, but %s contains only its"
                                + " binary stub file. Use a Checker Framework built from source.",
                        parseAllJdkFiles ? "-AparseAllJdk" : "-AbinaryStubDiffCheck", resourceURL);
            }
        }
        boolean skipBinary =
                (parseAllJdkFiles && !binaryStubDiffCheck) || (mergeStubsWithSource && hasSources);
        if (skipBinary) {
            // No warning: this is a deliberate request for the text path, not a missing binary.
            binURL = null;
        }
        boolean binaryLoaded = false;
        if (binURL != null) {
            try {
                BinaryStubDataCache cache = getBinaryStubDataCache();
                if (cache == null) {
                    // The BinaryStubData contains no javac objects, so it is cached per JVM;
                    // only the BinaryStubDataCache wrapper is per-compilation.
                    cache = new BinaryStubDataCache(loadBinaryStubData(binURL));
                    setBinaryStubDataCache(cache);
                }
                binaryLoaded = true;
                // Apply package and module annotations eagerly, as they are global rather than
                // per-class.
                BinaryStubReader.applyPackageAndModuleRecords(
                        cache.data,
                        atypeFactory,
                        this,
                        annotationFileAnnos,
                        /* fromLazyJdk= */ true);
            } catch (IOException e) {
                warnTextParsingAnnotatedJdk(
                        "could not read " + binURL + " (" + e.getMessage() + ")");
            }
        } else if (resourceURL != null && !skipBinary) {
            warnTextParsingAnnotatedJdk(
                    "the annotated JDK in " + resourceURL + " has no " + BinaryStubData.FILENAME);
        }

        if (stubDebug) {
            System.out.printf(
                    "Loading JDK from class %s and url: %s%n",
                    atypeFactory.getClass(), resourceURL);
        }
        if (resourceURL == null) {
            if (permitMissingJdk) {
                return;
            }
            throw new BugInCF(
                    "JDK not found for type factory " + atypeFactory.getClass().getSimpleName());
        } else if (resourceURL.getProtocol().contentEquals("jar")) {
            prepJdkFromJar(binaryLoaded);
        } else if (resourceURL.getProtocol().contentEquals("file")) {
            prepJdkFromFile(resourceURL, binaryLoaded);
        } else {
            if (permitMissingJdk) {
                return;
            }
            throw new BugInCF(
                    "JDK not found in "
                            + resourceURL
                            + ". Unsupported protocol: "
                            + resourceURL.getProtocol());
        }

        if (binaryLoaded
                && isStubTypes
                && atypeFactory.getChecker().getBooleanOption("binaryStubDiffCheck")) {
            // Test-only mode: compare, for every class in the binary stub, the annotations the
            // binary path produces against the annotations the text parser produces, and report
            // any disagreement as an error. See BinaryStubDiffChecker.
            //
            // Runs once per factory (prepJdkStubs, and so this method, runs exactly once per
            // AnnotationFileElementTypes instance), not once per compilation: a compound checker
            // like Nullness has several sub-checker factories (e.g. NullnessNoInit, KeyFor), each
            // supporting a different, mostly-disjoint set of qualifiers. addAnnotation silently
            // drops an annotation a factory's own atypeFactory does not support -- on both the
            // text and binary sides equally -- so comparing under only one factory (formerly
            // gated by BinaryStubDataCache.diffCheckDone, "whichever factory gets here first")
            // made the check blind to every qualifier that factory does not support. If that
            // factory happens to be, say, KeyFor, which does not support @Nullable at all, the
            // entire annotated JDK's nullness annotations go uncompared on both sides -- exactly
            // how a dropped @Nullable on Class.getMethod's varargs array (a real bug, found only
            // by testing the checker directly, not by this comparison) went unreported.
            BinaryStubDataCache cache = getBinaryStubDataCache();
            if (cache != null) {
                invokeDiffChecker(
                        "run",
                        new Class<?>[] {
                            AnnotationFileElementTypes.class,
                            BinaryStubDataCache.class,
                            AnnotatedTypeFactory.class
                        },
                        new Object[] {this, cache, atypeFactory});
            }
        }
    }

    /**
     * Walk through the JDK directory and create a mapping, {@link #remainingJdkStubFiles}, from
     * file name to the class contained within it. Also, parses all {@code package-info.java} files.
     *
     * @param jdkDirectory the URL pointing to the JDK directory
     * @param binaryLoaded {@code true} if package and module annotations were successfully loaded
     *     from the binary stub file
     */
    private void prepJdkFromFile(URL jdkDirectory, boolean binaryLoaded) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        // The directory walk is shareable across the factories of a compilation when the binary
        // stub is loaded: no per-factory parsing (of package-info files) happens during the walk
        // then, so the walk's only output is the class-to-path map.
        boolean shareWalk = binaryLoaded && !parseAllJdkFiles && cache != null;
        if (shareWalk && cache.jdkStubPathsByClass != null) {
            // Another factory in this compilation already walked the JDK directory.
            remainingJdkStubFiles.putAll(cache.jdkStubPathsByClass);
            if (cache.jdkPackageInfoPathsByPackage != null) {
                packageInfoPathsByPackage.putAll(cache.jdkPackageInfoPathsByPackage);
            }
            if (cache.jdkModuleInfoPathsByModule != null) {
                moduleInfoPathsByModule.putAll(cache.jdkModuleInfoPathsByModule);
            }
            if (stubDebug) {
                printRemainingJdkStubFilesDebug(jdkDirectory);
            }
            return;
        }

        Path root;
        try {
            root = Paths.get(jdkDirectory.toURI());
        } catch (URISyntaxException e) {
            throw new BugInCF("Cannot parse URL: " + jdkDirectory.toString(), e);
        }

        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> paths =
                    walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                            .collect(Collectors.toList());
            paths.sort(Path::compareTo);
            for (Path path : paths) {
                if (path.getFileName().toString().equals("package-info.java")) {
                    // Record the path for BinaryStubDiffChecker regardless of binaryLoaded: it
                    // needs to re-parse package-info.java for comparison even when production
                    // code does not (see packageInfoPathsByPackage's own documentation).
                    String fqPackageInfoName =
                            extractFqClassName(toSlashSeparated(root.relativize(path)));
                    if (fqPackageInfoName != null) {
                        String packageName =
                                fqPackageInfoName.substring(
                                        0, fqPackageInfoName.length() - ".package-info".length());
                        packageInfoPathsByPackage.put(packageName, path);
                    }
                    if (parseAllJdkFiles || !binaryLoaded) {
                        // When the binary stub is loaded, package annotations come from its
                        // package records instead.
                        parseJdkStubFile(path);
                    }
                    continue;
                }
                if (path.getFileName().toString().equals("module-info.java")) {
                    // Record the path for BinaryStubDiffChecker regardless of binaryLoaded, like
                    // package-info.java above.
                    String moduleName = extractModuleName(toSlashSeparated(root.relativize(path)));
                    if (moduleName != null) {
                        moduleInfoPathsByModule.put(moduleName, path);
                    }
                    if (parseAllJdkFiles || !binaryLoaded) {
                        // When the binary stub is loaded, module annotations come from its
                        // module records instead.
                        parseJdkStubFile(path);
                    }
                    continue;
                }
                if (parseAllJdkFiles) {
                    parseJdkStubFile(path);
                    continue;
                }
                String fqName = extractFqClassName(toSlashSeparated(root.relativize(path)));
                if (fqName != null) {
                    remainingJdkStubFiles.put(fqName, path);
                }
            }
            if (shareWalk) {
                cache.jdkStubPathsByClass = new HashMap<>(remainingJdkStubFiles);
                cache.jdkPackageInfoPathsByPackage = new HashMap<>(packageInfoPathsByPackage);
                cache.jdkModuleInfoPathsByModule = new HashMap<>(moduleInfoPathsByModule);
            }
            if (stubDebug) {
                printRemainingJdkStubFilesDebug(jdkDirectory);
            }
        } catch (IOException e) {
            throw new BugInCF("prepJdkFromFile(" + jdkDirectory + ")", e);
        }
    }

    /**
     * Helper method to parse JDK stub information from either a file path or a JAR entry.
     *
     * @param name the fully-qualified name of the item (e.g., class, package, or module)
     * @param pathsByItem a map from item name to its file path
     * @param jarEntriesByItem a map from item name to its JAR entry name
     * @param target the annotation container to parse into
     * @return true if a stub source for the item was found and parsed
     */
    private boolean parseJdkInfoInto(
            String name,
            Map<String, Path> pathsByItem,
            Map<String, String> jarEntriesByItem,
            AnnotationFileAnnotations target) {
        Path path = pathsByItem.get(name);
        if (path != null) {
            try (InputStream in = Files.newInputStream(path)) {
                parseJdkStreamInto(path.toFile().getName(), in, target);
            } catch (IOException e) {
                throw new BugInCF("cannot open the jdk stub file " + path, e);
            }
            return true;
        }
        String jarEntryName = jarEntriesByItem.get(name);
        if (jarEntryName != null) {
            JarURLConnection connection = getJarURLConnectionToJdk();
            try (JarFile jarFile = connection.getJarFile();
                    InputStream in = jarFile.getInputStream(jarFile.getJarEntry(jarEntryName))) {
                parseJdkStreamInto(jarEntryName, in, target);
            } catch (IOException e) {
                throw new BugInCF("cannot open the jdk stub file " + jarEntryName, e);
            }
            return true;
        }
        return false;
    }

    /**
     * Text-parses the {@code .java} stub file for {@code className} into {@code target}, for {@code
     * BinaryStubDiffChecker}'s comparison against the binary record. Reuses the index maps built by
     * the background JDK scan if available, falling back to synchronous scans on cache miss.
     * Crucially, on cache hit, it looks up the file in the cache's <em>clone </em> of the maps, not
     * the active {@link #remainingJdkStubFiles}: active scans delete entries from the map as they
     * go so that a file is not parsed redundantly. But they can trigger via ordinary lazy
     * resolution, including resolution triggered by the diff check's own comparisons of an
     * <em>earlier</em> class in the same run (e.g., a field or parameter whose type is {@code
     * java.lang.Class} resolves {@code Class} lazily, removing it from these maps before the outer
     * loop ever reaches {@code Class} as its own top-level entry). Looking it up in the cache's
     * snapshots instead means every class with a text stub source is compared exactly once,
     * regardless of what else has already been resolved.
     *
     * @param className fully-qualified name of an outermost class
     * @param target the annotation container to parse into
     * @return true if a stub source for the class was found and parsed
     */
    boolean parseJdkSourceInto(String className, AnnotationFileAnnotations target) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        return parseJdkInfoInto(
                className,
                cache != null && cache.jdkStubPathsByClass != null
                        ? cache.jdkStubPathsByClass
                        : remainingJdkStubFiles,
                cache != null && cache.jdkJarEntriesByClass != null
                        ? cache.jdkJarEntriesByClass
                        : remainingJdkStubFilesJar,
                target);
    }

    /**
     * Text-parses the {@code package-info.java} declaring {@code packageName} into {@code target},
     * for {@code BinaryStubDiffChecker}'s comparison against the binary {@link
     * BinaryStubData#packages} record. Reuses the index maps built by the background JDK scan if
     * available, falling back to synchronous scans on cache miss.
     *
     * @param packageName the fully-qualified package name
     * @param target the annotation container to parse into
     * @return true if a {@code package-info.java} for the package was found and parsed
     */
    boolean parseJdkPackageInfoInto(String packageName, AnnotationFileAnnotations target) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        return parseJdkInfoInto(
                packageName,
                cache != null && cache.jdkPackageInfoPathsByPackage != null
                        ? cache.jdkPackageInfoPathsByPackage
                        : packageInfoPathsByPackage,
                cache != null && cache.jdkPackageInfoJarEntriesByPackage != null
                        ? cache.jdkPackageInfoJarEntriesByPackage
                        : packageInfoJarEntriesByPackage,
                target);
    }

    /**
     * Text-parses the {@code module-info.java} declaring {@code moduleName} into {@code target},
     * for {@code BinaryStubDiffChecker}'s comparison against the binary {@link
     * BinaryStubData#modules} record. The module counterpart of {@link #parseJdkPackageInfoInto};
     * see its documentation.
     *
     * @param moduleName the fully-qualified module name
     * @param target the annotation container to parse into
     * @return true if a {@code module-info.java} for the module was found and parsed
     */
    boolean parseJdkModuleInfoInto(String moduleName, AnnotationFileAnnotations target) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        return parseJdkInfoInto(
                moduleName,
                cache != null && cache.jdkModuleInfoPathsByModule != null
                        ? cache.jdkModuleInfoPathsByModule
                        : moduleInfoPathsByModule,
                cache != null && cache.jdkModuleInfoJarEntriesByModule != null
                        ? cache.jdkModuleInfoJarEntriesByModule
                        : moduleInfoJarEntriesByModule,
                target);
    }

    /**
     * Text-parses one JDK stub source stream into {@code target}, with the usual parse-phase
     * bookkeeping ({@link #parsingCount}, parse-phase cache clearing).
     *
     * @param name the stub source's name, for diagnostics
     * @param in the stream to parse
     * @param target the annotation container to parse into
     */
    private void parseJdkStreamInto(String name, InputStream in, AnnotationFileAnnotations target) {
        ++parsingCount;
        try {
            AnnotationFileParser.parseJdkFileAsStub(
                    name, in, atypeFactory, atypeFactory.getProcessingEnv(), target, this);
        } finally {
            --parsingCount;
            if (parsingCount == 0) {
                atypeFactory.clearParsePhaseCache();
            }
        }
    }

    /**
     * Prints the contents of {@link #remainingJdkStubFiles} for debugging (option {@code
     * -AstubDebug}).
     *
     * @param jdkDirectory the URL the JDK stub files were found under
     */
    private void printRemainingJdkStubFilesDebug(URL jdkDirectory) {
        System.out.printf(
                "Contents of remainingJdkStubFiles for %s from %s:%n",
                atypeFactory.getClass().getSimpleName(), jdkDirectory);
        printSortedIndented(remainingJdkStubFiles.keySet());
        System.out.printf(
                "End of remainingJdkStubFiles for %s from %s.%n",
                atypeFactory.getClass().getSimpleName(), jdkDirectory);
    }

    /**
     * Prints the contents of {@link #remainingJdkStubFilesJar} for debugging (option {@code
     * -AstubDebug}). Used on the fast path of {@link #prepJdkFromJar} where the map was copied from
     * the shared per-compilation cache rather than enumerated from the jar.
     */
    private void printRemainingJdkStubFilesJarDebug() {
        String factoryClass = atypeFactory.getClass().getSimpleName();
        System.out.printf(
                "Contents of remainingJdkStubFilesJar for %s (from shared per-compilation"
                        + " cache):%n",
                factoryClass);
        printSortedIndented(remainingJdkStubFilesJar.keySet());
        System.out.printf("End of remainingJdkStubFilesJar for %s.%n", factoryClass);
    }

    /**
     * Walk through the JDK directory and create a mapping, {@link #remainingJdkStubFilesJar}, from
     * file name to the class contained within it. Also, parses all {@code package-info.java} files.
     *
     * @param binaryLoaded {@code true} if package and module annotations were successfully loaded
     *     from the binary stub file
     */
    private void prepJdkFromJar(boolean binaryLoaded) {
        BinaryStubDataCache cache = getBinaryStubDataCache();
        // The jar enumeration is shareable across the factories of a compilation when the binary
        // stub is loaded: no per-factory parsing (of package-info files) happens during the
        // enumeration then, so its only output is the class-to-jar-entry map.
        boolean shareScan = binaryLoaded && !parseAllJdkFiles && cache != null;
        if (shareScan && cache.jdkJarEntriesByClass != null) {
            // Another factory in this compilation already enumerated the jar.
            remainingJdkStubFilesJar.putAll(cache.jdkJarEntriesByClass);
            if (cache.jdkPackageInfoJarEntriesByPackage != null) {
                packageInfoJarEntriesByPackage.putAll(cache.jdkPackageInfoJarEntriesByPackage);
            }
            if (cache.jdkModuleInfoJarEntriesByModule != null) {
                moduleInfoJarEntriesByModule.putAll(cache.jdkModuleInfoJarEntriesByModule);
            }
            if (stubDebug) {
                printRemainingJdkStubFilesJarDebug();
            }
            return;
        }

        JarURLConnection connection = getJarURLConnectionToJdk();

        try (JarFile jarFile = connection.getJarFile()) {
            ArrayList<JarEntry> entries = CollectionsPlume.makeArrayList(jarFile.entries());
            entries.sort(Comparator.comparing(Object::toString));
            for (JarEntry jarEntry : entries) {
                // filter out directories and non-Java files
                if (jarEntry.isDirectory()) {
                    continue;
                }
                String jarEntryName = jarEntry.getName();
                if (!(jarEntryName.startsWith(ANNOTATED_JDK_PATH)
                        && jarEntryName.endsWith(".java"))) {
                    continue;
                }
                if (jarEntryName.endsWith("module-info.java")) {
                    // Record the jar entry for BinaryStubDiffChecker regardless of binaryLoaded,
                    // like package-info.java below.
                    String moduleName = extractModuleName(jarEntryName);
                    if (moduleName != null) {
                        moduleInfoJarEntriesByModule.put(moduleName, jarEntryName);
                    }
                    if (parseAllJdkFiles || !binaryLoaded) {
                        // When the binary stub is loaded, module annotations come from its
                        // module records instead.
                        parseJdkJarEntry(jarEntryName);
                    }
                    continue;
                }
                if (jarEntryName.endsWith("package-info.java")) {
                    // Record the jar entry for BinaryStubDiffChecker regardless of binaryLoaded:
                    // it needs to re-parse package-info.java for comparison even when production
                    // code does not (see packageInfoJarEntriesByPackage's own documentation).
                    String fqPackageInfoName = extractFqClassName(jarEntryName);
                    if (fqPackageInfoName != null) {
                        String packageName =
                                fqPackageInfoName.substring(
                                        0, fqPackageInfoName.length() - ".package-info".length());
                        packageInfoJarEntriesByPackage.put(packageName, jarEntryName);
                    }
                    if (parseAllJdkFiles || !binaryLoaded) {
                        // When the binary stub is loaded, package annotations come from its
                        // package records instead.
                        parseJdkJarEntry(jarEntryName);
                    }
                    continue;
                }
                if (parseAllJdkFiles) {
                    parseJdkJarEntry(jarEntryName);
                    continue;
                }
                String fqClassName = extractFqClassName(jarEntryName);
                if (fqClassName != null) {
                    remainingJdkStubFilesJar.put(fqClassName, jarEntryName);
                }
            }
            if (shareScan) {
                cache.jdkJarEntriesByClass = new HashMap<>(remainingJdkStubFilesJar);
                cache.jdkPackageInfoJarEntriesByPackage =
                        new HashMap<>(packageInfoJarEntriesByPackage);
                cache.jdkModuleInfoJarEntriesByModule = new HashMap<>(moduleInfoJarEntriesByModule);
            }
            if (stubDebug) {
                String factoryClass = atypeFactory.getClass().getSimpleName().toString();
                String jarFileURL = connection.getJarFileURL().toString();
                System.out.printf(
                        "Contents of remainingJdkStubFilesJar for %s from %s:%n",
                        factoryClass, jarFileURL);
                printSortedIndented(remainingJdkStubFilesJar.keySet());
                System.out.printf(
                        "End of remainingJdkStubFilesJar for %s from %s.%n",
                        factoryClass, jarFileURL);

                System.out.printf("Contents of %s:%n", jarFileURL);
                assert jarFileURL.startsWith("file:");
                ProcessBuilder pb =
                        new ProcessBuilder(
                                "/bin/sh",
                                "-c",
                                "jar tf '" + jarFileURL.substring(5) + "' | LC_ALL=C sort");
                pb.redirectOutput(Redirect.INHERIT);
                pb.redirectError(Redirect.INHERIT);
                // Process implements AutoCloseable in JDK 26, but we compile against older JDKs
                // where close() is not available.
                @SuppressWarnings({
                    "resourceleak:required.method.not.called",
                    "resourceleak:unneeded.suppression"
                })
                Process p = pb.start();
                try {
                    p.waitFor();
                } catch (InterruptedException e) {
                    // do nothing
                }
                System.out.flush();
                SystemPlume.sleep(1);
                System.out.printf("End of %s.%n", jarFileURL);
            }
        } catch (IOException e) {
            throw new BugInCF("Cannot open the jar file " + connection.getJarFileURL(), e);
        }
    }

    /**
     * This method is invoked each time before {@link AnnotationFileParser} processes a top-level
     * type.
     *
     * @param typeName the fully qualified name of the top-level type
     */
    void preProcessTopLevelType(String typeName) {
        boolean added = processingClasses.add(typeName);
        if (!added) {
            throw new BugInCF(
                    "Trying to process type " + typeName + " which is already being processed.");
        }
    }

    /**
     * This method is invoked each time after {@link AnnotationFileParser} processes a top-level
     * type.
     *
     * @param typeName the fully qualified name of the top-level type
     */
    void postProcessTopLevelType(String typeName) {
        boolean removed = processingClasses.remove(typeName);
        if (!removed) {
            throw new BugInCF("Cannot find the processing record for type " + typeName);
        }
    }

    /**
     * Converts a path to its {@code '/'}-separated textual form, which is what the annotated-JDK
     * jar entries already use and what {@link #extractFqClassName} and {@link #extractModuleName}
     * expect.
     *
     * @param path a path
     * @return the path, with {@code '/'} as the name separator
     */
    private static String toSlashSeparated(Path path) {
        return path.toString().replace(File.separatorChar, '/');
    }

    /**
     * Returns the fully-qualified name of the class, {@code package-info}, or {@code module-info}
     * declared by the given annotated-JDK source file, whose name is relative to the annotated-JDK
     * root ({@code "src/<module>/share/classes/java/lang/System.java"}) or, for a jar entry,
     * includes that root ({@code "annotated-jdk/src/..."}).
     *
     * @param path a {@code '/'}-separated jar entry name or relative file path
     * @return the fully-qualified name, or null if {@code path} does not follow the annotated JDK's
     *     directory layout
     */
    static @Nullable String extractFqClassName(String path) {
        if (!path.endsWith(".java")) {
            return null;
        }
        int index = path.indexOf(SHARE_CLASSES);
        if (index == -1) {
            return null;
        }
        index += SHARE_CLASSES.length();
        return path.substring(index, path.length() - ".java".length()).replace('/', '.');
    }

    /**
     * Returns the JDK module that the given annotated-JDK source file belongs to: the path segment
     * between {@code "src/"} and {@code "/share/classes/"}. The module is the directory segment
     * itself, not something derived from the file's own declaration text.
     *
     * @param path a {@code '/'}-separated jar entry name or relative file path
     * @return the module name, or null if {@code path} does not follow the annotated JDK's
     *     directory layout
     */
    static @Nullable String extractModuleName(String path) {
        int srcIndex;
        if (path.startsWith("src/")) {
            srcIndex = "src/".length();
        } else {
            int slashSrcIndex = path.indexOf("/src/");
            if (slashSrcIndex == -1) {
                return null;
            }
            srcIndex = slashSrcIndex + "/src/".length();
        }
        int shareIndex = path.indexOf(SHARE_CLASSES);
        if (shareIndex <= srcIndex) {
            return null;
        }
        return path.substring(srcIndex, shareIndex);
    }

    /**
     * Print the strings, in order, each on its own line, indented by two spaces.
     *
     * @param strings a collection of strings
     */
    private void printSortedIndented(Collection<String> strings) {
        List<String> stringList = new ArrayList<>(strings);
        stringList.sort(String::compareTo);
        for (String s : stringList) {
            System.out.printf("  %s%n", s);
        }
    }
}
