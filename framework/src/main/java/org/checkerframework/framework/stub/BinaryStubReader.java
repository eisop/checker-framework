package org.checkerframework.framework.stub;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.stub.AnnotationFileParser.AnnotationFileAnnotations;
import org.checkerframework.framework.stub.AnnotationFileParser.RecordComponentStub;
import org.checkerframework.framework.stub.AnnotationFileParser.RecordStub;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.ErrorTypeKindException;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.UserError;

import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/**
 * Applies annotation data from a {@link BinaryStubData.ClassRecord} to a checker's {@link
 * AnnotationFileAnnotations}. This translates the compact structural binary representation back
 * into {@link AnnotationMirror} and {@link AnnotatedTypeMirror} objects that the framework uses
 * during type-checking, matching the semantics of the text-based {@link AnnotationFileParser}. It
 * serves both the annotated JDK ({@code annotated-jdk.bin.gz}, applied lazily per requested class)
 * and the built-in checker stub files ({@code *.astub.bin.gz}, applied eagerly at checker
 * initialization with {@code @FromStubFile} marking).
 *
 * <p>Annotations that cannot be resolved (e.g. JDK-internal annotations like {@code @DefinedBy}
 * that are absent from the annotation-processor classpath) are silently skipped, matching the
 * behavior of the text-based {@link AnnotationFileParser}. Annotations that are not supported
 * qualifiers of the current checker are filtered out by {@link
 * AnnotatedTypeMirror#addAnnotation(AnnotationMirror)} when they are applied to a type.
 *
 * <p>User-supplied stub files take precedence: if an entry already exists in {@link
 * AnnotationFileAnnotations#atypes} it is not overwritten, and declaration annotations are merged
 * by annotation name rather than replaced.
 *
 * <p>A stub method that the enclosing class only inherits is applied as a fake override (see {@link
 * #applyFakeOverride}). Classes that are not present in the binary stub -- e.g. a file the writer
 * failed to serialize, or a user-supplied {@code -Astubs} file, which is always text-parsed -- fall
 * through to the text-based {@link AnnotationFileParser} path.
 *
 * <p>Semantic equivalence of this class and the text parser is enforced by {@code
 * BinaryStubDiffChecker} (option {@code -AbinaryStubDiffCheck}); run {@code
 * NullnessBinaryStubDiffTest} after changing either side.
 *
 * @see BinaryStubData
 * @see org.checkerframework.framework.stubifier.BinaryStubWriter
 */
public class BinaryStubReader {

    /**
     * The element kinds that an annotation's {@code @Target} meta-annotation permits it on, keyed
     * by the annotation's fully-qualified name; see {@link #filterApplicable}. An annotation type's
     * {@code @Target} never changes, and the values are only {@code ElementKind} enum constants
     * (nothing tied to a compilation), so this cache is shared for the life of the JVM.
     */
    private static final Map<String, Set<ElementKind>> targetCache = new ConcurrentHashMap<>();

    /** The empty type-annotation array, for presence-only method entries. */
    private static final BinaryStubData.TypeAnno[] NO_TYPE_ANNOS = new BinaryStubData.TypeAnno[0];

    /** Do not instantiate; all methods are static. */
    private BinaryStubReader() {}

    /**
     * Applies the package and module annotations from the binary stub data. Called eagerly when the
     * binary stub file is loaded, because package and module annotations are global rather than
     * per-class.
     *
     * <p>Declaration annotations are merged into {@code target.declAnnos} by annotation name; see
     * {@link #mergeDeclAnnos} for how {@code fromLazyJdk} controls which source wins a conflict.
     *
     * @param data the complete binary stub data, providing the string pool and annotation pool
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param target the annotation container to store the results in
     * @param fromLazyJdk true if {@code data} is the lazily-loaded annotated JDK (called from
     *     {@code prepJdkStubs}); false if it is an eagerly-applied built-in stub file (called from
     *     {@code applyBinaryStubData})
     */
    public static void applyPackageAndModuleRecords(
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            AnnotationFileAnnotations target,
            boolean fromLazyJdk) {
        for (Map.Entry<String, int[]> entry : data.packages.entrySet()) {
            applyPackageOrModuleRecord(
                    entry.getKey(),
                    entry.getValue(),
                    ElementKind.PACKAGE,
                    data,
                    atypeFactory,
                    elementTypes,
                    target,
                    fromLazyJdk);
        }
        for (Map.Entry<String, int[]> entry : data.modules.entrySet()) {
            applyPackageOrModuleRecord(
                    entry.getKey(),
                    entry.getValue(),
                    ElementKind.MODULE,
                    data,
                    atypeFactory,
                    elementTypes,
                    target,
                    fromLazyJdk);
        }
    }

    /**
     * Applies the declaration annotations of a single package or module record, honoring
     * {@code @AnnotatedFor} the same way {@link #applyClassRecord} does for classes.
     *
     * @param name the fully-qualified package or module name
     * @param annoPoolIndices indices into {@link BinaryStubData#annotationPool} for this record's
     *     declaration annotations
     * @param kind {@link ElementKind#PACKAGE} or {@link ElementKind#MODULE}
     * @param data the complete binary stub data, providing the string pool and annotation pool
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param target the annotation container to store the results in
     * @param fromLazyJdk true if this is the lazily-loaded annotated JDK; false if it is a built-in
     *     stub file
     */
    private static void applyPackageOrModuleRecord(
            String name,
            int[] annoPoolIndices,
            ElementKind kind,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            AnnotationFileAnnotations target,
            boolean fromLazyJdk) {
        AnnotationMirrorSet declAnnos =
                parseDeclAnnos(annoPoolIndices, null, data, atypeFactory, elementTypes);
        // @AnnotatedFor check: match AnnotationFileParser.isAnnotatedForThisChecker -- but only
        // for a built-in stub file (!fromLazyJdk), for the same reason applyClassRecord's
        // identical gate is scoped to fromStubFileAnno != null: isAnnotatedForThisChecker always
        // returns true, without even inspecting the annotation, when parsing the JDK.
        if (!fromLazyJdk && !isAnnotatedForThisChecker(declAnnos, atypeFactory)) {
            return;
        }
        AnnotationMirrorSet applicable = filterApplicable(declAnnos, kind);
        if (!applicable.isEmpty()) {
            mergeDeclAnnos(target, name, applicable, fromLazyJdk);
        }
    }

    /**
     * Returns whether {@code declAnnos} permits this checker to see the enclosing declaration's
     * stub annotations: true unless one of {@code declAnnos} is {@code @AnnotatedFor} and the
     * current checker is not among the checkers it lists. Matches {@code
     * AnnotationFileParser.isAnnotatedForThisChecker} for the non-JDK case (callers are responsible
     * for skipping this check entirely when parsing the JDK, since {@code
     * isAnnotatedForThisChecker} unconditionally returns true there).
     *
     * @param declAnnos the (unfiltered) declaration annotations parsed for the element
     * @param atypeFactory the factory used to evaluate {@code @AnnotatedFor}
     * @return false if {@code declAnnos} contains an {@code @AnnotatedFor} that excludes this
     *     checker; true otherwise
     */
    private static boolean isAnnotatedForThisChecker(
            AnnotationMirrorSet declAnnos, AnnotatedTypeFactory atypeFactory) {
        // @AnnotatedFor is @Repeatable, so declAnnos can hold more than one -- this parser reads
        // them from JavaParser source syntax rather than compiled bytecode, so they are never
        // collapsed into a single AnnotatedFor.List the way javac's own Element view would
        // collapse them. Applying (rather than the first entry alone) is what matches
        // AnnotationFileParser.isAnnotatedForThisChecker.
        boolean foundAnnotatedFor = false;
        for (AnnotationMirror am : declAnnos) {
            if (AnnotationUtils.annotationName(am)
                    == "org.checkerframework.framework.qual.AnnotatedFor") {
                foundAnnotatedFor = true;
                if (atypeFactory.doesAnnotatedForApplyToThisChecker(am)) {
                    return true;
                }
            }
        }
        return !foundAnnotatedFor;
    }

    /**
     * Returns true if the text parser skips the class of {@code cr} in a stub file (not the JDK)
     * because of {@code @AnnotatedFor}: the class's own {@code @AnnotatedFor}, or that of a class
     * that (directly or indirectly) encloses it, excludes this checker. {@code
     * AnnotationFileParser.processTypeDecl} returns before it reaches the members of such a class,
     * so the text parser never applies a nested class's annotations either; the binary form has a
     * separate record for the nested class, which must be skipped the same way.
     *
     * @param cr the class record
     * @param className the fully-qualified name of the class
     * @param data the complete binary stub data, providing the enclosing classes' records
     * @param atypeFactory the factory used to evaluate {@code @AnnotatedFor}
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @return true if an {@code @AnnotatedFor} on the class or an enclosing class excludes this
     *     checker
     */
    static boolean isExcludedByAnnotatedFor(
            BinaryStubData.ClassRecord cr,
            String className,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        if (!isAnnotatedForThisChecker(
                parseDeclAnnos(cr.declAnnos, className, data, atypeFactory, elementTypes),
                atypeFactory)) {
            return true;
        }
        if (cr.outerNameIndex == 0) {
            return false;
        }
        String outermost = data.stringPool[cr.outerNameIndex];
        // Record keys are canonical names, so each enclosing class's key is a prefix of this one.
        String name = className;
        while (!name.equals(outermost)) {
            int lastDot = name.lastIndexOf('.');
            if (lastDot == -1) {
                return false;
            }
            name = name.substring(0, lastDot);
            BinaryStubData.ClassRecord enclosing = data.classes.get(name);
            if (enclosing != null
                    && !isAnnotatedForThisChecker(
                            parseDeclAnnos(
                                    enclosing.declAnnos, name, data, atypeFactory, elementTypes),
                            atypeFactory)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the text parser skips the method or constructor of {@code mr} in a stub file
     * (not the JDK) because its own {@code @AnnotatedFor} excludes this checker, as {@code
     * AnnotationFileParser.processCallableDeclaration} does -- before marking it
     * {@code @FromStubFile}.
     *
     * @param mr the method record
     * @param className the fully-qualified name of the enclosing class
     * @param data the complete binary stub data
     * @param atypeFactory the factory used to evaluate {@code @AnnotatedFor}
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @return true if an {@code @AnnotatedFor} on the method excludes this checker
     */
    static boolean isExcludedByAnnotatedFor(
            BinaryStubData.MethodRecord mr,
            String className,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        return !isAnnotatedForThisChecker(
                parseDeclAnnos(mr.declAnnos, className, data, atypeFactory, elementTypes),
                atypeFactory);
    }

    /**
     * Stores the class's type parameter declarations from {@code cr} in {@code target}, unless
     * {@code target} already has them, as {@link #applyClassRecord} would. Callers apply this to
     * every class record of a stub file, or of an annotated JDK source file, before applying any
     * record in full, because a plain {@code ?} takes the bounds of its type variable's declaration
     * ({@link AnnotationFileParser#annotateUnannotatedUnboundedWildcard}), which can be in a class
     * whose record comes later, such as a nested class. The text parser processes a file in order,
     * so it gets the stub's bounds only for a declaration that precedes the {@code ?}.
     *
     * @param cr the class record from the binary stub data
     * @param className the fully-qualified name of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror for a stub file, or {@code null} for
     *     the annotated JDK
     */
    public static void applyClassTypeParamRecords(
            BinaryStubData.ClassRecord cr,
            String className,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        if (cr.typeParams.length == 0) {
            return;
        }
        @SuppressWarnings("signature:argument.type.incompatible") // see applyClassRecord
        TypeElement typeElt =
                atypeFactory.getProcessingEnv().getElementUtils().getTypeElement(className);
        if (typeElt == null
                || classRecordKind(typeElt.getKind()) != cr.kind
                || typeElt.getTypeParameters().size() != cr.typeParams.length) {
            return;
        }
        if (fromStubFileAnno == null) {
            boolean anyAnnotated = false;
            for (BinaryStubData.TypeParamRecord tp : cr.typeParams) {
                anyAnnotated |= typeParamRecordHasAnnos(tp);
            }
            if (!anyAnnotated) {
                return;
            }
        } else if (isExcludedByAnnotatedFor(cr, className, data, atypeFactory, elementTypes)) {
            return;
        }
        List<? extends TypeParameterElement> typeParamElts = typeElt.getTypeParameters();
        for (int i = 0; i < cr.typeParams.length; i++) {
            TypeParameterElement tpElt = typeParamElts.get(i);
            if (target.atypes.containsKey(tpElt)) {
                continue;
            }
            AnnotatedTypeMirror atm =
                    AnnotatedTypeMirror.createType(tpElt.asType(), atypeFactory, false);
            if (!(atm instanceof AnnotatedTypeVariable)) {
                continue;
            }
            applyTypeParamRecord(
                    cr.typeParams[i],
                    (AnnotatedTypeVariable) atm,
                    fromStubFileAnno == null ? null : tpElt,
                    className,
                    data,
                    atypeFactory,
                    elementTypes);
            target.atypes.put(tpElt, atm);
        }
    }

    /**
     * Applies the annotations from a {@link BinaryStubData.ClassRecord} to the given class and its
     * members. The annotations are converted to {@link AnnotationMirror}s and stored in {@code
     * target}, which is usually {@code elementTypes.annotationFileAnnos} but may be a scratch
     * container (see {@code BinaryStubDiffChecker}).
     *
     * @param cr the class record from the binary stub data
     * @param className the fully-qualified name of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data, providing the string pool and annotation pool
     * @param target the annotation container to store the results in
     */
    public static void applyClassRecord(
            BinaryStubData.ClassRecord cr,
            String className,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target) {
        applyClassRecord(cr, className, atypeFactory, elementTypes, data, target, null);
    }

    /**
     * Like {@link #applyClassRecord(BinaryStubData.ClassRecord, String, AnnotatedTypeFactory,
     * AnnotationFileElementTypes, BinaryStubData, AnnotationFileAnnotations)}, but additionally
     * marks every matched method and field element with the given {@code @FromStubFile} mirror.
     * Used for built-in checker stub files, whose elements the text parser marks (see {@code
     * AnnotationFileParser.markAsFromStubFile}); the annotated JDK is never marked.
     *
     * @param cr the class record from the binary stub data
     * @param className the fully-qualified name of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data, providing the string pool and annotation pool
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror to mark matched members with, or
     *     {@code null} to not mark (the annotated-JDK case)
     */
    public static void applyClassRecord(
            BinaryStubData.ClassRecord cr,
            String className,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        // Record application must run under parsingCount bracketing (see commit c0ba0bba4):
        // AnnotatedTypeFactory's elementCache/cacheDeclAnnos writes are suppressed only while
        // isParsingAnnotationFile() is true, so a caller that let this run outside the bracket
        // could freeze a type computed from a partially-applied class record into those caches
        // permanently.
        assert atypeFactory.isParsingAnnotationFile();

        @SuppressWarnings("signature:argument.type.incompatible") // className is read from the
        // binary stub's string pool, which BinaryStubWriter populates only with fully-qualified
        // names
        TypeElement typeElt =
                atypeFactory.getProcessingEnv().getElementUtils().getTypeElement(className);
        if (typeElt == null) {
            // The class does not exist in the JDK that is being compiled against, e.g. when
            // compiling with an older --release version. Nothing to annotate.
            return;
        }
        // Kind check: match AnnotationFileParser.processTypeDecl's own defensive handling of
        // exactly this drift (e.g. it warns and skips java.nio.ByteOrder, which became a real
        // enum in JDK 26 after being a plain class through JDK 25, when the annotated JDK's own
        // stub source still declares it as a class). The annotated JDK is meant to work across
        // JDK versions whose real API can differ in kind from a fixed stub source; a stub written
        // for one kind of declaration must not be blindly applied to a differently-kinded real
        // element; member-level records (fields, methods) would not line up either.
        if (classRecordKind(typeElt.getKind()) != cr.kind) {
            return;
        }

        // Whether a type is already stored for this class BEFORE any of this class record's own
        // processing runs -- e.g. because a user-supplied stub file (-Astubs) was parsed earlier
        // and already established Optional's type. Captured up front, since applyClassTypeParams
        // below may itself populate target.atypes[typeElt] once this method starts running;
        // testing containsKey() again afterwards would then always be true and could never detect
        // the JDK-vs-user-stub case this guards against. This is why the class's own type cannot
        // go through storeOrMerge, which every other site here uses: storeOrMerge decides against
        // the map as it stands when it is called.
        boolean typeAlreadyPresent = target.atypes.containsKey(typeElt);

        // Apply class declaration annotations, merged by name with any existing entry. Only
        // annotations whose @Target permits use on this kind of declaration are recorded as
        // declaration annotations; TYPE_USE-only annotations are applied to the class's type
        // below instead.
        AnnotationMirrorSet classDeclAnnos =
                parseDeclAnnos(cr.declAnnos, className, data, atypeFactory, elementTypes);
        // @AnnotatedFor check: match AnnotationFileParser.isAnnotatedForThisChecker — but only for
        // a built-in stub file (fromStubFileAnno != null). isAnnotatedForThisChecker always
        // returns true, without even inspecting the annotation, when parsing the JDK
        // (fileType == JDK_STUB, the fromStubFileAnno == null case here): "The JDK stubs have
        // purity annotations that should be read for all checkers." Applying this skip
        // unconditionally regressed hundreds of JDK classes carrying @AnnotatedFor for an
        // unrelated checker (e.g. @AnnotatedFor("interning")) to have no declaration annotations
        // at all under every other checker.
        if (fromStubFileAnno != null
                && isExcludedByAnnotatedFor(cr, className, data, atypeFactory, elementTypes)) {
            return;
        }
        if (!classDeclAnnos.isEmpty()) {
            AnnotationMirrorSet applicable = filterApplicable(classDeclAnnos, typeElt.getKind());
            if (!applicable.isEmpty()) {
                mergeDeclAnnos(
                        target,
                        ElementUtils.getQualifiedName(typeElt),
                        applicable,
                        fromStubFileAnno == null);
            }
        }

        // Apply class type-parameter annotations (e.g. <K extends @NonNull Object>). This also
        // stores the class's AnnotatedDeclaredType keyed by the TypeElement: fresh if
        // typeAlreadyPresent is false, merged onto the existing entry if fromStubFileAnno != null
        // (an earlier built-in stub file), or left untouched otherwise (the lazily-loaded JDK).
        // cr.typeParams.length > 0 only means the class is generic (e.g. "class Foo<T>"), not that
        // any type parameter is actually annotated -- checking typeParamRecordHasAnnos first avoids
        // building an AnnotatedDeclaredType (createType, below) for every generic class in the
        // source tree when none of its type parameters carry an annotation. If this is skipped, the
        // class-level-annotation code below still creates the stored type on demand (see its
        // "cr.typeParams was empty" comment, which also covers this case).
        // Every stub file but the annotated JDK stores the type even if no type parameter is
        // annotated, as the text parser does: a stored type replaces the class file's, so the
        // class file's annotations must not survive where the stub writes none. The annotated
        // JDK's class files carry no qualifiers.
        boolean applyTypeParams = fromStubFileAnno != null && cr.typeParams.length > 0;
        for (BinaryStubData.TypeParamRecord tp : cr.typeParams) {
            if (typeParamRecordHasAnnos(tp)) {
                applyTypeParams = true;
                break;
            }
        }
        if (applyTypeParams) {
            applyClassTypeParams(
                    cr,
                    className,
                    typeElt,
                    atypeFactory,
                    elementTypes,
                    data,
                    target,
                    fromStubFileAnno);
        }

        // Apply class-level annotations (e.g. @NonNull on "class Optional<T>", which forbids
        // @Nullable Optional -- see the class's own javadoc in the annotated JDK for why, and how
        // a user stub is meant to override it) to the AnnotatedDeclaredType stored in
        // atypes[typeElt], matching what the text parser does in processType via annotate(type,
        // decl.getAnnotations(), decl) followed by putMerge. putMerge's behavior when a type is
        // already stored depends on whether the *new* content is from the lazily-loaded JDK
        // (fromStubFileAnno == null) or an eagerly-applied built-in stub file: the JDK must never
        // replace an existing entry (it is always applied last, on demand, so anything already
        // present -- from a user-supplied -Astubs file or an earlier built-in stub -- takes
        // precedence); a built-in stub file, however, may replace an entry from an *earlier*
        // built-in stub file, matching parseStubFiles's documented "the qualifier in the last stub
        // file is applied" rule (e.g. nullness's junit-assertions.astub and a later @StubFiles
        // entry could both annotate the same inherited method). Annotations that are not supported
        // qualifiers of the current checker are filtered out by AnnotatedTypeMirror.addAnnotation,
        // which replaceAnnotation delegates to.
        if (!classDeclAnnos.isEmpty()) {
            if (!typeAlreadyPresent) {
                AnnotatedTypeMirror storedType = target.atypes.get(typeElt);
                if (storedType == null) {
                    // applyTypeParams was false, so applyClassTypeParams did not run; create
                    // one now.
                    storedType =
                            AnnotatedTypeMirror.createType(typeElt.asType(), atypeFactory, false);
                    target.atypes.put(typeElt, storedType);
                }
                for (AnnotationMirror am : classDeclAnnos) {
                    storedType.replaceAnnotation(am);
                }
            } else if (fromStubFileAnno != null) {
                // An entry already exists (e.g. from an earlier built-in stub file), and this
                // content is itself from a built-in stub file (not the lazily-loaded JDK): merge
                // onto a fresh type, exactly as AnnotationFileParser.putMerge does via
                // atypeFactory.replaceAnnotations(newType, existingType).
                AnnotatedTypeMirror freshType =
                        AnnotatedTypeMirror.createType(typeElt.asType(), atypeFactory, false);
                for (AnnotationMirror am : classDeclAnnos) {
                    freshType.replaceAnnotation(am);
                }
                atypeFactory.replaceAnnotations(freshType, target.atypes.get(typeElt));
            }
            // else: fromStubFileAnno == null (the lazily-loaded JDK) and an entry already exists
            // from an earlier source -- leave it untouched, matching putMerge's JDK_STUB case.
        }

        if (cr.fields.length > 0) {
            applyFieldRecords(
                    cr,
                    className,
                    typeElt,
                    atypeFactory,
                    elementTypes,
                    data,
                    target,
                    fromStubFileAnno);
        }

        if (cr.methods.length > 0 || cr.presenceOnlyMethodSigs.length > 0) {
            applyMethodRecords(
                    cr,
                    className,
                    typeElt,
                    atypeFactory,
                    elementTypes,
                    data,
                    target,
                    fromStubFileAnno);
        }

        if (cr.kind == BinaryStubData.ClassRecord.KIND_RECORD) {
            applyRecordComponents(
                    cr,
                    className,
                    typeElt,
                    atypeFactory,
                    elementTypes,
                    data,
                    target,
                    fromStubFileAnno);
        }
    }

    /**
     * Returns the {@code BinaryStubData.ClassRecord.KIND_*} constant corresponding to {@code kind},
     * for the {@code ENUM}, {@code ANNOTATION_TYPE}, {@code CLASS}, {@code INTERFACE}, and {@code
     * RECORD} kinds {@code BinaryStubWriter} writes a class record for, or {@code -1} for any other
     * {@code ElementKind}. The {@code -1} sentinel can never equal a real {@code ClassRecord.kind}
     * value, so it forces a mismatch and causes the record to be skipped. {@code
     * ElementKind.RECORD} itself is deliberately not referenced here by name, since it does not
     * exist before JDK 16 and this class must compile against older JDKs too.
     *
     * @param kind the real {@code TypeElement}'s kind
     * @return the corresponding {@code KIND_*} constant, or {@code -1} if none corresponds
     */
    static int classRecordKind(ElementKind kind) {
        switch (kind) {
            case ENUM:
                return BinaryStubData.ClassRecord.KIND_ENUM;
            case ANNOTATION_TYPE:
                return BinaryStubData.ClassRecord.KIND_ANNOTATION_TYPE;
            case CLASS:
            case INTERFACE:
                return BinaryStubData.ClassRecord.KIND_CLASS_OR_INTERFACE;
            default:
                // ElementKind.RECORD does not exist before JDK 16 so it cannot be named here;
                // test by name to stay compatible with older compiler versions.
                if (kind.name().equals("RECORD")) {
                    return BinaryStubData.ClassRecord.KIND_RECORD;
                }
                return -1;
        }
    }

    /**
     * Applies the component records of a record class to build a {@link
     * AnnotationFileParser.RecordStub} and store it in {@code target.records}. This mirrors what
     * {@link AnnotationFileParser} does inside {@code processTypeDecl} for a {@code
     * RecordDeclaration}: it creates a {@code RecordComponentStub} for each component carrying the
     * component's annotated type, declaration annotations, and the {@code hasAccessorInStubs} flag,
     * then stores a {@code RecordStub} keyed by the record's fully-qualified name.
     *
     * @param cr the class record with {@code kind == KIND_RECORD}
     * @param className the fully-qualified name of the record class
     * @param typeElt the element of the record class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror to mark matched components with, or
     *     {@code null} to not mark
     */
    private static void applyRecordComponents(
            BinaryStubData.ClassRecord cr,
            String className,
            TypeElement typeElt,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        // Build a name-to-element map for the record's components using the same FIELD elements
        // AnnotationFileParser.findFieldElement uses (ElementFilter.fieldsIn), not
        // TypeElement.getRecordComponents(): a component's RECORD_COMPONENT element is a distinct
        // Element from its compiler-generated backing FIELD (different identity, confirmed: they
        // are not .equals()), and the text parser stores the component's atypes entry keyed by the
        // FIELD. Keying by RECORD_COMPONENT instead would silently make the field's own type-use
        // annotations unreachable through AnnotationFileElementTypes.getAnnotatedTypeMirror, which
        // does a bare Element-keyed lookup with no name-based fallback (unlike getDeclAnnotations,
        // which does have one, for declaration annotations only).
        Map<String, VariableElement> componentByName = new HashMap<>();
        for (VariableElement field : ElementFilter.fieldsIn(typeElt.getEnclosedElements())) {
            componentByName.put(field.getSimpleName().toString(), field);
        }

        Map<String, RecordComponentStub> byName = new LinkedHashMap<>();
        for (BinaryStubData.ComponentRecord comp : cr.components) {
            String name = data.stringPool[comp.nameIndex];
            VariableElement compElt = componentByName.get(name);
            if (compElt == null) {
                // Component not found in the real element; skip (version skew, same as fields).
                continue;
            }

            if (fromStubFileAnno != null) {
                markFromStubFile(target, compElt, fromStubFileAnno);
            }

            // Build the annotated type for this component.
            AnnotatedTypeMirror compType =
                    AnnotatedTypeMirror.createType(compElt.asType(), atypeFactory, false);
            if (comp.typeAnnos.length > 0) {
                applyTypeAnnos(
                        compType, comp.typeAnnos, className, data, atypeFactory, elementTypes);
            }
            new BoundPropagator().visit(compType, target);
            // Store keyed by the field element in atypes, matching
            // AnnotationFileParser.processRecordField's putMerge(atypes, elt, fieldType).
            storeOrMerge(target, compElt, compType, atypeFactory, fromStubFileAnno);

            // Parse declaration annotations.
            AnnotationMirrorSet declAnnos =
                    parseDeclAnnos(comp.declAnnos, className, data, atypeFactory, elementTypes);
            if (!declAnnos.isEmpty()) {
                mergeDeclAnnos(
                        target,
                        ElementUtils.getQualifiedName(compElt),
                        declAnnos,
                        /* fromLazyJdk= */ fromStubFileAnno == null);
            }

            RecordComponentStub stub = new RecordComponentStub(compElt);
            if (comp.hasAccessor) {
                stub.setHasAccessorInStubs();
            }
            byName.put(name, stub);
        }

        RecordStub recordStub = new RecordStub(byName);
        if (cr.canonicalConstructorParamAnnos != null) {
            // An explicit (non-compact) canonical constructor's own parameter annotations override
            // the record components' -- matching AnnotationFileParser's
            // RecordStub#componentsInCanonicalConstructor. Find the real canonical constructor
            // (there is always exactly one per record) and apply the recorded per-parameter
            // annotations to its own parameter types.
            for (ExecutableElement ctor :
                    ElementFilter.constructorsIn(typeElt.getEnclosedElements())) {
                if (!AnnotationFileUtil.isCanonicalConstructor(
                        ctor, atypeFactory.getProcessingEnv().getTypeUtils())) {
                    continue;
                }
                List<? extends VariableElement> ctorParams = ctor.getParameters();
                if (ctorParams.size() != cr.canonicalConstructorParamAnnos.length) {
                    // Version skew: the real canonical constructor's parameter count no longer
                    // matches what the writer recorded. Leave componentsInCanonicalConstructor
                    // unset; RecordStub falls back to the (still valid) per-component annotations.
                    break;
                }
                List<AnnotatedTypeMirror> annotatedParameters = new ArrayList<>(ctorParams.size());
                for (int i = 0; i < ctorParams.size(); i++) {
                    AnnotatedTypeMirror atm =
                            AnnotatedTypeMirror.createType(
                                    ctorParams.get(i).asType(), atypeFactory, false);
                    BinaryStubData.TypeAnno[] paramAnnos = cr.canonicalConstructorParamAnnos[i];
                    if (paramAnnos.length > 0) {
                        applyTypeAnnos(
                                atm, paramAnnos, className, data, atypeFactory, elementTypes);
                    }
                    annotatedParameters.add(atm);
                }
                recordStub.componentsInCanonicalConstructor = annotatedParameters;
                break;
            }
        }

        // Always store a RecordStub for a KIND_RECORD class, even one with no (or no resolvable)
        // components, matching AnnotationFileParser's unconditional
        // annotationFileAnnos.records.put(...) for every RecordDeclaration.
        target.records.put(className, recordStub);
    }

    /**
     * Applies the field records of {@code cr} to the fields of {@code typeElt}.
     *
     * @param cr the class record whose field records to apply
     * @param className the fully-qualified name of the class
     * @param typeElt the element of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror to mark matched fields with, or
     *     {@code null} to not mark
     */
    private static void applyFieldRecords(
            BinaryStubData.ClassRecord cr,
            String className,
            TypeElement typeElt,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        Map<String, VariableElement> fieldsByName = new HashMap<>();
        for (VariableElement ve : ElementFilter.fieldsIn(typeElt.getEnclosedElements())) {
            fieldsByName.put(ve.getSimpleName().toString(), ve);
        }

        for (BinaryStubData.FieldRecord fr : cr.fields) {
            String fieldName = data.stringPool[fr.nameIndex];
            VariableElement ve = fieldsByName.get(fieldName);
            if (ve == null) {
                // The field does not exist in the JDK being compiled against.
                continue;
            }
            if (fromStubFileAnno != null) {
                markFromStubFile(target, ve, fromStubFileAnno);
            }
            AnnotationMirrorSet fieldDeclAnnos =
                    parseApplicableDeclAnnos(
                            fr.declAnnos,
                            ve.getKind(),
                            className,
                            data,
                            atypeFactory,
                            elementTypes);
            if (!fieldDeclAnnos.isEmpty()) {
                mergeDeclAnnos(
                        target,
                        ElementUtils.getQualifiedName(ve),
                        fieldDeclAnnos,
                        fromStubFileAnno == null);
            }
            // Store the type even without annotations, except for the annotated JDK; see
            // applyClassRecord's comment on applyTypeParams.
            if (fr.typeAnnos.length > 0 || fromStubFileAnno != null) {
                // Skip building the type at all when storeOrMerge would discard it: an entry
                // exists and this content is from the lazily-loaded JDK.
                if (!target.atypes.containsKey(ve) || fromStubFileAnno != null) {
                    AnnotatedTypeMirror atm =
                            AnnotatedTypeMirror.createType(ve.asType(), atypeFactory, false);
                    applyTypeAnnos(atm, fr.typeAnnos, className, data, atypeFactory, elementTypes);
                    new BoundPropagator().visit(atm, target);
                    storeOrMerge(target, ve, atm, atypeFactory, fromStubFileAnno);
                }
            }
        }
    }

    /**
     * Applies the type annotations of a method or constructor record, and stores the type.
     *
     * @param cr the class record that contains {@code mr}
     * @param mr the method or constructor record to apply
     * @param className the fully-qualified name of the class
     * @param typeElt the element of the class
     * @param ee the element of the method or constructor
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror, or {@code null} for the annotated
     *     JDK
     * @throws ErrorTypeKindException if a class in the signature of {@code ee} is missing
     */
    private static void applyMethodType(
            BinaryStubData.ClassRecord cr,
            BinaryStubData.MethodRecord mr,
            String className,
            TypeElement typeElt,
            ExecutableElement ee,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        AnnotatedExecutableType aet =
                (AnnotatedExecutableType)
                        AnnotatedTypeMirror.createType(ee.asType(), atypeFactory, false);
        aet.setElement(ee);

        applyTypeAnnos(
                aet.getReturnType(),
                mr.returnTypeAnnos,
                className,
                data,
                atypeFactory,
                elementTypes);

        // A receiver's declared type is always the enclosing class with its own type
        // arguments, so a TYPE_ARGUMENT-indexed receiver annotation is only meaningful if the
        // enclosing class's real type-parameter count (now) matches what the writer recorded
        // (cr.typeParams.length, one entry per declared type parameter -- see
        // BinaryStubWriter.extractTypeParams). A JDK class's own type-parameter count can
        // drift across JDK versions (e.g. java.util.concurrent.ConcurrentSkipListMap.KeySet
        // has one type parameter under JDK 8's real class but two under later JDKs' stub
        // source), in which case applying the recorded index would target the wrong type
        // argument. Skip entirely on a mismatch, matching AnnotationFileParser.annotate's own
        // "Mismatch in type argument size" guard for exactly this case.
        if (aet.getReceiverType() != null
                && mr.receiverAnnos.length > 0
                && cr.typeParams.length == typeElt.getTypeParameters().size()) {
            applyTypeAnnos(
                    aet.getReceiverType(),
                    mr.receiverAnnos,
                    className,
                    data,
                    atypeFactory,
                    elementTypes);
        }

        List<? extends AnnotatedTypeMirror> paramTypes = aet.getParameterTypes();
        for (int i = 0; i < mr.paramAnnos.length && i < paramTypes.size(); i++) {
            AnnotatedTypeMirror pType = paramTypes.get(i);
            VariableElement pElt = ee.getParameters().get(i);

            AnnotationMirrorSet paramDeclAnnos =
                    parseDeclAnnos(
                            mr.paramDeclAnnos[i], className, data, atypeFactory, elementTypes);
            if (!paramDeclAnnos.isEmpty()) {
                AnnotationMirrorSet applicable = filterApplicable(paramDeclAnnos, pElt.getKind());
                if (!applicable.isEmpty()) {
                    mergeDeclAnnos(
                            target,
                            ElementUtils.getQualifiedName(pElt),
                            applicable,
                            fromStubFileAnno == null);
                }
                if (!target.atypes.containsKey(pElt) || fromStubFileAnno != null) {
                    // Declaration annotations that are also type qualifiers apply to the
                    // innermost component type of an array parameter, matching
                    // annotateInnermostComponentType in the text parser. Unsupported
                    // qualifiers are filtered by replaceAnnotation. Applied to the fresh
                    // pType/pInner unconditionally (whether or not pElt already has a stored
                    // entry): the merge-vs-store decision below propagates this either way,
                    // since pType is a component of the fresh aet being built.
                    AnnotatedTypeMirror pInner = AnnotatedTypes.innerMostType(pType);
                    for (AnnotationMirror am : paramDeclAnnos) {
                        pInner.replaceAnnotation(am);
                    }
                }
            }

            applyTypeAnnos(pType, mr.paramAnnos[i], className, data, atypeFactory, elementTypes);
            if (!(ee.isVarArgs() && i == paramTypes.size() - 1)) {
                // The text parser does not store an entry for the vararg parameter itself
                // (see AnnotationFileParser.processParameters); its annotations are part of
                // the stored method type.
                storeOrMerge(target, pElt, pType, atypeFactory, fromStubFileAnno);
            }
        }

        // Apply method type-parameter annotations (e.g. <T extends @X Object>). The type
        // variables are annotated in place in aet.getTypeVariables() and also stored keyed
        // by their TypeParameterElement, matching the text parser.
        applyMethodTypeParams(
                mr.typeParams,
                aet,
                ee,
                className,
                data,
                atypeFactory,
                elementTypes,
                target,
                fromStubFileAnno);
        // Propagate class type-parameter bound annotations to type variables in the method
        // type (e.g. K and V in put(K key, V value) of Hashtable).
        new BoundPropagator().visit(aet, target);
        // storeOrMerge's third case -- an entry exists and this is the lazily-loaded JDK --
        // is unreachable here: the loop already backed off above.
        storeOrMerge(target, ee, aet, atypeFactory, fromStubFileAnno);
    }

    /**
     * Applies the method and constructor records of {@code cr} to the members of {@code typeElt},
     * followed by its presence-only method entries (unannotated stub-declared methods recorded as
     * bare signatures; see {@link BinaryStubData.ClassRecord#presenceOnlyMethodSigs}), which only
     * matter when they turn out to be fake overrides.
     *
     * @param cr the class record whose method records to apply
     * @param className the fully-qualified name of the class
     * @param typeElt the element of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror to mark matched methods with, or
     *     {@code null} to not mark
     */
    private static void applyMethodRecords(
            BinaryStubData.ClassRecord cr,
            String className,
            TypeElement typeElt,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        for (BinaryStubData.MethodRecord mr : cr.methods) {
            String sig = data.stringPool[mr.sigIndex];
            // Constructor signatures start with "<init>("; use the matching index so the other
            // index is not computed unnecessarily.
            boolean isConstructor = sig.startsWith(BinaryStubData.CONSTRUCTOR_SIG_PREFIX);
            ExecutableElement ee =
                    isConstructor
                            ? elementTypes.constructorSigIndex(typeElt).get(sig)
                            : elementTypes.methodSigIndex(typeElt).get(sig);
            if (ee == null) {
                // Not declared in this class. The stub may declare a "fake override":
                // annotations on an inherited method that apply only at this subtype (see
                // AnnotationFileParser.processFakeOverride). Otherwise the method does not
                // exist in the JDK being compiled against and there is nothing to apply.
                if (!isConstructor) {
                    applyFakeOverride(
                            mr.returnTypeAnnos,
                            sig,
                            typeElt,
                            className,
                            data,
                            atypeFactory,
                            elementTypes,
                            target);
                }
                continue;
            }
            // @AnnotatedFor on the method itself, checked only for a stub file; see
            // applyClassRecord.
            if (fromStubFileAnno != null
                    && isExcludedByAnnotatedFor(mr, className, data, atypeFactory, elementTypes)) {
                continue;
            }
            if (fromStubFileAnno != null) {
                markFromStubFile(target, ee, fromStubFileAnno);
            }

            AnnotationMirrorSet methodDeclAnnos =
                    parseApplicableDeclAnnos(
                            mr.declAnnos,
                            ee.getKind(),
                            className,
                            data,
                            atypeFactory,
                            elementTypes);
            if (!methodDeclAnnos.isEmpty()) {
                mergeDeclAnnos(
                        target,
                        ElementUtils.getQualifiedName(ee),
                        methodDeclAnnos,
                        fromStubFileAnno == null);
            }

            // Store the type even without annotations, except for the annotated JDK; see
            // applyClassRecord's comment on applyTypeParams.
            if (!hasTypeInfo(mr) && fromStubFileAnno == null) {
                continue;
            }
            // If an entry already exists and this content is from the lazily-loaded JDK, back
            // off entirely (matches applyClassRecord's class-level treatment: the JDK must never
            // replace an entry from an earlier source). Otherwise -- nothing exists yet, or this
            // is itself a built-in stub file that may replace an earlier built-in stub file's
            // entry (last stub file wins) -- proceed to build a fresh AnnotatedExecutableType;
            // which of those two cases applies is decided below, once aet is built.
            boolean methodAlreadyPresent = target.atypes.containsKey(ee);
            if (methodAlreadyPresent && fromStubFileAnno == null) {
                continue;
            }

            try {
                applyMethodType(
                        cr,
                        mr,
                        className,
                        typeElt,
                        ee,
                        atypeFactory,
                        elementTypes,
                        data,
                        target,
                        fromStubFileAnno);
            } catch (ErrorTypeKindException e) {
                // A class in the signature of the method is missing from the classpath, for example
                // that of an exception. As AnnotationFileParser does, store no type for the method.
            }
        }

        // Presence-only entries: unannotated stub-declared methods, recorded as bare signatures
        // (see BinaryStubData.ClassRecord#presenceOnlyMethodSigs). A method the class really
        // declares needs nothing applied; one it does not declare is a fake override, whose
        // presence alone resets the member's type at this subtype. Only the annotated JDK writes
        // these entries, and it is never @FromStubFile-marked, so no marking is needed here.
        for (int sigIdx : cr.presenceOnlyMethodSigs) {
            String sig = data.stringPool[sigIdx];
            if (elementTypes.methodSigIndex(typeElt).get(sig) == null) {
                applyFakeOverride(
                        NO_TYPE_ANNOS,
                        sig,
                        typeElt,
                        className,
                        data,
                        atypeFactory,
                        elementTypes,
                        target);
            }
        }
    }

    /**
     * Applies a fake override: a method that a stub file declares on a class that only inherits it.
     * Matching {@code AnnotationFileParser.processFakeOverride}, only the return-type annotations
     * are applied (to a fresh {@code getAnnotatedType} of the overridden method), and the result is
     * stored in {@link AnnotationFileAnnotations#fakeOverrides} keyed by the overridden method,
     * together with the type of the class the stub declared it on -- unconditionally, even when
     * {@code mr.returnTypeAnnos} is empty: a fake override resets the member's type at this subtype
     * to a fresh {@code getAnnotatedType(overridden)}, overruling whatever was computed before, and
     * that reset applies regardless of whether the fake-override declaration itself carries any
     * annotations (see {@code AnnotatedTypeFactory#applyFakeOverrides}, which wholesale-replaces
     * the viewpoint-adapted member type whenever a stored entry is present). This call runs under
     * {@link AnnotationFileElementTypes}'s {@code parsingCount} bracketing (commit c0ba0bba4), the
     * same protection the built-in and text-parsing paths rely on for the {@code
     * atypeFactory.getAnnotatedType(overridden)} call below, which can reenter this reader.
     *
     * @param returnTypeAnnos the record's return-type annotations; {@link #NO_TYPE_ANNOS} for a
     *     presence-only entry
     * @param sig the method's simple signature, which did not match any declared method
     * @param typeElt the class the stub declared the method on
     * @param className the fully-qualified name of that class
     * @param data the complete binary stub data
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the signature indexes
     * @param target the annotation container to store the results in
     */
    private static void applyFakeOverride(
            BinaryStubData.TypeAnno[] returnTypeAnnos,
            String sig,
            TypeElement typeElt,
            String className,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            AnnotationFileAnnotations target) {
        ExecutableElement overridden = findFakeOverriddenMethod(typeElt, sig, elementTypes);
        if (overridden == null) {
            // Also not inherited: the stub does not match the JDK being compiled against.
            // The text parser reports a "not found" warning here and skips the declaration.
            return;
        }
        AnnotatedTypeMirror methodType;
        try {
            methodType = atypeFactory.getAnnotatedType(overridden);
        } catch (ErrorTypeKindException e) {
            // A class in the signature of the method is missing from the classpath.
            return;
        }
        if (!(methodType instanceof AnnotatedExecutableType)) {
            return;
        }
        AnnotatedExecutableType aet = (AnnotatedExecutableType) methodType;
        applyTypeAnnos(
                aet.getReturnType(), returnTypeAnnos, className, data, atypeFactory, elementTypes);
        target.fakeOverrides
                .computeIfAbsent(overridden, k -> new ArrayList<>(1))
                .add(Pair.of(typeElt.asType(), aet));
    }

    /**
     * Searches {@code typeElt} and its supertypes for a method with the given simple signature that
     * a fake override declared on {@code typeElt} overrides or implements, or {@code null} if none
     * matches. Delegates the hierarchy traversal to {@link FakeOverrideResolver}, the same search
     * the text parser uses; only the per-class leaf comparison ({@link #declaredMethod}) is binary
     * specific.
     *
     * <p>The caller has already established that {@code typeElt} does not declare {@code sig}
     * exactly (that is what makes this a fake override rather than a real method), so the shared
     * search's exact pass over {@code typeElt}'s own methods is a no-op here; its lenient pass over
     * {@code typeElt}'s own methods still matters, because a type variable renamed between the stub
     * and the JDK being compiled against means the class does declare the method under a different
     * spelling (e.g. the stub declares {@code ConcurrentSkipListMap.KeySet<K,V>.ceiling(K)}, while
     * JDK 8's {@code KeySet<E>} declares {@code ceiling(E)}).
     *
     * @param typeElt the class the fake override is declared on
     * @param sig the method's simple signature
     * @param elementTypes per-factory state, providing the per-class signature indexes
     * @return the overridden method, or {@code null} if none matches
     */
    static @Nullable ExecutableElement findFakeOverriddenMethod(
            TypeElement typeElt, String sig, AnnotationFileElementTypes elementTypes) {
        return FakeOverrideResolver.findFakeOverridden(
                typeElt,
                (candidate, typevarLenient) ->
                        declaredMethod(candidate, sig, elementTypes, typevarLenient));
    }

    /**
     * Returns the method that {@code typeElt} declares with the given simple signature, or null.
     *
     * <p>The exact pass is a lookup in the class's signature index. The lenient pass accepts a
     * parameter whose type in {@code typeElt} is a type variable, whatever the stub spells in that
     * position, mirroring {@code AnnotationFileParser.sameTypes}'s {@code typevarLenient} pass --
     * without which the two loaders disagree about a fake override whose overridden method is
     * generic. {@code java.util.Properties}'s stub declares {@code computeIfPresent(Object,
     * BiFunction)}; under a JDK whose {@code Properties} does not declare that method itself (JDK
     * 8), it is inherited from {@code Hashtable<K,V>}, whose signature is {@code
     * computeIfPresent(K,BiFunction)}. The text parser matches those structurally; a signature
     * lookup cannot, and the binary path silently applied no fake override at all.
     *
     * <p>An ambiguous lenient match -- two of the class's overloads matching one signature -- is no
     * match, again as the text parser does: annotating whichever one javac enumerates first would
     * be arbitrary.
     *
     * @param typeElt the class whose declared methods to search
     * @param sig the method's simple signature
     * @param elementTypes per-factory state, providing the per-class signature indexes
     * @param typevarLenient whether a type-variable parameter of {@code typeElt} matches any type
     *     the signature spells in that position
     * @return the method {@code typeElt} declares with that signature, or null
     */
    private static @Nullable ExecutableElement declaredMethod(
            TypeElement typeElt,
            String sig,
            AnnotationFileElementTypes elementTypes,
            boolean typevarLenient) {
        if (!typevarLenient) {
            ExecutableElement ee = elementTypes.methodSigIndex(typeElt).get(sig);
            // Skip private methods: they cannot be overridden, so they cannot be fake override
            // targets. This mirrors AnnotationFileParser.declaredMethodMatching and
            // BinaryStubWriter.processCallable, which never writes private methods.
            if (ee != null && ee.getModifiers().contains(Modifier.PRIVATE)) {
                return null;
            }
            return ee;
        }
        int paren = sig.indexOf('(');
        if (paren == -1 || !sig.endsWith(")")) {
            return null;
        }
        String name = sig.substring(0, paren);
        String paramList = sig.substring(paren + 1, sig.length() - 1);
        String[] sigParams = paramList.isEmpty() ? new String[0] : paramList.split(",", -1);
        ExecutableElement match = null;
        for (ExecutableElement candidate : ElementFilter.methodsIn(typeElt.getEnclosedElements())) {
            // Skip private methods: they cannot be overridden, so they cannot be fake override
            // targets.
            if (candidate.getModifiers().contains(Modifier.PRIVATE)) {
                continue;
            }
            if (!InternalUtils.sameName(candidate.getSimpleName(), name)) {
                continue;
            }
            List<? extends VariableElement> params = candidate.getParameters();
            if (params.size() != sigParams.length) {
                continue;
            }
            boolean matches = true;
            for (int i = 0; i < sigParams.length; i++) {
                TypeMirror paramType = params.get(i).asType();
                if (paramType.getKind() == TypeKind.TYPEVAR) {
                    // Accepts whatever the stub spells here; see this method's javadoc.
                    continue;
                }
                // The class of a parameter can be missing from the classpath; then its type has no
                // simple name, and the method does not match.
                TypeMirror componentType =
                        paramType.getKind() == TypeKind.ARRAY
                                ? TypesUtils.getInnermostComponentType((ArrayType) paramType)
                                : paramType;
                if (componentType.getKind() == TypeKind.ERROR
                        || !TypesUtils.simpleTypeName(paramType).equals(sigParams[i])) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                if (match != null) {
                    return null;
                }
                match = candidate;
            }
        }
        return match;
    }

    /**
     * Returns true if the method record carries any information that requires building and storing
     * an {@link AnnotatedExecutableType}: type annotations on the return, receiver, or parameter
     * types, declaration annotations on parameters, or annotations on the method's type parameters.
     *
     * @param mr the method record to inspect
     * @return true if an {@code AnnotatedExecutableType} must be built for this record
     */
    static boolean hasTypeInfo(BinaryStubData.MethodRecord mr) {
        if (mr.returnTypeAnnos.length > 0 || mr.receiverAnnos.length > 0) {
            return true;
        }
        for (int i = 0; i < mr.paramAnnos.length; i++) {
            if (mr.paramAnnos[i].length > 0 || mr.paramDeclAnnos[i].length > 0) {
                return true;
            }
        }
        for (BinaryStubData.TypeParamRecord tp : mr.typeParams) {
            if (typeParamRecordHasAnnos(tp)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the type-parameter record carries any annotations, either on the type
     * variable itself or on any of its bounds.
     *
     * @param tp the type-parameter record to inspect
     * @return true if the record carries any annotations
     */
    static boolean typeParamRecordHasAnnos(BinaryStubData.TypeParamRecord tp) {
        if (tp.typeVarAnnos.length > 0) {
            return true;
        }
        for (BinaryStubData.TypeAnno[] boundList : tp.boundAnnos) {
            if (boundList.length > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Merges declaration annotations for {@code eltName} into {@code target.declAnnos}, matching
     * the text parser's {@code putOrAddToDeclAnnos}. If no entry exists, {@code newAnnos} is stored
     * directly. Otherwise, the merge direction depends on {@code fromLazyJdk}: for the
     * lazily-loaded annotated JDK ({@code true}), only annotations whose type is not already
     * present (compared by name) are added, so a JDK annotation never replaces one from an earlier
     * source (e.g. a user-supplied {@code -Astubs} file, or an earlier built-in stub file — the JDK
     * is always applied last, on demand). For any other (eager, built-in-stub) source ({@code
     * false}), existing annotations of the same type are first removed, so a later-processed stub
     * file's annotation replaces an earlier one, matching {@code parseStubFiles}'s documented "the
     * qualifier in the last stub file is applied" rule.
     *
     * @param target the annotation container to store the results in
     * @param eltName the fully-qualified name of the annotated element
     * @param newAnnos the declaration annotations to merge in
     * @param fromLazyJdk true if these annotations come from the lazily-loaded annotated JDK, which
     *     must never replace an annotation from an earlier source
     */
    private static void mergeDeclAnnos(
            AnnotationFileAnnotations target,
            String eltName,
            AnnotationMirrorSet newAnnos,
            boolean fromLazyJdk) {
        AnnotationMirrorSet existing = target.declAnnos.get(eltName);
        if (existing == null) {
            target.declAnnos.put(eltName, newAnnos);
        } else if (fromLazyJdk) {
            for (AnnotationMirror am : newAnnos) {
                if (!AnnotationUtils.containsSameByName(existing, am)) {
                    existing.add(am);
                }
            }
        } else {
            existing.removeIf(am -> AnnotationUtils.containsSameByName(newAnnos, am));
            existing.addAll(newAnnos);
        }
    }

    /**
     * Stores {@code fresh} in {@code target.atypes} under {@code elt}, or reconciles it with the
     * type already stored there. The counterpart of {@link #mergeDeclAnnos} for annotated types,
     * and the same three-way decision the text parser's {@code putMerge} makes:
     *
     * <ul>
     *   <li>Nothing stored yet: {@code fresh} becomes the stored type.
     *   <li>Something stored, and {@code fresh} comes from a built-in stub file ({@code
     *       fromStubFileAnno != null}): merge onto the existing entry, so a later-processed stub
     *       file's qualifier replaces an earlier one's, matching {@code parseStubFiles}'s
     *       documented "the qualifier in the last stub file is applied" rule.
     *   <li>Something stored, and {@code fresh} comes from the lazily-loaded annotated JDK ({@code
     *       fromStubFileAnno == null}): leave the entry alone. The JDK is applied last, on demand,
     *       so anything already present -- from a user-supplied {@code -Astubs} file or a built-in
     *       stub -- takes precedence.
     * </ul>
     *
     * <p>{@code applyClassRecord} cannot use this for the class's own type: it must decide against
     * whether an entry existed <em>before</em> the class record began processing, since {@code
     * applyClassTypeParams} may itself have stored one in the meantime.
     *
     * @param target the annotation container to store into
     * @param elt the element to key the type by
     * @param fresh the newly built annotated type
     * @param atypeFactory the factory, used to merge onto an existing entry
     * @param fromStubFileAnno the {@code @FromStubFile} mirror if this content is from a built-in
     *     stub file, or {@code null} for the lazily-loaded JDK; only its nullness is consulted
     */
    private static void storeOrMerge(
            AnnotationFileAnnotations target,
            Element elt,
            AnnotatedTypeMirror fresh,
            AnnotatedTypeFactory atypeFactory,
            @Nullable AnnotationMirror fromStubFileAnno) {
        AnnotatedTypeMirror existing = target.atypes.get(elt);
        if (existing == null) {
            target.atypes.put(elt, fresh);
        } else if (fromStubFileAnno != null) {
            atypeFactory.replaceAnnotations(fresh, existing);
        }
    }

    /**
     * Marks {@code elt} as coming from a stub file by merging the {@code @FromStubFile} mirror into
     * its declaration annotations, matching {@code AnnotationFileParser.markAsFromStubFile}. Only
     * ever called for built-in stub files (the annotated JDK is never marked), so this is always a
     * non-JDK merge.
     *
     * @param target the annotation container to store the mark in
     * @param elt the matched element
     * @param fromStubFileAnno the {@code @FromStubFile} mirror
     */
    private static void markFromStubFile(
            AnnotationFileAnnotations target, Element elt, AnnotationMirror fromStubFileAnno) {
        // Mutable set as it might get modified later.
        AnnotationMirrorSet marker = new AnnotationMirrorSet();
        marker.add(fromStubFileAnno);
        mergeDeclAnnos(
                target, ElementUtils.getQualifiedName(elt), marker, /* fromLazyJdk= */ false);
    }

    /**
     * Returns the subset of {@code annos} whose {@code @Target} meta-annotation permits use on an
     * element of the given kind. The text parser applies the same filter before recording a
     * declaration annotation (see {@code AnnotationFileParser.recordDeclAnnotation}); e.g. a {@code
     * TYPE_USE}-only annotation written before a class declaration is applied to the class's type
     * but not recorded as a declaration annotation of the class.
     *
     * @param annos the annotations to filter
     * @param kind the kind of the annotated element
     * @return the annotations applicable to {@code kind}; may be the shared {@link
     *     AnnotationMirrorSet#emptySet()}
     */
    private static AnnotationMirrorSet filterApplicable(
            AnnotationMirrorSet annos, ElementKind kind) {
        if (annos.isEmpty()) {
            // Common case (most JDK annotations are type annotations, not decl annotations):
            // avoid allocating a set that would stay empty. Safe to share: every caller that
            // might store or mutate the result first checks !isEmpty() (see parseDeclAnnos).
            return AnnotationMirrorSet.emptySet();
        }
        AnnotationMirrorSet result = new AnnotationMirrorSet();
        for (AnnotationMirror am : annos) {
            String annoName = AnnotationUtils.annotationName(am);
            Set<ElementKind> targetKinds =
                    targetCache.computeIfAbsent(
                            annoName,
                            k -> {
                                Target targetMeta =
                                        am.getAnnotationType()
                                                .asElement()
                                                .getAnnotation(Target.class);
                                return Collections.unmodifiableSet(
                                        AnnotationUtils.getElementKindsForTarget(targetMeta));
                            });
            if (targetKinds.contains(kind)) {
                result.add(am);
            }
        }
        return result;
    }

    /**
     * Applies class type-parameter annotations from a {@link BinaryStubData.ClassRecord}. Stores
     * each annotated {@link AnnotatedTypeVariable} keyed by its {@link TypeParameterElement}, and
     * also stores the full {@link AnnotatedDeclaredType} (whose type arguments are those same type
     * variables) keyed by the {@link TypeElement}. This matches what {@link
     * AnnotationFileParser#processType} stores — the text parser stores the identical {@code
     * AnnotatedTypeVariable} objects under both keys — enabling {@code fromElement} to pick up the
     * annotations for both the class and its type parameters.
     *
     * <p>Uses {@link AnnotatedTypeMirror#createType} rather than {@code fromElement} to avoid
     * populating the {@code elementCache} prematurely (which would prevent later stub annotations
     * from being picked up).
     *
     * @param cr the class record from the binary stub data
     * @param className the fully-qualified class name
     * @param typeElt the element of the class
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param data the complete binary stub data
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror if this is a built-in stub file, or
     *     {@code null} for the lazily-loaded JDK; see {@code applyClassRecord}'s class-level
     *     comment for why this decides store-vs-merge-vs-skip for a pre-existing entry
     */
    private static void applyClassTypeParams(
            BinaryStubData.ClassRecord cr,
            String className,
            TypeElement typeElt,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            BinaryStubData data,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        List<? extends TypeParameterElement> typeParamElts = typeElt.getTypeParameters();

        // Build the AnnotatedDeclaredType using createType (avoids elementCache).
        AnnotatedDeclaredType declType =
                (AnnotatedDeclaredType)
                        AnnotatedTypeMirror.createType(typeElt.asType(), atypeFactory, false);
        List<? extends AnnotatedTypeMirror> typeArgs = declType.getTypeArguments();

        // The records are positional, so they are meaningless unless the class still declares the
        // type parameters the writer saw: a JDK class's type-parameter count can drift across JDK
        // versions (see the receiver-annotation guard in applyMethodRecords for an example), and
        // applying record i to a different type parameter i would annotate the wrong one. Apply
        // none of them on a mismatch, as the text parser does (AnnotationFileParser
        // .annotateTypeParameters warns and returns), and still store the declared type below.
        boolean typeParamsMatch =
                cr.typeParams.length == typeParamElts.size()
                        && cr.typeParams.length == typeArgs.size();
        for (int i = 0; typeParamsMatch && i < cr.typeParams.length; i++) {
            if (!(typeArgs.get(i) instanceof AnnotatedTypeVariable)) {
                continue;
            }
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) typeArgs.get(i);
            applyTypeParamRecord(
                    cr.typeParams[i],
                    atv,
                    fromStubFileAnno == null ? null : typeParamElts.get(i),
                    className,
                    data,
                    atypeFactory,
                    elementTypes);
            // Store keyed by TypeParameterElement — this is what
            // fromElement(TypeParameterElement) reads via stubTypes.getAnnotatedTypeMirror(tpe).
            // The same object is a type argument of declType, matching the text parser.
            storeOrMerge(target, typeParamElts.get(i), atv, atypeFactory, fromStubFileAnno);
        }

        // Store the full declared type keyed by TypeElement — this is what
        // fromElement(TypeElement) reads via stubTypes.getAnnotatedTypeMirror(typeElt).
        storeOrMerge(target, typeElt, declType, atypeFactory, fromStubFileAnno);
    }

    /**
     * Applies method type-parameter annotations to the type variables of {@code aet}, in place, and
     * stores each annotated type variable keyed by its {@link TypeParameterElement}, matching
     * {@code AnnotationFileParser.annotateTypeParameters} (which calls {@code putMerge(atypes,
     * paramType.getUnderlyingType().asElement(), paramType)}).
     *
     * @param typeParams the type-parameter records
     * @param aet the annotated executable type whose type variables to annotate
     * @param ee the element of the method or constructor
     * @param className the fully-qualified name of the enclosing class
     * @param data the complete binary stub data
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @param target the annotation container to store the results in
     * @param fromStubFileAnno the {@code @FromStubFile} mirror if this is a built-in stub file, or
     *     {@code null} for the lazily-loaded JDK; see {@code applyClassRecord}'s class-level
     *     comment for why this decides store-vs-merge-vs-skip for a pre-existing entry
     */
    private static void applyMethodTypeParams(
            BinaryStubData.TypeParamRecord[] typeParams,
            AnnotatedExecutableType aet,
            ExecutableElement ee,
            String className,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes,
            AnnotationFileAnnotations target,
            @Nullable AnnotationMirror fromStubFileAnno) {
        List<? extends AnnotatedTypeMirror> typeVars = aet.getTypeVariables();
        List<? extends TypeParameterElement> typeParamElts = ee.getTypeParameters();
        // Positional records: meaningless unless the method still declares the type parameters the
        // writer saw. Apply none on a mismatch, as the text parser does; see applyClassTypeParams.
        if (typeParams.length != typeVars.size()) {
            return;
        }
        for (int i = 0; i < typeParams.length; i++) {
            if (!(typeVars.get(i) instanceof AnnotatedTypeVariable)) {
                continue;
            }
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) typeVars.get(i);
            applyTypeParamRecord(
                    typeParams[i],
                    atv,
                    fromStubFileAnno == null || i >= typeParamElts.size()
                            ? null
                            : typeParamElts.get(i),
                    className,
                    data,
                    atypeFactory,
                    elementTypes);
            if (i < typeParamElts.size()) {
                storeOrMerge(target, typeParamElts.get(i), atv, atypeFactory, fromStubFileAnno);
            }
        }
    }

    /**
     * Applies one type-parameter record to an annotated type variable, matching the semantics of
     * {@code AnnotationFileParser.annotateTypeParameters}:
     *
     * <ul>
     *   <li>If the type parameter declares no bounds (e.g. {@code <@X T>}), annotations on the type
     *       variable itself become its primary annotation, covering both bounds. The bounds are
     *       otherwise the class file's (see {@code classFileElt}).
     *   <li>Otherwise, annotations on the type variable apply to the lower bound, and if exactly
     *       one declared bound carries annotations (for a sole bound, a marker is enough), those
     *       are applied to the upper bound after clearing its existing annotations (matching {@code
     *       clearAnnotations} in the text parser's {@code annotate}). If more than one bound
     *       carries annotations, none are applied — the text parser has the same (unimplemented)
     *       intersection-bound limitation.
     * </ul>
     *
     * @param tp the type-parameter record to apply
     * @param atv the annotated type variable to annotate, modified in place
     * @param classFileElt the type parameter's element, whose class-file bounds a type parameter
     *     that the stub declares without a bound keeps; null for the annotated JDK, whose class
     *     files carry no qualifiers
     * @param className the fully-qualified name of the enclosing class
     * @param data the complete binary stub data
     * @param atypeFactory the factory used to create types and parse annotations
     * @param elementTypes per-factory state, including the annotation-mirror cache
     */
    private static void applyTypeParamRecord(
            BinaryStubData.TypeParamRecord tp,
            AnnotatedTypeVariable atv,
            @Nullable TypeParameterElement classFileElt,
            String className,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        boolean hasDeclaredBounds = tp.boundAnnos.length > 0;
        if (!hasDeclaredBounds && classFileElt != null) {
            // The text parser keeps the class file's bounds where the stub declares none.
            AnnotatedTypeVariable classFileAtv =
                    (AnnotatedTypeVariable) atypeFactory.fromElement(classFileElt);
            atv.getUpperBound().replaceAnnotations(classFileAtv.getUpperBound().getAnnotations());
            atv.getLowerBound().replaceAnnotations(classFileAtv.getLowerBound().getAnnotations());
        }
        for (int idx : tp.typeVarAnnos) {
            AnnotationMirror am =
                    annotationFromPool(idx, className, data, atypeFactory, elementTypes);
            if (am != null) {
                if (hasDeclaredBounds) {
                    atv.getLowerBound().replaceAnnotation(am);
                } else {
                    atv.replaceAnnotation(am);
                }
            }
        }

        // Find the single bound that carries annotations, if any. The text parser annotates a sole
        // bound unconditionally, so a marker is enough there; of several bounds, it considers only
        // those with annotations.
        boolean soleBound = tp.boundAnnos.length == 1;
        int annotatedBound = -1;
        for (int b = 0; b < tp.boundAnnos.length; b++) {
            if (soleBound ? tp.boundAnnos[b].length > 0 : hasAnnotation(tp.boundAnnos[b])) {
                if (annotatedBound >= 0) {
                    // More than one annotated bound: not supported, matching the text parser.
                    return;
                }
                annotatedBound = b;
            }
        }
        if (annotatedBound >= 0) {
            atv.getUpperBound().clearAnnotations();
            applyTypeAnnos(
                    atv.getUpperBound(),
                    tp.boundAnnos[annotatedBound],
                    className,
                    data,
                    atypeFactory,
                    elementTypes);
        }
    }

    /**
     * Returns true if {@code annos} contains an annotation, not only markers.
     *
     * @param annos type annotations
     * @return true if some element of {@code annos} is not {@linkplain
     *     BinaryStubData.TypeAnno#isUnboundedWildcard a marker}
     */
    private static boolean hasAnnotation(BinaryStubData.TypeAnno[] annos) {
        for (BinaryStubData.TypeAnno ta : annos) {
            if (!ta.isUnboundedWildcard()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Propagates class type-parameter bound annotations from {@code target.atypes} to any {@link
     * AnnotatedTypeVariable} instances within the visited type. This is needed because when a type
     * is built via {@link AnnotatedTypeMirror#createType}, type variables like {@code K} and {@code
     * V} in {@code put(K key, V value)} do not yet carry the bounds stored for their {@link
     * TypeParameterElement} keys (e.g. {@code @NonNull Object} for {@code V}).
     */
    private static class BoundPropagator
            extends AnnotatedTypeScanner<Void, AnnotationFileAnnotations> {
        @Override
        public Void visitTypeVariable(
                AnnotatedTypeVariable type, AnnotationFileAnnotations target) {
            Element tpeElt = type.getUnderlyingType().asElement();
            if (tpeElt != null) {
                AnnotatedTypeMirror stored = target.atypes.get(tpeElt);
                if (stored instanceof AnnotatedTypeVariable) {
                    AnnotatedTypeVariable storedAtv = (AnnotatedTypeVariable) stored;
                    for (AnnotationMirror am : storedAtv.getUpperBound().getAnnotations()) {
                        type.getUpperBound().replaceAnnotation(am);
                    }
                    for (AnnotationMirror am : storedAtv.getLowerBound().getAnnotations()) {
                        type.getLowerBound().replaceAnnotation(am);
                    }
                }
            }
            return super.visitTypeVariable(type, target);
        }
    }

    /**
     * Resolves one annotation-pool index into an {@link AnnotationMirror}. Returns {@code null} for
     * out-of-range indices and for annotations that cannot be resolved.
     *
     * @param idx an index into {@link BinaryStubData#annotationPool}
     * @param enclosingClassName fully-qualified name of the enclosing class, if any
     * @param data the complete binary stub data
     * @param atypeFactory the type factory of the currently-running checker
     * @param elementTypes per-factory state, including the annotation-mirror cache
     * @return the resolved annotation mirror, or {@code null} if it cannot be resolved
     */
    private static @Nullable AnnotationMirror annotationFromPool(
            int idx,
            String enclosingClassName,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        if (idx < 0 || idx >= data.annotationPool.length) {
            return null;
        }
        return getAnnotationMirror(
                data.annotationPool[idx], enclosingClassName, atypeFactory, data, elementTypes);
    }

    /**
     * Resolves a list of annotation-pool indices into a set of {@link AnnotationMirror}s. Indices
     * that cannot be resolved are silently skipped.
     *
     * @param annoPoolIndices indices into {@link BinaryStubData#annotationPool}
     * @param enclosingClassName fully-qualified name of the enclosing class, if any
     * @param data the binary stub data
     * @param atypeFactory the type factory of the currently-running checker
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return the set of successfully resolved annotation mirrors; may be the shared {@link
     *     AnnotationMirrorSet#emptySet()}
     */
    private static AnnotationMirrorSet parseDeclAnnos(
            int[] annoPoolIndices,
            String enclosingClassName,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        if (annoPoolIndices.length == 0) {
            // Most JDK annotations are type annotations, not decl annotations, so a zero-length
            // index array is the common case; avoid allocating a set that would stay empty.
            // Safe to share: every caller stores or otherwise mutates the result only after
            // checking !isEmpty() first (see mergeDeclAnnos call sites in this class), so the
            // canonical empty set is never stored into a map or added to.
            return AnnotationMirrorSet.emptySet();
        }
        AnnotationMirrorSet set = new AnnotationMirrorSet();
        for (int idx : annoPoolIndices) {
            AnnotationMirror am =
                    annotationFromPool(idx, enclosingClassName, data, atypeFactory, elementTypes);
            if (am != null) {
                set.add(am);
            }
        }
        return set;
    }

    /**
     * Resolves a list of annotation-pool indices into the set of {@link AnnotationMirror}s whose
     * {@code @Target} permits use on an element of the given kind; the composition of {@link
     * #parseDeclAnnos} and {@link #filterApplicable}.
     *
     * @param annoPoolIndices indices into {@link BinaryStubData#annotationPool}
     * @param kind the kind of the annotated element
     * @param enclosingClassName fully-qualified name of the enclosing class, if any
     * @param data the binary stub data
     * @param atypeFactory the type factory of the currently-running checker
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return the resolved annotation mirrors applicable to {@code kind}; may be the empty set
     */
    private static AnnotationMirrorSet parseApplicableDeclAnnos(
            int[] annoPoolIndices,
            ElementKind kind,
            String enclosingClassName,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        return filterApplicable(
                parseDeclAnnos(
                        annoPoolIndices, enclosingClassName, data, atypeFactory, elementTypes),
                kind);
    }

    /**
     * Applies a list of type annotations to {@code atm}, navigating each annotation's type path to
     * locate the annotated component. Uses {@link AnnotatedTypeMirror#replaceAnnotation}, so an
     * existing annotation from the same hierarchy is replaced rather than duplicated, and
     * annotations that are not supported qualifiers of the current checker are filtered out.
     *
     * <p>A {@linkplain BinaryStubData.TypeAnno#isUnboundedWildcard marker} gives the wildcard at
     * its path the annotations of the bounds of its type variable's declaration, by the method the
     * text parser uses ({@link AnnotationFileParser#annotateUnannotatedUnboundedWildcard}). Without
     * it, a plain {@code ?} over a class-file wildcard with a bound, such as the {@code ? extends
     * Object} of {@code Provider.compute}'s {@code BiFunction} parameter, would keep an unannotated
     * bound, which gets the default rather than the {@code @Nullable} bound of {@code BiFunction}'s
     * {@code R}.
     *
     * @param atm the annotated type mirror to annotate
     * @param annos the type annotations to apply
     * @param enclosingClassName fully-qualified name of the enclosing class, if any
     * @param data the binary stub data
     * @param atypeFactory the type factory of the currently-running checker
     * @param elementTypes per-factory state, including the annotation-mirror cache
     */
    private static void applyTypeAnnos(
            AnnotatedTypeMirror atm,
            BinaryStubData.TypeAnno[] annos,
            String enclosingClassName,
            BinaryStubData data,
            AnnotatedTypeFactory atypeFactory,
            AnnotationFileElementTypes elementTypes) {
        for (BinaryStubData.TypeAnno ta : annos) {
            AnnotatedTypeMirror component = resolvePath(atm, ta.path);
            if (component == null) {
                continue;
            }
            if (ta.isUnboundedWildcard()) {
                // A component that is not a wildcard means the stub does not match the class
                // file; the text parser warns and skips it.
                if (component instanceof AnnotatedWildcardType) {
                    AnnotationFileParser.annotateUnannotatedUnboundedWildcard(
                            (AnnotatedWildcardType) component, atypeFactory);
                }
                continue;
            }
            AnnotationMirror am =
                    annotationFromPool(
                            ta.annoIndex, enclosingClassName, data, atypeFactory, elementTypes);
            if (am != null) {
                component.replaceAnnotation(am);
            }
        }
    }

    /**
     * Navigates a type-annotation path starting from {@code atm} and returns the component type
     * reached after following all steps in {@code path}. Returns {@code null} if the path is
     * invalid for the given type.
     *
     * <p>{@link
     * org.checkerframework.framework.util.element.ElementAnnotationUtil#getTypeAtLocation}
     * navigates the same JVMS &sect;4.7.20.2 path shape and is deliberately not reused here. It
     * takes a {@code List<TypeAnnotationPosition.TypePathEntry>}, a different representation than
     * this format's {@link BinaryStubData.TypePathStep} array, so each call would allocate a list
     * and an entry per step; and it reports an unreachable path by throwing {@code
     * UnexpectedAnnotationLocationException}, whereas this method's contract is to return {@code
     * null} for a path that does not fit the type, which the caller skips. This method runs once
     * per type annotation in the annotated JDK. See {@code docs/developer/performance-notes.md}.
     *
     * @param atm the starting annotated type mirror
     * @param path the sequence of type-path steps
     * @return the annotated type mirror at the end of the path, or {@code null} if unreachable
     */
    private static AnnotatedTypeMirror resolvePath(
            AnnotatedTypeMirror atm, BinaryStubData.TypePathStep[] path) {
        AnnotatedTypeMirror current = atm;
        for (BinaryStubData.TypePathStep step : path) {
            if (current == null) {
                return null;
            }
            if (step.kind == BinaryStubData.TypePathStep.KIND_ARRAY) {
                if (current instanceof AnnotatedArrayType) {
                    current = ((AnnotatedArrayType) current).getComponentType();
                } else {
                    return null;
                }
            } else if (step.kind == BinaryStubData.TypePathStep.KIND_WILDCARD) {
                if (current instanceof AnnotatedWildcardType) {
                    AnnotatedWildcardType awt = (AnnotatedWildcardType) current;
                    // CF's AnnotatedWildcardType always synthesizes both bounds (defaulting
                    // whichever was not written in source), so getExtendsBound() is never null
                    // and cannot be used to detect which bound this step is for; argIndex carries
                    // that distinction instead (see BinaryStubWriter's extractTypeAnnotations,
                    // which writes it for exactly this reason).
                    current =
                            step.argIndex == BinaryStubData.TypePathStep.WILDCARD_BOUND_EXTENDS
                                    ? awt.getExtendsBound()
                                    : awt.getSuperBound();
                } else {
                    return null;
                }
            } else if (step.kind == BinaryStubData.TypePathStep.KIND_TYPE_ARGUMENT) {
                if (current instanceof AnnotatedDeclaredType) {
                    AnnotatedDeclaredType adt = (AnnotatedDeclaredType) current;
                    // argIndex is stored as a signed byte (see TypePathStep#argIndex); widen it
                    // back to its unsigned (0-255) meaning, matching JVMS's u1
                    // type_argument_index, rather than sign-extending a value of 128 or greater
                    // to a negative number.
                    int argIndex = Byte.toUnsignedInt(step.argIndex);
                    if (argIndex < adt.getTypeArguments().size()) {
                        current = adt.getTypeArguments().get(argIndex);
                    } else {
                        return null;
                    }
                } else {
                    return null;
                }
            } else {
                // KIND_INNER_TYPE is never written, so it is never resolved; see
                // BinaryStubData.TypePathStep#kind. Any other value is malformed.
                return null;
            }
        }
        return current;
    }

    /**
     * Resolves a structural {@link BinaryStubData.AnnotationRecord} into an {@link
     * AnnotationMirror}. Results are memoised in the compilation-wide cache held by {@code
     * elementTypes}, except for records containing {@link BinaryStubData.NameLiteralValue}s, whose
     * resolution depends on the enclosing class. Annotations whose type is not on the
     * annotation-processor classpath are silently skipped.
     *
     * <p>A failure to resolve is memoised too, as a null value: {@code computeIfAbsent} does not
     * record a null result, so an unresolvable record would be rebuilt on every one of its
     * occurrences -- rethrowing and refilling a stack trace that is immediately discarded, and
     * re-reporting {@code createAnnotationMirrorNoCache}'s warning once per occurrence rather than
     * once per record. Nothing in the annotated JDK or in the built-in stub files is unresolvable
     * today: the JDK-internal {@code @DefinedBy}, {@code @IntrinsicCandidate}, and
     * {@code @CallerSensitive} all resolve through {@code Elements.getTypeElement} even though
     * their packages are not exported. So this costs one extra {@code containsKey} on a path
     * nothing currently takes; it is here so the memoisation is not silently wrong for the first
     * annotation that does fail.
     *
     * @param ar the structural annotation record to deserialize
     * @param enclosingClassName the fully-qualified name of the enclosing class
     * @param atypeFactory the type factory of the currently-running checker
     * @param data the complete binary stub data, providing the string pool
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return the resolved annotation mirror, or {@code null} if it cannot be resolved
     */
    private static @Nullable AnnotationMirror getAnnotationMirror(
            BinaryStubData.AnnotationRecord ar,
            String enclosingClassName,
            AnnotatedTypeFactory atypeFactory,
            BinaryStubData data,
            AnnotationFileElementTypes elementTypes) {
        AnnotationFileElementTypes.BinaryStubDataCache cache =
                elementTypes.getBinaryStubDataCache();
        if (cache == null) {
            return createAnnotationMirrorNoCache(
                    ar, enclosingClassName, atypeFactory, data, elementTypes);
        }
        if (ar.hasNameLiteral) {
            Map<String, @Nullable AnnotationMirror> enclosingMap =
                    cache.nameLiteralAnnoCache.get(ar);
            if (enclosingMap == null) {
                enclosingMap = new HashMap<>();
                cache.nameLiteralAnnoCache.put(ar, enclosingMap);
            }
            AnnotationMirror cached = enclosingMap.get(enclosingClassName);
            if (cached != null || enclosingMap.containsKey(enclosingClassName)) {
                return cached;
            }
            AnnotationMirror am =
                    createAnnotationMirrorNoCache(
                            ar, enclosingClassName, atypeFactory, data, elementTypes);
            enclosingMap.put(enclosingClassName, am);
            return am;
        }
        // Not computeIfAbsent: it does not record a null result, so an unresolvable annotation
        // would be recomputed -- and rethrow -- on every one of its occurrences. One map lookup on
        // the hot (resolved) path; the containsKey call is reached only for a null value.
        AnnotationMirror cached = cache.annoCache.get(ar);
        if (cached != null || cache.annoCache.containsKey(ar)) {
            return cached;
        }
        AnnotationMirror am =
                createAnnotationMirrorNoCache(
                        ar, enclosingClassName, atypeFactory, data, elementTypes);
        cache.annoCache.put(ar, am);
        return am;
    }

    /**
     * Dispatches a scalar annotation-member value to the appropriate {@link
     * AnnotationBuilder#setValue} overload.
     *
     * <p>{@code TypeMirror} (erase/box special-casing) and {@code VariableElement} (exact enum
     * enclosing-element match, bypassing {@code checkSubtype}) have dedicated {@code
     * AnnotationBuilder} overloads with real logic and are kept as explicit branches. Every other
     * supported type is a pure delegation on the {@code AnnotationBuilder} side to the generic
     * {@link AnnotationBuilder#setValue(CharSequence, Object)} overload, so this method calls that
     * overload directly rather than re-deriving the dispatch that {@code AnnotationBuilder} already
     * performs.
     *
     * @param builder the annotation builder to dispatch the value to
     * @param name the annotation element name
     * @param val the value to dispatch; must be a type handled by {@link
     *     AnnotationBuilder#setValue}
     */
    static void dispatchSetValue(AnnotationBuilder builder, String name, Object val) {
        if (val instanceof TypeMirror) {
            builder.setValue(name, (TypeMirror) val);
        } else if (val instanceof VariableElement) {
            builder.setValue(name, (VariableElement) val);
        } else if (val instanceof Boolean
                || val instanceof Byte
                || val instanceof Character
                || val instanceof Double
                || val instanceof Float
                || val instanceof Integer
                || val instanceof Long
                || val instanceof Short
                || val instanceof String
                || val instanceof AnnotationMirror) {
            builder.setValue(name, val);
        }
    }

    /**
     * Resolves a single structural value item, converting it to the expected element type where
     * necessary.
     *
     * @param val the value object to resolve
     * @param expectedKind the expected type kind of the annotation member (for an array member, the
     *     kind of its component type)
     * @param enclosingClassName the fully-qualified name of the enclosing class
     * @param atypeFactory the type factory of the currently-running checker
     * @param data the complete binary stub data, providing the string pool
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return the resolved object representing the annotation value, or {@code null} if it cannot
     *     be resolved
     */
    private static Object resolveSingleValue(
            Object val,
            TypeKind expectedKind,
            String enclosingClassName,
            AnnotatedTypeFactory atypeFactory,
            BinaryStubData data,
            AnnotationFileElementTypes elementTypes) {
        ProcessingEnvironment env = atypeFactory.getProcessingEnv();
        if (val instanceof Boolean || val instanceof String) {
            return val;
        } else if (val instanceof Character || val instanceof Number) {
            // The writer stores every integral literal as a long and every floating-point literal
            // as a double; convert to the kind the annotation member declares.
            return coerceToKind(val, expectedKind);
        } else if (val instanceof BinaryStubData.ClassLiteralValue) {
            String fqName = ((BinaryStubData.ClassLiteralValue) val).className;
            AnnotationFileElementTypes.BinaryStubDataCache cache =
                    elementTypes.getBinaryStubDataCache();
            if (cache != null) {
                if (cache.resolvedClassTypesCache.containsKey(fqName)) {
                    return cache.resolvedClassTypesCache.get(fqName);
                }
            }
            @SuppressWarnings("signature:argument.type.incompatible") // fqName is read from the
            // binary stub's string pool, which BinaryStubWriter populates only with
            // fully-qualified names
            TypeElement te = env.getElementUtils().getTypeElement(fqName);
            TypeMirror type = te == null ? null : te.asType();
            if (cache != null) {
                cache.resolvedClassTypesCache.put(fqName, type);
            }
            return type;
        } else if (val instanceof BinaryStubData.EnumConstantValue
                || val instanceof BinaryStubData.NameLiteralValue) {
            // An enum constant is the element itself; a constant field is its value, as in
            // AnnotationFileParser#getValueOfExpressionInAnnotation.
            Object resolved = resolveVariable(val, enclosingClassName, env, elementTypes);
            return resolved == null ? null : coerceToKind(resolved, expectedKind);
        } else if (val instanceof BinaryStubData.OperationValue) {
            Object constant = evaluateConstant(val, enclosingClassName, env, elementTypes);
            return constant == null ? null : coerceToKind(constant, expectedKind);
        } else if (val instanceof BinaryStubData.AnnotationRecord) {
            return getAnnotationMirror(
                    (BinaryStubData.AnnotationRecord) val,
                    enclosingClassName,
                    atypeFactory,
                    data,
                    elementTypes);
        }
        return null;
    }

    /**
     * Returns the value of a constant expression in an annotation value, computed by {@link
     * AnnotationConstants} exactly as {@code AnnotationFileParser#evaluateConstant} computes it
     * from the text.
     *
     * @param val a literal value, a reference to a constant, or an {@link
     *     BinaryStubData.OperationValue}
     * @param enclosingClassName the fully-qualified name of the enclosing class, or null
     * @param env the processing environment
     * @param elementTypes per-factory state including the resolved-value caches
     * @return the value, or null if it is not a constant
     */
    private static @Nullable Object evaluateConstant(
            Object val,
            @Nullable String enclosingClassName,
            ProcessingEnvironment env,
            AnnotationFileElementTypes elementTypes) {
        if (val instanceof Boolean
                || val instanceof String
                || val instanceof Character
                || val instanceof Number) {
            return val;
        } else if (val instanceof BinaryStubData.EnumConstantValue
                || val instanceof BinaryStubData.NameLiteralValue) {
            Object resolved = resolveVariable(val, enclosingClassName, env, elementTypes);
            // An enum constant is not a constant expression.
            return resolved instanceof VariableElement ? null : resolved;
        } else if (!(val instanceof BinaryStubData.OperationValue)) {
            return null;
        }
        BinaryStubData.OperationValue op = (BinaryStubData.OperationValue) val;
        Object[] operands = new Object[op.operands.length];
        for (int i = 0; i < operands.length; i++) {
            operands[i] = evaluateConstant(op.operands[i], enclosingClassName, env, elementTypes);
            if (operands[i] == null) {
                return null;
            }
        }
        switch (op.kind) {
            case 'u':
                return AnnotationConstants.unary(op.operator, operands[0]);
            case 'b':
                return AnnotationConstants.binary(op.operator, operands[0], operands[1]);
            case '?':
                return AnnotationConstants.conditional(operands[0], operands[1], operands[2]);
            case 'x':
                return AnnotationConstants.cast(op.operator, operands[0]);
            default:
                return null;
        }
    }

    /**
     * Resolves a reference to an enum constant or a constant field: a qualified name ({@link
     * BinaryStubData.EnumConstantValue}) or a simple name ({@link
     * BinaryStubData.NameLiteralValue}).
     *
     * @param val the reference
     * @param enclosingClassName the fully-qualified name of the enclosing class, or null
     * @param env the processing environment
     * @param elementTypes per-factory state including the resolved-value caches
     * @return the enum constant's element, the constant field's value, or null if the reference
     *     does not resolve to either
     */
    private static @Nullable Object resolveVariable(
            Object val,
            @Nullable String enclosingClassName,
            ProcessingEnvironment env,
            AnnotationFileElementTypes elementTypes) {
        if (val instanceof BinaryStubData.NameLiteralValue) {
            // Not cached: the result depends on the enclosing class and on the stub file's
            // imports, and a simple name is rare enough not to need it.
            BinaryStubData.NameLiteralValue nv = (BinaryStubData.NameLiteralValue) val;
            @SuppressWarnings("signature:argument.type.incompatible") // read from the string
            // pool, which BinaryStubWriter populates only with fully-qualified names
            TypeElement enclosing =
                    enclosingClassName == null
                            ? null
                            : env.getElementUtils().getTypeElement(enclosingClassName);
            return enumConstantOrValue(
                    AnnotationConstants.findConstant(
                            nv.name, enclosing, nv.candidateClasses, env.getElementUtils()));
        }
        // Despite the name, the writer tags every FieldAccessExpr this way (see
        // BinaryStubWriter#writeValue), so the referenced member need not be an enum constant:
        // e.g. "@IntRange(to = Integer.MAX_VALUE)" refers to a plain static final field.
        BinaryStubData.EnumConstantValue ev = (BinaryStubData.EnumConstantValue) val;
        AnnotationFileElementTypes.BinaryStubDataCache cache =
                elementTypes.getBinaryStubDataCache();
        if (cache != null) {
            Map<String, Object> innerCache = cache.resolvedConstantsCache.get(ev.enumClassName);
            if (innerCache != null && innerCache.containsKey(ev.constantName)) {
                return innerCache.get(ev.constantName);
            }
        }

        @SuppressWarnings("signature:argument.type.incompatible") // ev.enumClassName is read
        // from the binary stub's string pool, which BinaryStubWriter populates only with
        // fully-qualified names
        TypeElement type = env.getElementUtils().getTypeElement(ev.enumClassName);
        Object resolved =
                type == null
                        ? null
                        : enumConstantOrValue(
                                AnnotationConstants.findField(
                                        type, ev.constantName, env.getElementUtils(), false));

        if (cache != null) {
            cache.resolvedConstantsCache
                    .computeIfAbsent(ev.enumClassName, k -> new HashMap<>())
                    .put(ev.constantName, resolved);
        }
        return resolved;
    }

    /**
     * Returns the value that a reference to {@code field} has in an annotation: the element of an
     * enum constant, or the value of a constant field.
     *
     * @param field the referenced field or enum constant, or null if the reference did not resolve
     * @return the enum constant's element, the field's constant value, or null if {@code field} is
     *     null or not a constant
     */
    private static @Nullable Object enumConstantOrValue(@Nullable VariableElement field) {
        if (field == null) {
            return null;
        }
        return field.getKind() == ElementKind.ENUM_CONSTANT ? field : field.getConstantValue();
    }

    /**
     * Resolves a structural annotation member value and adds it to the annotation builder.
     *
     * @param builder the annotation builder to add the value to
     * @param name the member element name
     * @param val the serialized value object
     * @param enclosingClassName the fully-qualified name of the enclosing class
     * @param atypeFactory the type factory of the currently-running checker
     * @param data the complete binary stub data, providing the string pool
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return true if the value was added; false if it, or one of its array elements, could not be
     *     resolved, in which case nothing was added
     * @throws BugInCF if the annotation type declares no member named {@code name}, or if the
     *     resolved value does not fit that member's declared type
     */
    @SuppressWarnings("unchecked")
    private static boolean addValueToBuilder(
            AnnotationBuilder builder,
            String name,
            Object val,
            String enclosingClassName,
            AnnotatedTypeFactory atypeFactory,
            BinaryStubData data,
            AnnotationFileElementTypes elementTypes) {
        // findElement throws BugInCF if the annotation type declares no such member, which the
        // caller turns into a skipped annotation. Letting it escape here rather than catching it
        // loses nothing: every path below reaches AnnotationBuilder.setValue, whose own
        // findElement call would throw the same exception a moment later.
        ExecutableElement elem = builder.findElement(name);
        TypeMirror returnType = elem.getReturnType();
        boolean isArray = returnType.getKind() == TypeKind.ARRAY;
        TypeKind expectedKind =
                isArray
                        ? ((ArrayType) returnType).getComponentType().getKind()
                        : returnType.getKind();

        if (val instanceof List) {
            if (!isArray) {
                return false;
            }
            List<Object> rawList = (List<Object>) val;
            List<Object> resolvedList = new ArrayList<>(rawList.size());
            for (Object item : rawList) {
                Object resolved =
                        resolveSingleValue(
                                item,
                                expectedKind,
                                enclosingClassName,
                                atypeFactory,
                                data,
                                elementTypes);
                if (resolved == null) {
                    // AnnotationFileParser#builderAddElement fails on any unresolvable element
                    // and drops the whole annotation; it never builds a shorter array.
                    return false;
                }
                resolvedList.add(resolved);
            }
            builder.setValue(name, resolvedList);
            return true;
        }
        Object resolved =
                resolveSingleValue(
                        val, expectedKind, enclosingClassName, atypeFactory, data, elementTypes);
        if (resolved == null) {
            return false;
        }
        if (isArray) {
            // A single value for an array member denotes a one-element array.
            builder.setValue(name, Collections.singletonList(resolved));
        } else {
            dispatchSetValue(builder, name, resolved);
        }
        return true;
    }

    /**
     * Converts a numeric or character annotation-member value to the primitive kind the member
     * declares, mirroring {@code AnnotationFileParser.convert} (which the text parser applies to
     * every integer, long, and character literal, and to every resolved numeric constant).
     *
     * <p>Both of this method's callers need every primitive kind handled, including {@code FLOAT}
     * and {@code DOUBLE}. Widening an integral literal to a floating-point member is ordinary Java
     * ({@code @Anno(0)} for {@code double value();}), and the writer records that {@code 0} as a
     * long; returning it unconverted makes {@code AnnotationBuilder.setValue} reject an {@code
     * Integer} where a {@code Double} is expected, which {@code createAnnotationMirrorNoCache}
     * turns into a silently dropped annotation. The same applies to a character literal or constant
     * used for a numeric member ({@code @Anno('a')} for {@code int value();}), which the text
     * parser converts through {@code (int) charValue}.
     *
     * <p>A value whose kind this method does not convert (e.g. a {@code String} constant, or a
     * numeric value for a member whose kind could not be determined) is returned unchanged.
     *
     * @param value the raw value: a {@code Character}, or a {@code Number} as recorded by the
     *     writer or read from a resolved constant field
     * @param expectedKind the type kind of the annotation member (for an array member, of its
     *     component type)
     * @return the converted value, or {@code value} itself if no conversion applies
     */
    static Object coerceToKind(Object value, TypeKind expectedKind) {
        Number number;
        if (value instanceof Character) {
            number = (int) ((Character) value).charValue();
        } else if (value instanceof Number) {
            number = (Number) value;
        } else {
            return value;
        }
        switch (expectedKind) {
            case BYTE:
                return number.byteValue();
            case SHORT:
                return number.shortValue();
            case INT:
                return number.intValue();
            case LONG:
                return number.longValue();
            case CHAR:
                return (char) number.longValue();
            case FLOAT:
                return number.floatValue();
            case DOUBLE:
                return number.doubleValue();
            default:
                // The member's kind is not a numeric primitive -- e.g. it could not be determined
                // (TypeKind.NONE, see addValueToBuilder). Leave the value alone; setValue will
                // reject it and the annotation is skipped, as before.
                return value;
        }
    }

    /**
     * Creates an AnnotationMirror structurally, bypassing the annotation cache.
     *
     * @param ar the structural annotation record to deserialize
     * @param enclosingClassName the fully-qualified name of the enclosing class
     * @param atypeFactory the type factory of the currently-running checker
     * @param data the complete binary stub data, providing the string pool
     * @param elementTypes per-factory state including the annotation mirror cache
     * @return the resolved annotation mirror, or {@code null} if it cannot be resolved
     */
    private static @Nullable AnnotationMirror createAnnotationMirrorNoCache(
            BinaryStubData.AnnotationRecord ar,
            String enclosingClassName,
            AnnotatedTypeFactory atypeFactory,
            BinaryStubData data,
            AnnotationFileElementTypes elementTypes) {
        String fqn = data.stringPool[ar.nameIndex];
        AnnotationBuilder builder;
        try {
            @SuppressWarnings("signature:argument.type.incompatible") // fqn is read from the
            // binary stub's string pool, which BinaryStubWriter populates only with
            // fully-qualified names
            AnnotationBuilder b = new AnnotationBuilder(atypeFactory.getProcessingEnv(), fqn);
            builder = b;
        } catch (UserError e) {
            // The annotation's type is not on the annotation-processor classpath -- e.g. a
            // JDK-internal annotation such as @DefinedBy, which the annotated JDK's stub sources
            // carry but no checker can see. AnnotationBuilder's constructor is the only place this
            // is detected, and it is the sole expected failure of this method: skip the annotation
            // silently, matching AnnotationFileParser.
            return null;
        }

        try {
            for (Map.Entry<Integer, Object> entry : ar.elementValues.entrySet()) {
                String memberName = data.stringPool[entry.getKey()];
                if (!addValueToBuilder(
                        builder,
                        memberName,
                        entry.getValue(),
                        enclosingClassName,
                        atypeFactory,
                        data,
                        elementTypes)) {
                    // A value the writer recorded does not resolve here, e.g. a constant of a
                    // class that is not on the classpath. AnnotationFileParser#getAnnotation
                    // drops the whole annotation in that case, with a warning for a -Astubs file.
                    elementTypes.warnUnresolvedBinaryStubValue(fqn, memberName);
                    return null;
                }
            }
            return builder.build();
        } catch (BugInCF e) {
            // The annotation's type resolved, but one of its element values did not fit the
            // member it was written for -- a bug in this class or in BinaryStubWriter, not a
            // condition a stub file can legitimately produce. Skip the annotation rather than
            // aborting the compilation, but say so: the previous catch of every Exception made
            // such a bug indistinguishable from the expected UserError above, and hid a reader
            // that could not widen an integral literal to a floating-point member. Anything other
            // than a BugInCF (a NullPointerException, say) is a defect with no recovery story and
            // now propagates.
            atypeFactory
                    .getChecker()
                    .message(
                            Diagnostic.Kind.WARNING,
                            "Binary stub: could not build @"
                                    + fqn
                                    + (enclosingClassName == null
                                            ? ""
                                            : " in " + enclosingClassName)
                                    + "; skipping it. This is a Checker Framework bug: "
                                    + e.getMessage());
            return null;
        }
    }
}
