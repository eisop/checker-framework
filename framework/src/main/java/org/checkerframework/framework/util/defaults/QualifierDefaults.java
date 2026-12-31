package org.checkerframework.framework.util.defaults;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeParameterTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.ProgrammaticDefaultLocations;
import org.checkerframework.framework.qual.TargetLocations;
import org.checkerframework.framework.qual.TypeUseLocation;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.visitor.AnnotatedTypeScanner;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.InternalUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypeSystemError;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.StringsPlume;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Elements;
import javax.tools.Diagnostic;

/**
 * Determines the default qualifiers on a type. Default qualifiers are specified via the {@link
 * org.checkerframework.framework.qual.DefaultQualifier} annotation.
 *
 * <p>Type variable uses have two possible defaults. If flow sensitive type refinement is enabled,
 * unannotated top-level type variable uses receive the same default as local variables. All other
 * type variable uses are defaulted using the {@code TYPE_VARIABLE_USE} default.
 *
 * <pre>{@code
 * <T> void method(USE T tIn) {
 *     LOCAL T t = tIn;
 * }
 * }</pre>
 *
 * The parameter {@code tIn} will be defaulted using the {@code TYPE_VARIABLE_USE} default. The
 * local variable {@code t} will be defaulted using the {@code LOCAL_VARIABLE} default, in order to
 * allow dataflow to refine {@code T}.
 *
 * @see org.checkerframework.framework.qual.DefaultQualifier
 */
public class QualifierDefaults {

    // TODO add visitor state to get the default annotations from the top down?
    // TODO apply from package elements also
    // TODO try to remove some dependencies (e.g. on factory)

    /** Element utilities to use. */
    private final Elements elements;

    /** The value() element/field of a @DefaultQualifier annotation. */
    protected final ExecutableElement defaultQualifierValueElement;

    /** The locations() element/field of a @DefaultQualifier annotation. */
    protected final ExecutableElement defaultQualifierLocationsElement;

    /**
     * The applyToSubpackages() element/field of a @DefaultQualifier annotation. Null if the version
     * of {@code @DefaultQualifier} on the classpath predates this element.
     */
    protected final @Nullable ExecutableElement defaultQualifierApplyToSubpackagesElement;

    /** AnnotatedTypeFactory to use. */
    private final AnnotatedTypeFactory atypeFactory;

    /**
     * Whether {@code -AwarnBytecodeConflicts} was supplied. It makes a conflict among the
     * {@code @DefaultQualifier} annotations on an element read from bytecode a warning; without it
     * such a conflict is silent, since the declaration is not one the user can edit and the set of
     * bytecode elements examined depends on what this compilation happens to touch.
     */
    private final boolean warnBytecodeConflicts;

    /** Defaults for checked code. */
    private final DefaultSet checkedCodeDefaults = new DefaultSet();

    /** Conservative defaults for unchecked code. */
    private final DefaultSet conservativeUncheckedCodeDefaults = new DefaultSet();

    /** Permissive defaults for unchecked code. */
    private final DefaultSet permissiveUncheckedCodeDefaults = new DefaultSet();

    /**
     * Which set of unchecked-code defaults to fold in behind a scope's own defaults. A null mode
     * means checked code, for which only the checked-code defaults apply. At most one of these sets
     * applies to any element.
     */
    private enum UncheckedDefaultsMode {
        /** Unchecked code, defaulted conservatively. */
        CONSERVATIVE,
        /** Unchecked code, defaulted permissively. */
        PERMISSIVE
    }

    /**
     * Cached fused default list for the common case of an empty scope {@link DefaultSet}, checked
     * code (non-conservative). Lazily built by {@link #fusedDefaultsFor}; reset to {@code null}
     * whenever a default changes.
     */
    private @Nullable List<Default> fusedEmptyChecked = null;

    /**
     * Cached fused default list for the common case of an empty scope {@link DefaultSet},
     * conservative (unchecked + checked code defaults). Lazily built; reset whenever a default
     * changes.
     */
    private @Nullable List<Default> fusedEmptyConservative = null;

    /**
     * Cached fused default list for the common case of an empty scope {@link DefaultSet},
     * permissive (unchecked + checked code defaults). Lazily built; reset whenever a default
     * changes.
     */
    private @Nullable List<Default> fusedEmptyPermissive = null;

    /**
     * Memoized fused default lists for non-empty scope {@link DefaultSet}s, checked code
     * (non-conservative), keyed by {@code DefaultSet} identity. See {@link #fusedDefaultsFor}.
     */
    private final IdentityHashMap<DefaultSet, List<Default>> fusedCheckedCache =
            new IdentityHashMap<>();

    /**
     * Memoized fused default lists for non-empty scope {@link DefaultSet}s, conservative, keyed by
     * {@code DefaultSet} identity. See {@link #fusedDefaultsFor}.
     */
    private final IdentityHashMap<DefaultSet, List<Default>> fusedConservativeCache =
            new IdentityHashMap<>();

    /**
     * Memoized fused default lists for non-empty scope {@link DefaultSet}s, permissive, keyed by
     * {@code DefaultSet} identity. See {@link #fusedDefaultsFor}.
     */
    private final IdentityHashMap<DefaultSet, List<Default>> fusedPermissiveCache =
            new IdentityHashMap<>();

    /**
     * Whether any of the six fused-default caches above currently holds an entry. Set when {@link
     * #fusedDefaultsFor} populates a cache (phase 2), cleared by {@link #invalidateFusedDefaults}.
     * Lets default registration (phase 1) skip invalidation entirely.
     */
    private boolean fusedDefaultsCached = false;

    /** Mapping from an Element to the bound type. */
    protected final IdentityHashMap<Element, BoundType> elementToBoundType =
            new IdentityHashMap<>();

    /** Memoization cache for {@link #defaultsAt(Element)}. */
    private final IdentityHashMap<Element, DefaultSet> elementDefaults = new IdentityHashMap<>();

    /**
     * For a package, the defaults it makes available to its own subpackages. This is not {@link
     * #elementDefaults} filtered by {@code applyToSubpackages}; see {@link #propagatingDefaultsAt},
     * which computes and caches this and explains why.
     */
    private final IdentityHashMap<PackageElement, DefaultSet> packagePropagatingDefaults =
            new IdentityHashMap<>();

    /**
     * Defaults added via {@link #addElementDefault} and {@link #addPackageDefault}, tracked
     * separately from the {@link #elementDefaults} memoization cache so that {@link
     * #defaultsAtDirect} can treat a programmatically-added default as part of an element's own
     * direct contribution -- the same way it treats a written {@code @DefaultQualifier} -- rather
     * than it being visible only through {@link #elementDefaults}, which {@link
     * #propagatingDefaultsAt} does not consult (see that method). Without this, a default added on
     * a package would apply to that package's own elements but silently fail to reach any of its
     * subpackages, and adding a default on any element would bypass written annotations and parent
     * defaults.
     */
    private final IdentityHashMap<Element, DefaultSet> programmaticElementDefaults =
            new IdentityHashMap<>();

    /**
     * For each element, the defaults for which {@link #reportConflictingWrittenDefaults} has
     * already issued a {@code conflicting.defaults} error. Keeps a conflict from being reported
     * more than once; see that method.
     */
    private final IdentityHashMap<Element, DefaultSet> reportedConflictingDefaults =
            new IdentityHashMap<>();

    /** CLIMB locations whose standard default is top for a given type system. */
    public static final List<TypeUseLocation> STANDARD_CLIMB_DEFAULTS_TOP =
            Collections.unmodifiableList(
                    Arrays.asList(
                            TypeUseLocation.LOCAL_VARIABLE,
                            TypeUseLocation.RESOURCE_VARIABLE,
                            TypeUseLocation.EXCEPTION_PARAMETER,
                            TypeUseLocation.IMPLICIT_UPPER_BOUND));

    /** CLIMB locations whose standard default is bottom for a given type system. */
    public static final List<TypeUseLocation> STANDARD_CLIMB_DEFAULTS_BOTTOM =
            Collections.unmodifiableList(Arrays.asList(TypeUseLocation.IMPLICIT_LOWER_BOUND));

    /** List of TypeUseLocations that are valid for unchecked code defaults. */
    private static final List<TypeUseLocation> validUncheckedCodeDefaultLocations =
            Collections.unmodifiableList(
                    Arrays.asList(
                            TypeUseLocation.FIELD,
                            TypeUseLocation.PARAMETER,
                            TypeUseLocation.RETURN,
                            TypeUseLocation.RECEIVER,
                            TypeUseLocation.UPPER_BOUND,
                            TypeUseLocation.LOWER_BOUND,
                            TypeUseLocation.OTHERWISE,
                            TypeUseLocation.ALL));

    /** Conservative unchecked default locations that should be top. */
    // Fields are defaulted to top so that warnings are issued at field reads, which we believe are
    // more common than field writes. Future work is to specify different defaults for field reads
    // and field writes.  (When a field is written to, its type should be bottom.)
    // This is the root cause of https://github.com/eisop/checker-framework/issues/1358 : because
    // TypeUseLocation.FIELD does not distinguish reads from writes, a field write under
    // conservative defaults is unsoundly checked against the same (read-oriented) top default as a
    // field read, instead of requiring the bottom qualifier.
    // GenericAnnotatedTypeFactory#isComputingAnnotatedTypeMirrorOfLhs() is reachable while
    // defaulting a field write (getAnnotatedTypeLhs disables caching, so defaults are reapplied),
    // but a sound fix needs a separate write-variant of the unchecked FIELD default rather than
    // flipping any top FIELD default to bottom: an explicit @DefaultQualifier(locations=FIELD) must
    // still apply to writes. See the issue for discussion.
    public static final List<TypeUseLocation> CONSERVATIVE_UNCHECKED_DEFAULTS_TOP =
            Collections.unmodifiableList(
                    Arrays.asList(
                            TypeUseLocation.RETURN,
                            TypeUseLocation.FIELD,
                            TypeUseLocation.UPPER_BOUND));

    /** Conservative unchecked default locations that should be bottom. */
    public static final List<TypeUseLocation> CONSERVATIVE_UNCHECKED_DEFAULTS_BOTTOM =
            Collections.unmodifiableList(
                    Arrays.asList(TypeUseLocation.PARAMETER, TypeUseLocation.LOWER_BOUND));

    /**
     * Permissive unchecked default locations that should be top. These are the mirror image of
     * {@link #CONSERVATIVE_UNCHECKED_DEFAULTS_TOP}: a call into unchecked code may pass anything,
     * so its parameters are assumed to accept anything.
     */
    public static final List<TypeUseLocation> PERMISSIVE_UNCHECKED_DEFAULTS_TOP =
            Collections.unmodifiableList(
                    Arrays.asList(TypeUseLocation.PARAMETER, TypeUseLocation.UPPER_BOUND));

    /**
     * Permissive unchecked default locations that should be bottom. A value obtained from unchecked
     * code is assumed to satisfy any requirement, so no error is issued at its use.
     */
    public static final List<TypeUseLocation> PERMISSIVE_UNCHECKED_DEFAULTS_BOTTOM =
            Collections.unmodifiableList(
                    Arrays.asList(
                            TypeUseLocation.RETURN,
                            TypeUseLocation.FIELD,
                            TypeUseLocation.LOWER_BOUND));

    /** True if permissive defaults should be used in unannotated source code. */
    private final boolean usePermissiveDefaultsSource;

    /** True if permissive defaults should be used for unannotated bytecode. */
    private final boolean usePermissiveDefaultsBytecode;

    /** True if conservative defaults should be used in unannotated source code. */
    private final boolean useConservativeDefaultsSource;

    /** True if conservative defaults should be used for bytecode. */
    private final boolean useConservativeDefaultsBytecode;

    /**
     * Returns an array of locations that are valid for the unchecked value defaults. These are
     * simply by syntax, since an entire file is typechecked, it is not possible for local variables
     * to be unchecked.
     */
    public static List<TypeUseLocation> validLocationsForUncheckedCodeDefaults() {
        return validUncheckedCodeDefaultLocations;
    }

    /**
     * @param elements interface to Element data in the current processing environment
     * @param atypeFactory an annotation factory, used to get annotations by name
     */
    public QualifierDefaults(Elements elements, AnnotatedTypeFactory atypeFactory) {
        this.elements = elements;
        this.atypeFactory = atypeFactory;
        this.warnBytecodeConflicts =
                atypeFactory.getChecker().getBooleanOption("warnBytecodeConflicts");
        this.useConservativeDefaultsBytecode =
                atypeFactory.getChecker().useConservativeDefault("bytecode");
        this.useConservativeDefaultsSource =
                atypeFactory.getChecker().useConservativeDefault("source");
        this.usePermissiveDefaultsSource = atypeFactory.getChecker().usePermissiveDefault("source");
        this.usePermissiveDefaultsBytecode =
                atypeFactory.getChecker().usePermissiveDefault("bytecode");
        ProcessingEnvironment processingEnv = atypeFactory.getProcessingEnv();
        this.defaultQualifierValueElement =
                TreeUtils.getMethod(DefaultQualifier.class, "value", 0, processingEnv);
        this.defaultQualifierLocationsElement =
                TreeUtils.getMethod(DefaultQualifier.class, "locations", 0, processingEnv);
        this.defaultQualifierApplyToSubpackagesElement =
                TreeUtils.getMethodOrNull(
                        DefaultQualifier.class, "applyToSubpackages", 0, processingEnv);
        if (this.defaultQualifierApplyToSubpackagesElement == null) {
            atypeFactory
                    .getChecker()
                    .message(
                            Diagnostic.Kind.NOTE,
                            "The @DefaultQualifier annotation on the classpath does not define the"
                                    + " applyToSubpackages element; package defaults will apply to"
                                    + " subpackages. Use the EISOP checker-qual artifact to control this"
                                    + " behavior.");
        }
    }

    @Override
    public String toString() {
        // displays the checked and unchecked code defaults
        return StringsPlume.joinLines(
                "Checked code defaults: ",
                StringsPlume.joinLines(checkedCodeDefaults),
                "Conservative unchecked code defaults: ",
                StringsPlume.joinLines(conservativeUncheckedCodeDefaults),
                "Permissive unchecked code defaults: ",
                StringsPlume.joinLines(permissiveUncheckedCodeDefaults),
                "useConservativeDefaultsSource: " + useConservativeDefaultsSource,
                "useConservativeDefaultsBytecode: " + useConservativeDefaultsBytecode,
                "usePermissiveDefaultsSource: " + usePermissiveDefaultsSource,
                "usePermissiveDefaultsBytecode: " + usePermissiveDefaultsBytecode);
    }

    /**
     * Check that a default with TypeUseLocation OTHERWISE or ALL is specified.
     *
     * @return true if we found a Default with location OTHERWISE or ALL
     */
    public boolean hasDefaultsForCheckedCode() {
        for (Default def : checkedCodeDefaults) {
            if (def.location == TypeUseLocation.OTHERWISE || def.location == TypeUseLocation.ALL) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the unchecked-code defaults for a mode.
     *
     * @param mode the unchecked defaulting mode
     * @return the mode's unchecked-code defaults
     */
    private DefaultSet defaultsFor(UncheckedDefaultsMode mode) {
        switch (mode) {
            case CONSERVATIVE:
                return conservativeUncheckedCodeDefaults;
            case PERMISSIVE:
                return permissiveUncheckedCodeDefaults;
        }
        throw new BugInCF("Unhandled unchecked defaults mode: " + mode);
    }

    /**
     * Adds the defaults for unchecked code of each mode the command-line options enable: {@link
     * #addConservativeDefaultsForUncheckedCode} and {@link #addPermissiveDefaultsForUncheckedCode}.
     */
    public void addUncheckedStandardDefaults() {
        if (useConservativeDefaultsSource || useConservativeDefaultsBytecode) {
            addConservativeDefaultsForUncheckedCode();
        }
        if (usePermissiveDefaultsSource || usePermissiveDefaultsBytecode) {
            addPermissiveDefaultsForUncheckedCode();
        }
    }

    /**
     * Adds the conservative defaults for unchecked code, which {@code
     * -AuseConservativeDefaultsForUncheckedCode} (e.g., with {@code source} or {@code bytecode})
     * enables: the top qualifier at {@link #CONSERVATIVE_UNCHECKED_DEFAULTS_TOP} and the bottom
     * qualifier at {@link #CONSERVATIVE_UNCHECKED_DEFAULTS_BOTTOM}, at each location the checker
     * has not already given a conservative default. To add a checker-specific default instead, use
     * {@link #addConservativeUncheckedCodeDefault}.
     */
    public void addConservativeDefaultsForUncheckedCode() {
        addDefaultsForUncheckedCode(
                UncheckedDefaultsMode.CONSERVATIVE,
                CONSERVATIVE_UNCHECKED_DEFAULTS_TOP,
                CONSERVATIVE_UNCHECKED_DEFAULTS_BOTTOM);
    }

    /**
     * Adds the permissive defaults for unchecked code, which {@code
     * -AusePermissiveDefaultsForUncheckedCode} (e.g., with {@code source} or {@code bytecode})
     * enables: the top qualifier at {@link #PERMISSIVE_UNCHECKED_DEFAULTS_TOP} and the bottom
     * qualifier at {@link #PERMISSIVE_UNCHECKED_DEFAULTS_BOTTOM}, at each location the checker has
     * not already given a permissive default. To add a checker-specific default instead, use {@link
     * #addPermissiveUncheckedCodeDefault}.
     */
    public void addPermissiveDefaultsForUncheckedCode() {
        addDefaultsForUncheckedCode(
                UncheckedDefaultsMode.PERMISSIVE,
                PERMISSIVE_UNCHECKED_DEFAULTS_TOP,
                PERMISSIVE_UNCHECKED_DEFAULTS_BOTTOM);
    }

    /**
     * Adds a mode's defaults for unchecked code: the top qualifiers at {@code topLocations} and the
     * bottom qualifiers at {@code bottomLocations}.
     *
     * @param mode the unchecked defaulting mode
     * @param topLocations locations that should default to top
     * @param bottomLocations locations that should default to bottom
     */
    private void addDefaultsForUncheckedCode(
            UncheckedDefaultsMode mode,
            List<TypeUseLocation> topLocations,
            List<TypeUseLocation> bottomLocations) {
        QualifierHierarchy qualHierarchy = this.atypeFactory.getQualifierHierarchy();
        addDefaultsForUncheckedCodeAtLocations(
                mode, qualHierarchy.getTopAnnotations(), topLocations);
        addDefaultsForUncheckedCodeAtLocations(
                mode, qualHierarchy.getBottomAnnotations(), bottomLocations);
    }

    /**
     * Adds a mode's default for unchecked code for each of the given qualifiers at each of the
     * given locations. Skips a location that already has a default in the qualifier's hierarchy and
     * a location that the qualifier's {@link TargetLocations} or {@link
     * ProgrammaticDefaultLocations} forbids.
     *
     * @param mode the unchecked defaulting mode
     * @param qualifiers qualifiers to add as defaults
     * @param locations locations for the defaults
     */
    private void addDefaultsForUncheckedCodeAtLocations(
            UncheckedDefaultsMode mode,
            AnnotationMirrorSet qualifiers,
            List<TypeUseLocation> locations) {
        DefaultSet defaults = defaultsFor(mode);
        for (TypeUseLocation location : locations) {
            for (AnnotationMirror qualifier : qualifiers) {
                if (!permittedAtProgrammaticLocation(qualifier, location)) {
                    continue;
                }
                if (conflictsWithExistingDefaults(defaults, qualifier, location)) {
                    continue;
                }
                addUncheckedCodeDefault(mode, qualifier, location);
            }
        }
    }

    /**
     * Does {@code anno}'s {@link TargetLocations} meta-annotation permit it at {@code location}?
     *
     * <p>A qualifier can restrict where it may be written via {@link TargetLocations}. Defaulting a
     * qualifier onto a prohibited location causes type validation errors on code the user did not
     * write.
     *
     * @param anno a qualifier
     * @param location a type use location
     * @return true if {@code anno} may be applied at {@code location}
     */
    public boolean permittedAtLocation(AnnotationMirror anno, TypeUseLocation location) {
        Element qualElt = anno.getAnnotationType().asElement();
        TargetLocations targetLocations = qualElt.getAnnotation(TargetLocations.class);
        // No @TargetLocations means the qualifier may be written on any type use.
        if (targetLocations == null) {
            return true;
        }
        return matchesTargetLocations(targetLocations.value(), location);
    }

    /**
     * Returns true if {@code anno} may be applied at {@code location} as a programmatic default
     * (e.g., via {@link #addCheckedCodeDefault}, {@link #addUncheckedCodeDefault}, {@link
     * #addElementDefault}, or {@link #addPackageDefault}).
     *
     * <p>If {@code anno} carries a {@link ProgrammaticDefaultLocations} meta-annotation, its
     * locations are checked. Otherwise, falls back to {@link #permittedAtLocation(AnnotationMirror,
     * TypeUseLocation)}.
     *
     * <p>A qualifier may explicitly specify its allowed programmatic default locations via {@link
     * ProgrammaticDefaultLocations}. If omitted, top and bottom qualifiers in the qualifier
     * hierarchy are permitted at all locations for programmatic defaults (as the canonical bounds
     * of the lattice), while other qualifiers fall back to {@link #permittedAtLocation}.
     *
     * @param anno the annotation mirror to check
     * @param location the location
     * @return true if {@code anno} may be used as a programmatic default at {@code location}
     */
    public boolean permittedAtProgrammaticLocation(
            AnnotationMirror anno, TypeUseLocation location) {
        Element qualElt = anno.getAnnotationType().asElement();
        ProgrammaticDefaultLocations progLocations =
                qualElt.getAnnotation(ProgrammaticDefaultLocations.class);
        if (progLocations != null) {
            return matchesTargetLocations(progLocations.value(), location);
        }
        QualifierHierarchy qualHierarchy = this.atypeFactory.getQualifierHierarchy();
        if (qualHierarchy != null && (qualHierarchy.isTop(anno) || qualHierarchy.isBottom(anno))) {
            return true;
        }
        return permittedAtLocation(anno, location);
    }

    /**
     * Returns true if {@code location} matches any of {@code permittedLocations}, taking into
     * account location hierarchies (such as UPPER_BOUND and LOWER_BOUND).
     *
     * @param permittedLocations the permitted locations
     * @param location the location to test
     * @return true if permitted
     */
    private boolean matchesTargetLocations(
            TypeUseLocation[] permittedLocations, TypeUseLocation location) {
        for (TypeUseLocation permitted : permittedLocations) {
            if (permitted == location || permitted == TypeUseLocation.ALL) {
                return true;
            }
            if (permitted == TypeUseLocation.UPPER_BOUND
                    && (location == TypeUseLocation.EXPLICIT_UPPER_BOUND
                            || location == TypeUseLocation.IMPLICIT_UPPER_BOUND
                            || location == TypeUseLocation.EXPLICIT_TYPE_PARAMETER_UPPER_BOUND
                            || location == TypeUseLocation.IMPLICIT_TYPE_PARAMETER_UPPER_BOUND
                            || location == TypeUseLocation.EXPLICIT_WILDCARD_UPPER_BOUND
                            || location == TypeUseLocation.IMPLICIT_WILDCARD_UPPER_BOUND
                            || location == TypeUseLocation.IMPLICIT_WILDCARD_UPPER_BOUND_NO_SUPER
                            || location == TypeUseLocation.IMPLICIT_WILDCARD_UPPER_BOUND_SUPER)) {
                return true;
            }
            if (permitted == TypeUseLocation.LOWER_BOUND
                    && (location == TypeUseLocation.EXPLICIT_LOWER_BOUND
                            || location == TypeUseLocation.IMPLICIT_LOWER_BOUND)) {
                return true;
            }
        }
        return false;
    }

    /** Add standard CLIMB defaults that do not conflict with previously added defaults. */
    public void addClimbStandardDefaults() {
        QualifierHierarchy qualHierarchy = this.atypeFactory.getQualifierHierarchy();
        AnnotationMirrorSet tops = qualHierarchy.getTopAnnotations();
        AnnotationMirrorSet bottoms = qualHierarchy.getBottomAnnotations();

        for (TypeUseLocation loc : STANDARD_CLIMB_DEFAULTS_TOP) {
            for (AnnotationMirror top : tops) {
                if (!conflictsWithExistingDefaults(checkedCodeDefaults, top, loc)) {
                    // Only add standard defaults in locations where a default has not been
                    // specified.
                    addCheckedCodeDefault(top, loc);
                }
            }
        }

        for (TypeUseLocation loc : STANDARD_CLIMB_DEFAULTS_BOTTOM) {
            for (AnnotationMirror bottom : bottoms) {
                if (!conflictsWithExistingDefaults(checkedCodeDefaults, bottom, loc)) {
                    // Only add standard defaults in locations where a default has not been
                    // specified.
                    addCheckedCodeDefault(bottom, loc);
                }
            }
        }
    }

    /**
     * Adds a default annotation for checked code. A programmer may override this by writing the
     * {@code @DefaultQualifier} annotation on an element.
     *
     * <p>A checked-code default applies to all checked code; it is not scoped to a package.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param location the type use location
     */
    public void addCheckedCodeDefault(
            AnnotationMirror absoluteDefaultAnno, TypeUseLocation location) {
        if (!permittedAtProgrammaticLocation(absoluteDefaultAnno, location)) {
            throw new TypeSystemError(
                    "The default qualifier %s is not permitted at location %s by its @TargetLocations or @ProgrammaticDefaultLocations meta-annotation.",
                    absoluteDefaultAnno, location);
        }
        Default d = new Default(absoluteDefaultAnno, location, true);
        checkDuplicates(checkedCodeDefaults, d);
        checkedCodeDefaults.add(d);
        invalidateFusedDefaults();
    }

    /**
     * Adds a default annotation for checked code.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param location the type use location
     * @param applyToSubpackages ignored
     * @deprecated {@code applyToSubpackages} has no effect, because a checked-code default is not
     *     scoped to a package. Use {@link #addCheckedCodeDefault(AnnotationMirror,
     *     TypeUseLocation)}, or {@link #addPackageDefault} for a default of one package that need
     *     not apply to its subpackages.
     */
    @Deprecated // 2026-11-19
    public void addCheckedCodeDefault(
            AnnotationMirror absoluteDefaultAnno,
            TypeUseLocation location,
            boolean applyToSubpackages) {
        addCheckedCodeDefault(absoluteDefaultAnno, location);
    }

    /**
     * Add a conservative default annotation for unchecked elements.
     *
     * @param uncheckedDefaultAnno the default annotation mirror
     * @param location the type use location
     */
    public void addConservativeUncheckedCodeDefault(
            AnnotationMirror uncheckedDefaultAnno, TypeUseLocation location) {
        addUncheckedCodeDefault(UncheckedDefaultsMode.CONSERVATIVE, uncheckedDefaultAnno, location);
    }

    /**
     * Add a permissive default annotation for unchecked elements.
     *
     * @param uncheckedDefaultAnno the default annotation mirror
     * @param location the type use location
     */
    public void addPermissiveUncheckedCodeDefault(
            AnnotationMirror uncheckedDefaultAnno, TypeUseLocation location) {
        addUncheckedCodeDefault(UncheckedDefaultsMode.PERMISSIVE, uncheckedDefaultAnno, location);
    }

    /**
     * Adds an unchecked-code default for a mode. Like a checked-code default, it is not scoped to a
     * package.
     *
     * @param mode the unchecked defaulting mode
     * @param uncheckedDefaultAnno the default annotation mirror
     * @param location the type use location
     */
    private void addUncheckedCodeDefault(
            UncheckedDefaultsMode mode,
            AnnotationMirror uncheckedDefaultAnno,
            TypeUseLocation location) {
        if (!permittedAtProgrammaticLocation(uncheckedDefaultAnno, location)) {
            throw new TypeSystemError(
                    "The unchecked code default qualifier %s is not permitted at location %s by its @TargetLocations or @ProgrammaticDefaultLocations meta-annotation.",
                    uncheckedDefaultAnno, location);
        }
        DefaultSet defaults = defaultsFor(mode);
        Default d = new Default(uncheckedDefaultAnno, location, true);
        checkDuplicates(defaults, d);
        checkIsValidUncheckedCodeLocation(uncheckedDefaultAnno, location);
        defaults.add(d);
        invalidateFusedDefaults();
    }

    /**
     * Adds a conservative default annotation for unchecked elements, at each of the given
     * locations.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param locations the type use locations to apply the default to
     */
    public void addConservativeUncheckedCodeDefaults(
            AnnotationMirror absoluteDefaultAnno, TypeUseLocation[] locations) {
        for (TypeUseLocation location : locations) {
            addConservativeUncheckedCodeDefault(absoluteDefaultAnno, location);
        }
    }

    /**
     * Adds a permissive default annotation for unchecked elements, at each of the given locations.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param locations the type use locations to apply the default to
     */
    public void addPermissiveUncheckedCodeDefaults(
            AnnotationMirror absoluteDefaultAnno, TypeUseLocation[] locations) {
        for (TypeUseLocation location : locations) {
            addPermissiveUncheckedCodeDefault(absoluteDefaultAnno, location);
        }
    }

    /**
     * Add an unchecked-code default annotation for unchecked elements.
     *
     * @param uncheckedDefaultAnno the default annotation mirror
     * @param location the type use location
     * @param applyToSubpackages ignored, because an unchecked-code default is not scoped to a
     *     package
     * @deprecated Use {@link #addConservativeUncheckedCodeDefault(AnnotationMirror,
     *     TypeUseLocation)} or {@link #addPermissiveUncheckedCodeDefault(AnnotationMirror,
     *     TypeUseLocation)}.
     */
    @Deprecated // 2026-09-25
    public void addUncheckedCodeDefault(
            AnnotationMirror uncheckedDefaultAnno,
            TypeUseLocation location,
            boolean applyToSubpackages) {
        addConservativeUncheckedCodeDefault(uncheckedDefaultAnno, location);
    }

    /**
     * Add an unchecked-code default annotation for unchecked elements.
     *
     * @param uncheckedDefaultAnno the default annotation mirror
     * @param location the type use location
     * @deprecated Use {@link #addConservativeUncheckedCodeDefault(AnnotationMirror,
     *     TypeUseLocation)} or {@link #addPermissiveUncheckedCodeDefault(AnnotationMirror,
     *     TypeUseLocation)}.
     */
    @Deprecated // 2026-09-25
    public void addUncheckedCodeDefault(
            AnnotationMirror uncheckedDefaultAnno, TypeUseLocation location) {
        addConservativeUncheckedCodeDefault(uncheckedDefaultAnno, location);
    }

    /**
     * Adds an unchecked-code default annotation for unchecked elements, at each of the given
     * locations.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param locations the type use locations to apply the default to
     * @deprecated Use {@link #addConservativeUncheckedCodeDefaults(AnnotationMirror,
     *     TypeUseLocation[])} or {@link #addPermissiveUncheckedCodeDefaults(AnnotationMirror,
     *     TypeUseLocation[])}.
     */
    @Deprecated // 2026-09-25
    public void addUncheckedCodeDefaults(
            AnnotationMirror absoluteDefaultAnno, TypeUseLocation[] locations) {
        addConservativeUncheckedCodeDefaults(absoluteDefaultAnno, locations);
    }

    /**
     * Adds a default annotation, at each of the given locations. A programmer may override it by
     * writing the @DefaultQualifier annotation on an element.
     *
     * @param absoluteDefaultAnno the default annotation mirror
     * @param locations the type use locations to apply the default to
     */
    public void addCheckedCodeDefaults(
            AnnotationMirror absoluteDefaultAnno, TypeUseLocation[] locations) {
        for (TypeUseLocation location : locations) {
            addCheckedCodeDefault(absoluteDefaultAnno, location);
        }
    }

    /**
     * Sets the default annotations for a certain Element.
     *
     * <p>This default is combined with any written {@code @DefaultQualifier} annotations on the
     * element and inherits the defaults of enclosing elements, no matter in which order the
     * defaults of {@code elem}, of its enclosing elements, or of its members were queried while the
     * type factory was being initialized.
     *
     * <p>This is an initialization-time API: it must be called while the type factory is being
     * created, such as from {@link
     * org.checkerframework.framework.type.GenericAnnotatedTypeFactory#createQualifierDefaults} or
     * {@link
     * org.checkerframework.framework.type.GenericAnnotatedTypeFactory#addCheckedCodeDefaults}.
     * Calling it after type checking has begun throws a {@link TypeSystemError}, because types that
     * have already been computed and dataflow results that have already been produced are never
     * recomputed, and diagnostics that have already been issued cannot be retracted, so the new
     * default would apply to some of the program and not to the rest of it.
     *
     * <p>If the registered default conflicts with a {@code @DefaultQualifier} written on {@code
     * elem} -- same {@code location} and same qualifier hierarchy, but a different qualifier --
     * then a {@link TypeSystemError} is thrown later, when {@code elem}'s defaults are computed.
     * Only one qualifier from a hierarchy can be the default for a location, so a type system must
     * not register one that contradicts what a user is permitted to write.
     *
     * <p>A default on a package also applies to its subpackages; use {@link #addPackageDefault} for
     * one that does not.
     *
     * @param elem the scope to set the default within
     * @param elementDefaultAnno the default to set
     * @param location the location to apply the default to
     * @throws TypeSystemError if called after type checking has begun
     */
    public void addElementDefault(
            Element elem, AnnotationMirror elementDefaultAnno, TypeUseLocation location) {
        addProgrammaticElementDefault(
                "addElementDefault", elem, elementDefaultAnno, location, true);
    }

    /**
     * Sets the default annotations for a package, like {@link #addElementDefault}, and says whether
     * the default also applies to the package's subpackages, like the {@code applyToSubpackages}
     * element of {@code @DefaultQualifier}.
     *
     * @param pkg the package to set the default within
     * @param packageDefaultAnno the default to set
     * @param location the location to apply the default to
     * @param applyToSubpackages whether the default also applies to the subpackages of {@code pkg}
     * @throws TypeSystemError if called after type checking has begun
     */
    public void addPackageDefault(
            PackageElement pkg,
            AnnotationMirror packageDefaultAnno,
            TypeUseLocation location,
            boolean applyToSubpackages) {
        addProgrammaticElementDefault(
                "addPackageDefault", pkg, packageDefaultAnno, location, applyToSubpackages);
    }

    /**
     * Implements {@link #addElementDefault} and {@link #addPackageDefault}.
     *
     * @param method the name of the public method that was called, for error messages
     * @param elem the scope to set the default within
     * @param elementDefaultAnno the default to set
     * @param location the location to apply the default to
     * @param applyToSubpackages whether the default also applies to the subpackages of {@code
     *     elem}; true unless {@code elem} is a package
     * @throws TypeSystemError if called after type checking has begun
     */
    private void addProgrammaticElementDefault(
            String method,
            Element elem,
            AnnotationMirror elementDefaultAnno,
            TypeUseLocation location,
            boolean applyToSubpackages) {
        if (!permittedAtProgrammaticLocation(elementDefaultAnno, location)) {
            throw new TypeSystemError(
                    "The default qualifier %s on %s %s is not permitted at location %s by its @TargetLocations or @ProgrammaticDefaultLocations meta-annotation.",
                    elementDefaultAnno, elem.getKind(), elem, location);
        }
        if (atypeFactory.getRoot() != null) {
            // getRoot() is null while the type factory is being constructed and initialized
            // (including while annotation files are parsed) and becomes non-null when the first
            // compilation unit is handed to AnnotatedTypeFactory#setRoot.
            throw new TypeSystemError(
                    "QualifierDefaults.%s(%s, %s, %s) was called after type"
                            + " checking began. Programmatic element defaults must be registered"
                            + " while the type factory is being initialized: already-computed"
                            + " types and already-computed dataflow results are not recomputed"
                            + " and already-issued diagnostics cannot be retracted, so a default"
                            + " added now would apply to only part of the program.",
                    method, elem, elementDefaultAnno, location);
        }
        Default d = new Default(elementDefaultAnno, location, applyToSubpackages);
        DefaultSet progSet = programmaticElementDefaults.get(elem);
        if (progSet != null) {
            checkDuplicates(progSet, d);
        } else {
            progSet = new DefaultSet();
            programmaticElementDefaults.put(elem, progSet);
        }
        progSet.add(d);
        // Clear cached element defaults so subsequent queries recompute and merge with written
        // annotations and enclosing/parent defaults.
        elementDefaults.clear();
        if (elem instanceof PackageElement) {
            // Invalidate cached propagating defaults so subpackage lookups see the new default.
            packagePropagatingDefaults.clear();
        }
        invalidateFusedDefaults();
    }

    /**
     * Throws {@link BugInCF} if {@code location} is not one of {@link
     * #validLocationsForUncheckedCodeDefaults}.
     *
     * @param uncheckedDefaultAnno the unchecked code default annotation, for the error message
     * @param location the location to check
     */
    private void checkIsValidUncheckedCodeLocation(
            AnnotationMirror uncheckedDefaultAnno, TypeUseLocation location) {
        boolean isValidUntypeLocation = false;
        for (TypeUseLocation validLoc : validLocationsForUncheckedCodeDefaults()) {
            if (location == validLoc) {
                isValidUntypeLocation = true;
                break;
            }
        }

        if (!isValidUntypeLocation) {
            throw new BugInCF(
                    "Invalid unchecked code default location: "
                            + location
                            + " -> "
                            + uncheckedDefaultAnno);
        }
    }

    /**
     * Throws {@link BugInCF} if adding {@code newDefault} would conflict with one of {@code
     * previousDefaults}, as {@link #findConflictingDefault} defines conflict: only one qualifier
     * from a hierarchy can be the default for a location.
     *
     * @param previousDefaults the defaults that {@code newDefault} is about to be added to
     * @param newDefault the default to add
     */
    private void checkDuplicates(DefaultSet previousDefaults, Default newDefault) {
        if (conflictsWithExistingDefaults(previousDefaults, newDefault.anno, newDefault.location)) {
            throw new BugInCF(
                    "Only one qualifier from a hierarchy can be the default. Existing: "
                            + previousDefaults
                            + " and new: "
                            + newDefault);
        }
    }

    /**
     * Returns true if there are conflicts with existing defaults.
     *
     * @param previousDefaults the previous defaults
     * @param newAnno the new annotation
     * @param newLoc the location of the type use
     * @return true if there are conflicts with existing defaults
     */
    private boolean conflictsWithExistingDefaults(
            DefaultSet previousDefaults, AnnotationMirror newAnno, TypeUseLocation newLoc) {
        return findConflictingDefault(previousDefaults, newAnno, newLoc) != null;
    }

    /**
     * Reports that {@code newDefault}, from a {@code @DefaultQualifier} that {@code elt} carries,
     * conflicts with {@code conflicting}, which {@code elt} already sets for the same location and
     * qualifier hierarchy.
     *
     * <p>Reports each conflict on an element at most once. {@link #defaultsAtDirect} runs again for
     * an element whenever {@link #elementDefaults} or {@link #packagePropagatingDefaults} has been
     * cleared, and for a package it runs once per caller: {@link #defaultsAt} and {@link
     * #propagatingDefaultsAt} both call it.
     *
     * @param elt the element whose {@code @DefaultQualifier} annotations conflict
     * @param newDefault the default that is discarded because of the conflict
     * @param conflicting the default it conflicts with, which stays in effect
     * @param tree the declaration of {@code elt}, for a declaration in source, which the user can
     *     edit and which gets an error; null for an element read from bytecode, which gets a
     *     warning
     */
    private void reportConflictingWrittenDefaults(
            Element elt, Default newDefault, Default conflicting, @Nullable Tree tree) {
        DefaultSet alreadyReported =
                reportedConflictingDefaults.computeIfAbsent(elt, key -> new DefaultSet());
        if (!alreadyReported.add(newDefault)) {
            return;
        }
        if (tree != null) {
            atypeFactory
                    .getChecker()
                    .reportError(tree, "conflicting.defaults", elt, newDefault, conflicting);
        } else {
            atypeFactory
                    .getChecker()
                    .reportWarning(elt, "conflicting.defaults", elt, newDefault, conflicting);
        }
    }

    /**
     * Checks @DefaultQualifier annotations on {@code elt} for conflicting defaults and for
     * locations prohibited by the qualifier's {@link TargetLocations} meta-annotation.
     *
     * @param elt a declaration in source
     * @param tree the declaration of {@code elt}, on which the diagnostics are reported
     */
    public void checkDefaultQualifiers(Element elt, Tree tree) {
        checkTargetLocations(elt, tree);
        checkConflictingDefaults(elt, tree);
    }

    /**
     * Reports an error for each written @DefaultQualifier annotation on {@code elt} that specifies
     * a {@link TypeUseLocation} prohibited by the qualifier's {@link TargetLocations}
     * meta-annotation.
     *
     * @param elt an element that may carry @DefaultQualifier annotations
     * @param tree the declaration of {@code elt}, on which the errors are reported
     */
    public void checkTargetLocations(Element elt, Tree tree) {
        List<AnnotationMirror> dqAnnos = atypeFactory.getDefaultQualifierAnnotations(elt);
        if (dqAnnos.isEmpty()) {
            return;
        }
        for (AnnotationMirror dq : dqAnnos) {
            @SuppressWarnings("unchecked")
            Name cls = AnnotationUtils.getElementValueClassName(dq, defaultQualifierValueElement);
            AnnotationMirror anno = AnnotationBuilder.fromName(elements, cls);
            if (anno == null) {
                continue;
            }
            anno = atypeFactory.asSupportedQualifier(anno);
            if (anno == null) {
                continue;
            }
            TypeUseLocation[] locations =
                    AnnotationUtils.getElementValueEnumArray(
                            dq,
                            defaultQualifierLocationsElement,
                            TypeUseLocation.class,
                            defaultQualifierValueDefault);
            for (TypeUseLocation loc : locations) {
                if (!permittedAtLocation(anno, loc)) {
                    atypeFactory
                            .getChecker()
                            .reportError(tree, "default.qualifier.prohibited.location", anno, loc);
                }
            }
        }
    }

    /**
     * Reports each pair of {@code elt}'s own written {@code @DefaultQualifier} annotations that set
     * the same {@link TypeUseLocation} in the same qualifier hierarchy to different qualifiers.
     *
     * <p>Called by the visitor for a declaration in source, so that the diagnostic does not depend
     * on whether anything happened to ask for {@code elt}'s defaults: {@link #defaultsAtDirect}
     * runs on a cache miss, and for a package whose {@code package-info.java} is the only file
     * compiled it never runs at all. The winner is decided by source order, as it is there.
     *
     * @param elt a declaration in source
     * @param tree the declaration of {@code elt}, on which the errors are reported
     */
    public void checkConflictingDefaults(Element elt, Tree tree) {
        List<AnnotationMirror> dqAnnos = atypeFactory.getDefaultQualifierAnnotations(elt);
        if (dqAnnos.size() < 2) {
            // A single @DefaultQualifier cannot conflict with itself: its locations are distinct
            // and it names one qualifier.
            return;
        }
        DefaultSet qualifiers = null;
        for (int i = 0, n = dqAnnos.size(); i < n; ++i) {
            DefaultSet p = fromDefaultQualifier(dqAnnos.get(i));
            if (p == null) {
                continue;
            }
            if (qualifiers == null) {
                qualifiers = p;
                continue;
            }
            for (Default d : p) {
                Default conflicting = findConflictingDefault(qualifiers, d.anno, d.location);
                if (conflicting == null) {
                    qualifiers.add(d);
                } else {
                    reportConflictingWrittenDefaults(elt, d, conflicting, tree);
                }
            }
        }
    }

    /**
     * Returns an element of {@code previousDefaults} that conflicts with making {@code newAnno} the
     * default at {@code newLoc}, or null if there is none.
     *
     * <p>Two defaults conflict when they are for the same {@link TypeUseLocation} and the same
     * qualifier hierarchy but are different qualifiers: only one qualifier from a hierarchy can be
     * the default for a location. Two defaults that are the same qualifier are redundant, not
     * conflicting, and are permitted.
     *
     * @param previousDefaults the previous defaults
     * @param newAnno the new annotation
     * @param newLoc the location of the type use
     * @return a conflicting element of {@code previousDefaults}, or null if there is none
     */
    private @Nullable Default findConflictingDefault(
            DefaultSet previousDefaults, AnnotationMirror newAnno, TypeUseLocation newLoc) {
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();

        for (Default previous : previousDefaults) {
            if (!AnnotationUtils.areSame(newAnno, previous.anno) && previous.location == newLoc) {
                AnnotationMirror previousTop = qualHierarchy.getTopAnnotation(previous.anno);
                if (qualHierarchy.isSubtypeQualifiersOnly(newAnno, previousTop)) {
                    return previous;
                }
            }
        }
        return null;
    }

    /**
     * Applies default annotations to a type obtained from an {@link
     * javax.lang.model.element.Element}.
     *
     * @param elt the element from which the type was obtained
     * @param type the type to annotate
     */
    public void annotate(Element elt, AnnotatedTypeMirror type) {
        if (elt != null) {
            switch (elt.getKind()) {
                case FIELD:
                case LOCAL_VARIABLE:
                case PARAMETER:
                case RESOURCE_VARIABLE:
                case EXCEPTION_PARAMETER:
                case ENUM_CONSTANT:
                    String varName = elt.getSimpleName().toString();
                    ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory)
                            .getDefaultForTypeAnnotator()
                            .defaultTypeFromName(type, varName);
                    break;

                case METHOD:
                    String methodName = elt.getSimpleName().toString();
                    AnnotatedTypeMirror returnType =
                            ((AnnotatedExecutableType) type).getReturnType();
                    ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory)
                            .getDefaultForTypeAnnotator()
                            .defaultTypeFromName(returnType, methodName);
                    break;

                default:
                    break;
            }
        }

        applyDefaultsElement(elt, type, false);
    }

    /**
     * Applies default annotations to a type given a {@link com.sun.source.tree.Tree}.
     *
     * @param tree the tree from which the type was obtained
     * @param type the type to annotate
     */
    public void annotate(Tree tree, AnnotatedTypeMirror type) {
        applyDefaults(tree, type);
    }

    /**
     * Determines the nearest enclosing element for a tree by climbing the tree toward the root and
     * obtaining the element for the first declaration (variable, method, or class) that encloses
     * the tree. Initializers of local variables are handled in a special way: within an initializer
     * we look for the DefaultQualifier(s) annotation and keep track of the previously visited tree.
     * TODO: explain the behavior better.
     *
     * @param tree the tree
     * @return the nearest enclosing element for a tree
     */
    private @Nullable Element nearestEnclosingExceptLocal(Tree tree) {
        TreePath path = atypeFactory.getPath(tree);
        if (path == null) {
            return TreeUtils.elementFromTree(tree);
        }

        Tree prev = null;

        for (Tree t : path) {
            switch (TreeUtils.getKindRecordAsClass(t)) {
                case ANNOTATED_TYPE:
                case ANNOTATION:
                    // If the tree is in an annotation, then there is no relevant scope.
                    return null;
                case VARIABLE:
                    VariableTree vtree = (VariableTree) t;
                    ExpressionTree vtreeInit = vtree.getInitializer();
                    @SuppressWarnings("interning:not.interned") // check cached value
                    boolean sameAsPrev = (vtreeInit != null && prev == vtreeInit);
                    if (sameAsPrev) {
                        Element elt = TreeUtils.elementFromDeclaration((VariableTree) t);
                        AnnotationMirror d =
                                atypeFactory.getDeclAnnotation(elt, DefaultQualifier.class);
                        AnnotationMirror ds =
                                atypeFactory.getDeclAnnotation(elt, DefaultQualifier.List.class);

                        if (d == null && ds == null) {
                            break;
                        }
                    }
                    if (prev instanceof ModifiersTree) {
                        // Annotations are modifiers. We do not want to apply the local variable
                        // default to annotations. Without this, test fenum/TestSwitch failed,
                        // because the default for an argument became incompatible with the declared
                        // type.
                        break;
                    }
                    return TreeUtils.elementFromDeclaration((VariableTree) t);
                case METHOD:
                    return TreeUtils.elementFromDeclaration((MethodTree) t);
                case CLASS: // Including RECORD
                case ENUM:
                case INTERFACE:
                case ANNOTATION_TYPE:
                    return TreeUtils.elementFromDeclaration((ClassTree) t);
                default: // Do nothing.
            }
            prev = t;
        }

        return null;
    }

    /**
     * Applies default annotations to a type. A {@link com.sun.source.tree.Tree} determines the
     * appropriate scope for defaults.
     *
     * <p>For instance, if the tree is associated with a declaration (e.g., it's the use of a field,
     * or a method invocation), defaults in the scope of the <i>declaration</i> are used; if the
     * tree is not associated with a declaration (e.g., a typecast), defaults in the scope of the
     * tree are used.
     *
     * @param tree the tree associated with the type
     * @param type the type to which defaults will be applied
     * @see #applyDefaultsElement(javax.lang.model.element.Element,
     *     org.checkerframework.framework.type.AnnotatedTypeMirror,boolean)
     */
    private void applyDefaults(Tree tree, AnnotatedTypeMirror type) {
        // The location to take defaults from.
        Element elt;
        switch (tree.getKind()) {
            case MEMBER_SELECT:
                elt = TreeUtils.elementFromUse((MemberSelectTree) tree);
                break;

            case IDENTIFIER:
                elt = TreeUtils.elementFromUse((IdentifierTree) tree);
                if (ElementUtils.isTypeDeclaration(elt)) {
                    // If the identifier is a type, then use the scope of the tree.
                    elt = nearestEnclosingExceptLocal(tree);
                }
                break;

            case METHOD_INVOCATION:
                elt = TreeUtils.elementFromUse((MethodInvocationTree) tree);
                break;

            // TODO cases for array access, etc. -- every expression tree
            // (The above probably means that we should use defaults in the
            // scope of the declaration of the array.  Is that right?  -MDE)

            default:
                // If no associated symbol was found, use the tree's (lexical) scope.
                elt = nearestEnclosingExceptLocal(tree);
                // elt = nearestEnclosing(tree);
        }
        // System.out.println("applyDefaults on tree " + tree +
        //        " gives elt: " + elt + "(" + elt.getKind() + ")");

        applyDefaultsElement(elt, type, true);
    }

    /** The default {@code value} element for a @DefaultQualifier annotation. */
    private static final TypeUseLocation[] defaultQualifierValueDefault =
            new TypeUseLocation[] {org.checkerframework.framework.qual.TypeUseLocation.ALL};

    /**
     * Create a DefaultSet from a @DefaultQualifier annotation.
     *
     * @param dq a @DefaultQualifier annotation
     * @return a DefaultSet corresponding to the @DefaultQualifier annotation
     */
    private @Nullable DefaultSet fromDefaultQualifier(AnnotationMirror dq) {
        @SuppressWarnings("unchecked")
        Name cls = AnnotationUtils.getElementValueClassName(dq, defaultQualifierValueElement);
        AnnotationMirror anno = AnnotationBuilder.fromName(elements, cls);

        if (anno == null) {
            return null;
        }

        anno = atypeFactory.asSupportedQualifier(anno);
        if (anno == null) {
            return null;
        }

        TypeUseLocation[] locations =
                AnnotationUtils.getElementValueEnumArray(
                        dq,
                        defaultQualifierLocationsElement,
                        TypeUseLocation.class,
                        defaultQualifierValueDefault);
        boolean applyToSubpackages =
                defaultQualifierApplyToSubpackagesElement == null
                        || AnnotationUtils.getElementValue(
                                dq, defaultQualifierApplyToSubpackagesElement, Boolean.class, true);

        DefaultSet ret = new DefaultSet();
        for (TypeUseLocation loc : locations) {
            if (permittedAtLocation(anno, loc)) {
                ret.add(new Default(anno, loc, applyToSubpackages));
            }
        }
        return ret;
    }

    /**
     * Returns the defaults that apply to the given Element, considering defaults from enclosing
     * Elements.
     *
     * @param elt the element
     * @return the defaults
     */
    private DefaultSet defaultsAt(Element elt) {
        if (elt == null) {
            return DefaultSet.EMPTY;
        }

        DefaultSet cached = elementDefaults.get(elt);
        if (cached != null) {
            return cached;
        }

        DefaultSet qualifiers = defaultsAtDirect(elt);
        DefaultSet parentDefaults;
        if (elt.getKind() == ElementKind.PACKAGE) {
            // Not defaultsAt(parent) filtered by applyToSubpackages; see propagatingDefaultsAt.
            PackageElement parent = ElementUtils.parentPackage((PackageElement) elt, elements);
            parentDefaults = propagatingDefaultsAt(parent);
        } else {
            Element parent = elt.getEnclosingElement();
            parentDefaults = defaultsAt(parent);
        }

        if (qualifiers == null || qualifiers.isEmpty()) {
            qualifiers = parentDefaults;
        } else {
            qualifiers = mergeShadowing(qualifiers, parentDefaults);
        }

        if (!qualifiers.isEmpty()) {
            elementDefaults.put(elt, qualifiers);
            return qualifiers;
        } else {
            // Cache a per-element fresh empty DefaultSet (not the shared DefaultSet.EMPTY) so
            // subsequent calls for this element short-circuit on the cache lookup instead of
            // re-walking the entire enclosing-element chain.
            DefaultSet emptyForElt = new DefaultSet();
            elementDefaults.put(elt, emptyForElt);
            return emptyForElt;
        }
    }

    /**
     * Returns the defaults that {@code pkg} makes available to its own subpackages: its own direct
     * defaults with {@code applyToSubpackages = true}, merged with what its parent package makes
     * available to it.
     *
     * <p>This is not {@link #defaultsAt}({@code pkg}) filtered by {@code applyToSubpackages}, which
     * would lose defaults. Shadowing is a statement about one scope: a nearer default that does not
     * itself apply to subpackages wins at {@code pkg} only, so it must not discard the farther
     * default it shadowed there -- deeper packages, where nothing shadows it, still need it. So a
     * default replaces a farther one here only if it too has {@code applyToSubpackages = true}. It
     * still wins at {@code pkg} itself, via {@link #defaultsAt}, which merges {@code pkg}'s own
     * defaults over this method's result.
     *
     * @param pkg a package, or null for no package
     * @return the defaults {@code pkg} makes available to its own subpackages
     */
    private DefaultSet propagatingDefaultsAt(@Nullable PackageElement pkg) {
        if (pkg == null) {
            return DefaultSet.EMPTY;
        }

        DefaultSet cached = packagePropagatingDefaults.get(pkg);
        if (cached != null) {
            return cached;
        }

        DefaultSet direct = defaultsAtDirect(pkg);
        DefaultSet ownPropagating;
        if (direct == null || direct.isEmpty()) {
            ownPropagating = DefaultSet.EMPTY;
        } else {
            ownPropagating = new DefaultSet();
            for (Default d : direct) {
                if (d.applyToSubpackages) {
                    ownPropagating.add(d);
                }
            }
        }

        PackageElement parent = ElementUtils.parentPackage(pkg, elements);
        DefaultSet parentPropagating = propagatingDefaultsAt(parent);

        DefaultSet result = mergeShadowing(ownPropagating, parentPropagating);
        packagePropagatingDefaults.put(pkg, result);
        return result;
    }

    /**
     * Returns {@code nearer} plus every element of {@code farther} whose (location, qualifier
     * hierarchy) {@code nearer} does not already set -- {@code nearer}'s elements shadow {@code
     * farther}'s for the same (location, hierarchy), rather than both coexisting in the (location,
     * annotation)-ordered {@link DefaultSet} and the winner being decided by annotation ordering
     * instead of scope distance.
     *
     * <p>Does not mutate either argument: the result may be one of them unchanged (when the other
     * is empty) or a newly allocated set.
     *
     * @param nearer defaults at a nearer scope; every one of them is kept
     * @param farther defaults at a farther scope; kept only where {@code nearer} does not set the
     *     same (location, qualifier hierarchy)
     * @return the merged set
     */
    private DefaultSet mergeShadowing(DefaultSet nearer, DefaultSet farther) {
        if (farther.isEmpty()) {
            return nearer;
        }
        if (nearer.isEmpty()) {
            return farther;
        }
        DefaultSet result = new DefaultSet();
        result.addAll(nearer);
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        for (Default d : farther) {
            boolean shadowed = false;
            AnnotationMirror fartherTop = qualHierarchy.getTopAnnotation(d.anno);
            for (Default n : nearer) {
                if (n.location == d.location) {
                    AnnotationMirror nearerTop = qualHierarchy.getTopAnnotation(n.anno);
                    if (AnnotationUtils.areSame(fartherTop, nearerTop)) {
                        shadowed = true;
                        break;
                    }
                }
            }
            if (!shadowed) {
                result.add(d);
            }
        }
        return result;
    }

    /**
     * Returns the defaults that apply directly to the given Element, without considering enclosing
     * Elements. This includes both defaults derived from a written {@code @DefaultQualifier} (or
     * {@code @DefaultQualifier.List}) annotation and any added programmatically via {@link
     * #addElementDefault}: both are equally {@code elt}'s own direct contribution, just installed
     * through different mechanisms.
     *
     * <p>Two of {@code elt}'s own defaults conflict if they set the same {@link TypeUseLocation} in
     * the same qualifier hierarchy to different qualifiers. That is reported rather than merged,
     * because merging leaves the winner to {@link DefaultSet}'s (location, annotation) ordering,
     * which is arbitrary and silent. Written-against-written is a {@code conflicting.defaults}
     * error on {@code elt}, resolved by source order: of the conflicting {@code @DefaultQualifier}
     * annotations that apply to {@code elt}, the one appearing first in the source wins and each
     * later one is discarded. An annotation that is an alias for {@code @DefaultQualifier} (such as
     * {@code @NullMarked}) participates at its own source position, so reordering the annotations
     * on a declaration changes which one wins. Written against {@link #addElementDefault} or {@link
     * #addPackageDefault} is a {@link TypeSystemError}, since only a type system, not a user, can
     * cause it.
     *
     * @param elt the element
     * @return the defaults that apply directly to {@code elt}, or null if it has none
     */
    private @Nullable DefaultSet defaultsAtDirect(Element elt) {
        DefaultSet qualifiers = null;

        // Handle @DefaultQualifier, including the @DefaultQualifier.List container that javac
        // produces for two or more written at the same location, and any alias for either.
        // getDefaultQualifierAnnotations returns them all in source order, which is what decides
        // a conflict below; getDeclAnnotation cannot be used here, since it returns at most one
        // annotation and prefers a written one over an aliased one regardless of source order.
        List<AnnotationMirror> dqAnnos = atypeFactory.getDefaultQualifierAnnotations(elt);
        for (int i = 0, n = dqAnnos.size(); i < n; ++i) {
            DefaultSet p = fromDefaultQualifier(dqAnnos.get(i));
            if (p == null) {
                continue;
            }
            if (qualifiers == null) {
                // One @DefaultQualifier cannot conflict with itself: its locations are distinct
                // and it names a single qualifier. fromDefaultQualifier allocates a fresh
                // DefaultSet, so take ownership directly rather than allocating a second one and
                // copying. This is the overwhelmingly common case: at most one @DefaultQualifier.
                qualifiers = p;
                continue;
            }
            for (Default d : p) {
                Default conflicting = findConflictingDefault(qualifiers, d.anno, d.location);
                if (conflicting == null) {
                    qualifiers.add(d);
                } else {
                    // Discard the later default rather than adding it and letting DefaultSet's
                    // (location, annotation) ordering pick the winner.  Reporting is not done
                    // here: for an element in source the visitor calls checkConflictingDefaults,
                    // which reports with a source position and does not depend on whether this
                    // method happens to run.  An element read from bytecode has no declaration to
                    // visit, so it is reported here instead, and only when asked for.
                    if (warnBytecodeConflicts && !ElementUtils.isElementFromSourceCode(elt)) {
                        reportConflictingWrittenDefaults(elt, d, conflicting, null);
                    }
                }
            }
        }

        // Handle defaults added via addElementDefault.
        DefaultSet programmatic = programmaticElementDefaults.get(elt);
        if (programmatic != null) {
            if (qualifiers == null) {
                qualifiers = new DefaultSet();
            }
            for (Default d : programmatic) {
                Default conflicting = findConflictingDefault(qualifiers, d.anno, d.location);
                if (conflicting != null) {
                    throw new TypeSystemError(
                            "Conflicting defaults on %s %s: %s, registered by this type system via"
                                    + " QualifierDefaults.addElementDefault, conflicts with %s, which"
                                    + " comes from a @DefaultQualifier written on that declaration."
                                    + " Only one qualifier from a hierarchy can be the default for a"
                                    + " location.",
                            elt.getKind(), elt, d, conflicting);
                }
                qualifiers.add(d);
            }
        }

        return qualifiers;
    }

    /**
     * Given an element, returns whether the permissive default should be applied for it. Handles
     * elements from bytecode or source code.
     *
     * <p>At most one of this and {@link #applyConservativeDefaults} returns true for an element: a
     * kind of code cannot be defaulted both permissively and conservatively, which {@link
     * org.checkerframework.framework.source.SourceChecker} rejects at startup.
     *
     * @param annotationScope the element that the permissive default might apply to
     * @return whether the permissive default applies to the given element
     */
    public boolean applyPermissiveDefaults(Element annotationScope) {
        return applyUncheckedDefaults(annotationScope, UncheckedDefaultsMode.PERMISSIVE);
    }

    /**
     * Given an element, returns true if the conservative default should be applied for it. Handles
     * elements from bytecode or source code.
     *
     * @param annotationScope the element that the conservative default might apply to
     * @return true if the conservative default applies to the given element
     */
    public boolean applyConservativeDefaults(Element annotationScope) {
        return applyUncheckedDefaults(annotationScope, UncheckedDefaultsMode.CONSERVATIVE);
    }

    /**
     * Returns whether a mode's unchecked defaults apply to an element.
     *
     * @param annotationScope the element that the defaults might apply to
     * @param mode the unchecked defaulting mode
     * @return whether the mode's defaults apply to the element
     */
    private boolean applyUncheckedDefaults(Element annotationScope, UncheckedDefaultsMode mode) {
        if (annotationScope == null) {
            return false;
        }

        boolean useBytecode =
                mode == UncheckedDefaultsMode.CONSERVATIVE
                        ? useConservativeDefaultsBytecode
                        : usePermissiveDefaultsBytecode;
        boolean useSource =
                mode == UncheckedDefaultsMode.CONSERVATIVE
                        ? useConservativeDefaultsSource
                        : usePermissiveDefaultsSource;

        if ((!useBytecode && !useSource) || defaultsFor(mode).isEmpty()) {
            return false;
        }

        // Skip the unchecked-defaults check while annotation files are being parsed, to
        // avoid an initialization cycle. During GenericAnnotatedTypeFactory.postInit(),
        // parseAnnotationFiles() runs the stub/ajava parser, which asks the type factory for
        // defaulted types. That reaches here and would call
        // checker.isElementAnnotatedForThisCheckerOrUpstreamChecker(...), which routes through
        // BaseTypeChecker.getTypeFactory() -- but the visitor (and thus the type factory) is not
        // yet installed on the checker, causing an NPE. Eagerly-parsed annotation files (checker
        // @StubFiles, command-line stubs, ajava files, annotated-JDK package-info.java) are the
        // risky cases; most JDK class stubs are only parsed lazily after init completes.
        // Stub-file elements are still treated as checked code by the isFromStubFile check below
        // once parsing has finished.
        if (atypeFactory.isParsingAnnotationFile()) {
            return false;
        }

        // TODO: Types in stub files not annotated for a particular checker should be
        // treated as unchecked bytecode.  For now, all types in stub files are treated as
        // checked code. Eventually, @AnnotatedFor("checker") will be programmatically added
        // to methods in stub files supplied via the @StubFiles annotation.  Stub files will
        // be treated like unchecked code except for methods in the scope of an @AnnotatedFor.
        // This check must precede the isFromByteCode test below: isFromByteCode is false for a
        // stub-file element, which would therefore be defaulted as source code.
        if (atypeFactory.isFromStubFile(annotationScope)) {
            return false;
        }

        boolean applies = atypeFactory.isFromByteCode(annotationScope) ? useBytecode : useSource;
        return applies
                && !atypeFactory
                        .getChecker()
                        .isElementAnnotatedForThisCheckerOrUpstreamChecker(annotationScope);
    }

    /** Discards any cached fused default lists. Called whenever a default changes. */
    private void invalidateFusedDefaults() {
        // Defaults are normally all registered (phase 1) before any are applied (phase 2, which is
        // what populates these caches via fusedDefaultsFor). While defaults are being configured
        // nothing is cached, so skip the work -- the add* methods call this many times during setup
        // and IdentityHashMap.clear() nulls its entire backing table even when empty. Only a
        // default added after application has begun reaches the clears (clear(), not reallocation,
        // because the maps are final and hold few entries).
        if (!fusedDefaultsCached) {
            return;
        }
        fusedEmptyChecked = null;
        fusedEmptyConservative = null;
        fusedEmptyPermissive = null;
        fusedCheckedCache.clear();
        fusedConservativeCache.clear();
        fusedPermissiveCache.clear();
        fusedDefaultsCached = false;
    }

    /**
     * Returns the defaults to apply, in precedence order, for the given scope {@code DefaultSet}:
     * the in-scope defaults, then (per {@code mode}) the conservative or permissive unchecked-code
     * defaults, then the checked-code defaults, with checked/unchecked {@code TYPE_VARIABLE_USE}
     * defaults dropped when the scope already has one.
     *
     * <p>The result is memoized. The empty-scope case (no
     * {@code @DefaultQualifier}/{@code @NullMarked} in scope) is by far the most common in
     * unannotated code and is served from two shared constants. Non-empty scopes are memoized in an
     * identity-keyed cache: {@link #defaultsAt} hands back a stable per-scope {@code DefaultSet}
     * object that is shared across every member of the scope, so identity keying hits well. As
     * JSpecify {@code @NullMarked}/{@code @NullUnmarked} annotations spread (each aliases to a
     * {@code @DefaultQualifier}), the non-empty case becomes the common one, and this cache — not
     * the empty fast-path — carries the savings. Identity (not content) keying is used because
     * {@link #defaultsAt} caches and hands back a stable {@code DefaultSet} instance per scope,
     * avoiding costly content-based hashing of the set.
     *
     * <p>A {@code DefaultSet} that reaches this cache must never be mutated afterwards. The sets in
     * {@link #programmaticElementDefaults} are mutated in place, by {@link #addElementDefault} and
     * {@link #addPackageDefault}, but they never reach it: {@link #defaultsAtDirect} copies their
     * contents into a set of its own rather than handing one of them out.
     *
     * @param defaults the scope's defaults
     * @param mode which set of unchecked-code defaults to include, or null for none
     * @return the fused, ordered default list (shared and read-only; callers must not mutate it)
     */
    private List<Default> fusedDefaultsFor(
            DefaultSet defaults, @Nullable UncheckedDefaultsMode mode) {
        // Every path below caches what it returns, so the caches are now non-empty (phase 2).
        fusedDefaultsCached = true;
        if (defaults.isEmpty()) {
            // The fused list for an empty scope is just the (unchecked-, per mode, then)
            // checked-code defaults: identical across every such call and constant until the code
            // defaults change. typeVarUseDef is false for an empty set, so no filtering applies.
            if (mode == null) {
                if (fusedEmptyChecked == null) {
                    fusedEmptyChecked = buildFusedDefaults(defaults, mode);
                }
                return fusedEmptyChecked;
            }
            switch (mode) {
                case CONSERVATIVE:
                    if (fusedEmptyConservative == null) {
                        fusedEmptyConservative = buildFusedDefaults(defaults, mode);
                    }
                    return fusedEmptyConservative;
                case PERMISSIVE:
                    if (fusedEmptyPermissive == null) {
                        fusedEmptyPermissive = buildFusedDefaults(defaults, mode);
                    }
                    return fusedEmptyPermissive;
            }
            throw new BugInCF("Unhandled unchecked defaults mode: " + mode);
        }
        IdentityHashMap<DefaultSet, List<Default>> cache;
        if (mode == null) {
            cache = fusedCheckedCache;
        } else {
            switch (mode) {
                case CONSERVATIVE:
                    cache = fusedConservativeCache;
                    break;
                case PERMISSIVE:
                    cache = fusedPermissiveCache;
                    break;
                default:
                    throw new BugInCF("Unhandled unchecked defaults mode: " + mode);
            }
        }
        List<Default> cached = cache.get(defaults);
        if (cached == null) {
            cached = buildFusedDefaults(defaults, mode);
            cache.put(defaults, cached);
        }
        return cached;
    }

    /**
     * Builds the precedence-ordered fused default list from scratch. {@link #fusedDefaultsFor}
     * memoizes the result; call that, not this.
     *
     * @param defaults the scope's defaults
     * @param mode which set of unchecked-code defaults to include, or null for none
     * @return the fused, ordered default list
     */
    private List<Default> buildFusedDefaults(
            DefaultSet defaults, @Nullable UncheckedDefaultsMode mode) {
        // If there is a default for type variable uses, do not also apply checked/unchecked code
        // defaults to type variables. Otherwise, the default in scope could decide not to annotate
        // the type variable use, whereas the checked/unchecked code default could add an
        // annotation.
        boolean typeVarUseDef = false;
        for (Default def : defaults) {
            typeVarUseDef |= (def.location == TypeUseLocation.TYPE_VARIABLE_USE);
        }
        List<Default> fused = new ArrayList<>();
        for (Default def : defaults) {
            fused.add(def);
        }
        if (mode != null) {
            for (Default def : defaultsFor(mode)) {
                if (!typeVarUseDef || def.location != TypeUseLocation.TYPE_VARIABLE_USE) {
                    fused.add(def);
                }
            }
        }
        for (Default def : checkedCodeDefaults) {
            if (!typeVarUseDef || def.location != TypeUseLocation.TYPE_VARIABLE_USE) {
                fused.add(def);
            }
        }
        return fused;
    }

    /**
     * Applies default annotations to a type. Conservative defaults are applied first as
     * appropriate, followed by source code defaults.
     *
     * <p>For a discussion on the rules for application of source code and conservative defaults,
     * please see the linked manual sections.
     *
     * @param annotationScope the element representing the nearest enclosing default annotation
     *     scope for the type
     * @param type the type to which defaults will be applied
     * @param fromTree whether the element came from a tree
     * @checker_framework.manual #effective-qualifier The effective qualifier on a type (defaults
     *     and inference)
     * @checker_framework.manual #annotating-libraries Annotating libraries
     */
    private void applyDefaultsElement(
            Element annotationScope, AnnotatedTypeMirror type, boolean fromTree) {
        DefaultApplierElement applier =
                createDefaultApplierElement(atypeFactory, annotationScope, type, fromTree);
        applier.applyDefaults(fusedDefaultsAt(annotationScope));
    }

    /**
     * Returns the defaults to apply, in precedence order, to a type in the scope of {@code
     * annotationScope}: the defaults in scope there, then the conservative or permissive
     * unchecked-code defaults if they apply to that element, then the checked-code defaults.
     *
     * @param annotationScope the element representing the nearest enclosing default annotation
     *     scope for the type
     * @return the fused, ordered default list (shared and read-only; callers must not mutate it)
     */
    private List<Default> fusedDefaultsAt(Element annotationScope) {
        DefaultSet defaults = defaultsAt(annotationScope);
        UncheckedDefaultsMode mode;
        if (applyConservativeDefaults(annotationScope)) {
            mode = UncheckedDefaultsMode.CONSERVATIVE;
        } else if (applyPermissiveDefaults(annotationScope)) {
            mode = UncheckedDefaultsMode.PERMISSIVE;
        } else {
            // Checked code: fold in no unchecked-code defaults.
            mode = null;
        }
        return fusedDefaultsFor(defaults, mode);
    }

    /**
     * Returns the default annotations that apply to {@code annotationScope} at {@code location}.
     *
     * @param annotationScope the element representing the nearest enclosing default annotation
     *     scope
     * @param location the location whose defaults to return
     * @return the default annotations that apply at {@code location}
     */
    public AnnotationMirrorSet getDefaultAnnotations(
            Element annotationScope, TypeUseLocation location) {
        AnnotationMirrorSet result = new AnnotationMirrorSet();
        addDefaultAnnotationsAt(result, defaultsAt(annotationScope), location);

        if (applyConservativeDefaults(annotationScope)) {
            addDefaultAnnotationsAt(result, uncheckedCodeDefaults, location);
        }

        addDefaultAnnotationsAt(result, checkedCodeDefaults, location);
        return result;
    }

    /**
     * Adds defaults from {@code defaults} that apply at {@code location} to {@code result}.
     *
     * @param result the annotations accumulated so far
     * @param defaults the defaults to inspect
     * @param location the location whose defaults should be added
     */
    private void addDefaultAnnotationsAt(
            AnnotationMirrorSet result, DefaultSet defaults, TypeUseLocation location) {
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        for (Default def : defaults) {
            if (def.location == location
                    && qualHierarchy.findAnnotationInSameHierarchy(result, def.anno) == null) {
                result.add(def.anno);
            }
        }
    }

    /**
     * Create the default applier element.
     *
     * @param atypeFactory the annotated type factory
     * @param annotationScope the scope of the default
     * @param type the type to which to apply the default
     * @param fromTree whether the element came from a tree
     * @return the default applier element
     */
    protected DefaultApplierElement createDefaultApplierElement(
            AnnotatedTypeFactory atypeFactory,
            Element annotationScope,
            AnnotatedTypeMirror type,
            boolean fromTree) {
        return new DefaultApplierElement(atypeFactory, annotationScope, type, fromTree);
    }

    /**
     * A reusable {@link DefaultApplierElementImpl} scanner, parked here between uses. Constructing
     * a scanner per {@link DefaultApplierElement#applyDefaults} call was a major allocation source:
     * a realistic single-compilation ({@code checkNullness}) JFR trace attributed ~8% of all TLAB
     * events to the eagerly pre-sized {@code visitedNodes} {@code IdentityHashMap} each scanner
     * then held. ({@code visitedNodes} is now lazily allocated by {@link AnnotatedTypeScanner}, so
     * reuse mainly saves the per-call scanner object.) Defaulting is not re-entrant into {@code
     * applyDefaults} (the scan only reads caches and adds annotations), so one scanner can be
     * reused across applications; {@link AnnotatedTypeScanner#visit} resets all scan state on each
     * call. The field is {@code null} exactly while the scanner is borrowed, which doubles as a
     * re-entrancy guard: a (hypothetical) nested borrow sees {@code null} and falls back to
     * allocating a fresh scanner, so correctness never depends on non-re-entrancy. Confined to the
     * javac main thread, like the other caches on this object.
     */
    private @Nullable DefaultApplierElementImpl pooledApplierImpl;

    /**
     * Returns a {@link DefaultApplierElementImpl} bound to {@code outer}, reusing the pooled
     * instance if one is available (the common case) or allocating a fresh one if the pool is empty
     * (first call, or a re-entrant borrow). Pair every call with {@link #returnApplierImpl}.
     *
     * @param outer the element supplying the per-application state for this defaulting pass
     * @return a scanner whose {@code outer} is {@code outer}
     */
    private DefaultApplierElementImpl borrowApplierImpl(DefaultApplierElement outer) {
        DefaultApplierElementImpl impl = pooledApplierImpl;
        if (impl == null) {
            return new DefaultApplierElementImpl(outer);
        }
        // Mark the pool empty so a re-entrant borrow allocates its own scanner instead of
        // corrupting this one's state.
        pooledApplierImpl = null;
        impl.outer = outer;
        return impl;
    }

    /**
     * Returns a scanner borrowed from {@link #borrowApplierImpl} to the pool so the next defaulting
     * pass can reuse it.
     *
     * @param impl the scanner to park
     */
    private void returnApplierImpl(DefaultApplierElementImpl impl) {
        pooledApplierImpl = impl;
    }

    /** A default applier element. */
    protected class DefaultApplierElement {

        /** The annotated type factory. */
        protected final AnnotatedTypeFactory atypeFactory;

        /** The qualifier hierarchy. */
        protected final QualifierHierarchy qualHierarchy;

        /** The scope of the default. */
        protected final Element scope;

        /** The type to which to apply the default. */
        protected final AnnotatedTypeMirror type;

        /** Whether the element came from a tree. */
        protected final boolean fromTree;

        /**
         * True if type variable uses as top-level type of local variables should be defaulted.
         *
         * @see GenericAnnotatedTypeFactory#getShouldDefaultTypeVarLocals()
         */
        private final boolean shouldDefaultTypeVarLocals;

        /**
         * Location to which to apply the default. (Should only be set by the applyDefault method.)
         */
        protected TypeUseLocation location;

        /**
         * Create an instance.
         *
         * @param atypeFactory the type factory
         * @param scope the scope for the defaults
         * @param type the type to default
         * @param fromTree whether the element came from a tree
         */
        public DefaultApplierElement(
                AnnotatedTypeFactory atypeFactory,
                Element scope,
                AnnotatedTypeMirror type,
                boolean fromTree) {
            this.atypeFactory = atypeFactory;
            this.qualHierarchy = atypeFactory.getQualifierHierarchy();
            this.scope = scope;
            this.type = type;
            this.fromTree = fromTree;
            this.shouldDefaultTypeVarLocals =
                    (atypeFactory instanceof GenericAnnotatedTypeFactory<?, ?, ?, ?>)
                            && ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory)
                                    .getShouldDefaultTypeVarLocals();
        }

        /** The defaults to apply, in precedence order; set by {@link #applyDefaults}. */
        private List<Default> fusedDefaults;

        /**
         * Apply all of {@code defaults} (in precedence order) to the type in a single traversal,
         * rather than scanning the whole type once per default. {@code addMissingAnnotation} only
         * adds an annotation when the hierarchy is unannotated, so a single ordered pass reproduces
         * the precedence of the old per-default scans.
         *
         * @param defaults the defaults to apply, in precedence order
         */
        public void applyDefaults(List<Default> defaults) {
            this.fusedDefaults = defaults;
            DefaultApplierElementImpl impl = borrowApplierImpl(this);
            try {
                impl.visit(type, null);
            } finally {
                returnApplierImpl(impl);
            }
        }

        /**
         * Returns true if the given qualifier should be applied to the given type. Currently we do
         * not apply defaults to void types, none types, wildcards, type variables, packages, and
         * modules.
         *
         * @param type type to which qual would be applied
         * @return true if this application should proceed
         */
        protected boolean shouldBeAnnotated(AnnotatedTypeMirror type) {
            if (type == null) {
                return false;
            }
            // TODO: executables themselves should not be annotated
            // For some reason h1h2checker-tests fails with this:
            // || k == TypeKind.EXECUTABLE
            TypeKind k = type.getKind();
            return k != TypeKind.NONE
                    && k != TypeKind.WILDCARD
                    && k != TypeKind.TYPEVAR
                    && k != TypeKind.VOID
                    && k != TypeKind.PACKAGE
                    && k != TypeKind.MODULE;
        }

        /**
         * Add the qualifier to the type if it does not already have an annotation in the same
         * hierarchy as qual.
         *
         * @param type type to add qual
         * @param qual annotation to add
         */
        protected void addAnnotation(AnnotatedTypeMirror type, AnnotationMirror qual) {
            // Add the default annotation, but only if no other annotation is present.
            if (type.getKind() == TypeKind.INTERSECTION
                    && location != TypeUseLocation.LOCAL_VARIABLE) {
                // A type variable among the bounds does not get the default annotation, as any
                // other use of a type variable that is not the type of a local variable.
                if (!type.hasAnnotationInHierarchy(qual)) {
                    ((AnnotatedIntersectionType) type)
                            .restrictBounds(Collections.singletonList(qual));
                }
            } else if (type.getKind() != TypeKind.EXECUTABLE) {
                type.addMissingAnnotation(qual);
            }
        }
    }

    /** The implementation of default application as an annotated type scanner. */
    // Only reason this cannot be `static` is call to `getBoundType`.
    protected class DefaultApplierElementImpl extends AnnotatedTypeScanner<Void, Void> {
        /**
         * The element holding the per-application state (type, scope, location). Not final: a
         * single instance is reused across {@link DefaultApplierElement#applyDefaults} calls (see
         * {@link QualifierDefaults#borrowApplierImpl}), with {@code outer} re-pointed at each
         * borrow.
         */
        private DefaultApplierElement outer;

        /**
         * Construct a new instance.
         *
         * @param outer the outer instance to use
         */
        protected DefaultApplierElementImpl(DefaultApplierElement outer) {
            this.outer = outer;
        }

        @Override
        public Void scan(@FindDistinct AnnotatedTypeMirror t, Void unusedQual) {
            if (!outer.shouldBeAnnotated(t)) {
                // Type variables and wildcards are separately handled in the corresponding visitors
                // below.
                return super.scan(t, null);
            }

            if (t.getKind() == TypeKind.INTERSECTION
                    && isUpperBound
                    && boundType == BoundType.TYPEVAR_UPPER) {
                // A type variable's own intersection upper bound is also handled specially:
                // applying a default directly to the intersection here would homogenize it onto
                // every bound (see AnnotatedIntersectionType#addAnnotation) before a
                // bound-specific default (e.g. @DefaultQualifierForUse) got a chance to apply to
                // that bound on its own. Recurse into the bounds first -- scanning a bound
                // applies its own defaults normally, since a bound is not itself an intersection
                // -- then summarize the individually defaulted bounds into the intersection's
                // primary annotation. See AnnotatedIntersectionType#summarizeBounds.
                Void result = super.scan(t, null);
                ((AnnotatedIntersectionType) t).summarizeBounds();
                return result;
            }

            boolean isTopLevelType = t == outer.type;
            // Fused defaulting: apply every default in one traversal instead of one scan per
            // default. addMissingAnnotation only adds an annotation when the type's hierarchy is
            // unannotated, so applying the defaults in their precedence order produces the same
            // result as the old per-default scans.
            List<Default> fused = outer.fusedDefaults;
            for (int defIdx = 0; defIdx < fused.size(); defIdx++) {
                Default def = fused.get(defIdx);
                // A parametric qualifier never annotates a type variable or its bounds (see
                // visitTypeVariable); preserve that when scanning inside type-variable bounds.
                if (inTypeVarBound && outer.qualHierarchy.isParametricQualifier(def.anno)) {
                    continue;
                }
                outer.location = def.location;
                applyOneAtNode(t, def.anno, isTopLevelType);
            }
            return super.scan(t, null);
        }

        /**
         * Applies a single default (whose location is {@code outer.location}) at node {@code t},
         * without recursing. Reads the bound-state fields and {@code isTopLevelType}.
         *
         * @param t the type node
         * @param qual the default's annotation
         * @param isTopLevelType whether {@code t} is the top-level type
         */
        private void applyOneAtNode(
                AnnotatedTypeMirror t, AnnotationMirror qual, boolean isTopLevelType) {
            switch (outer.location) {
                case TYPE:
                    if (outer.scope != null && outer.scope.getKind().isClass() && isTopLevelType) {
                        outer.addAnnotation(t, qual);
                    }
                    break;
                case FIELD:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.FIELD
                            && isTopLevelType) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case LOCAL_VARIABLE:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.LOCAL_VARIABLE
                            && isTopLevelType) {
                        // TODO: how do we determine that we are in a cast or instanceof type?
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case RESOURCE_VARIABLE:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.RESOURCE_VARIABLE
                            && isTopLevelType) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case EXCEPTION_PARAMETER:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.EXCEPTION_PARAMETER
                            && isTopLevelType) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case PARAMETER:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.PARAMETER
                            && isTopLevelType) {
                        outer.addAnnotation(t, qual);
                    } else if (outer.scope != null
                            && (outer.scope.getKind() == ElementKind.METHOD
                                    || outer.scope.getKind() == ElementKind.CONSTRUCTOR)
                            && t.getKind() == TypeKind.EXECUTABLE
                            && isTopLevelType) {
                        for (AnnotatedTypeMirror atm :
                                ((AnnotatedExecutableType) t).getParameterTypes()) {
                            if (outer.shouldBeAnnotated(atm)) {
                                outer.addAnnotation(atm, qual);
                            }
                        }
                    }
                    return;
                case RECEIVER:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.PARAMETER
                            && isTopLevelType
                            && InternalUtils.isThisName(outer.scope.getSimpleName())) {
                        // TODO: comparison against "this" is ugly, won't work
                        // for all possible names for receiver parameter.
                        // Comparison to Names._this might be a bit faster.
                        outer.addAnnotation(t, qual);
                    } else if (outer.scope != null
                            && (outer.scope.getKind() == ElementKind.METHOD)
                            // TODO: Constructors can also have receivers.
                            && t.getKind() == TypeKind.EXECUTABLE
                            && isTopLevelType) {
                        AnnotatedDeclaredType receiver =
                                ((AnnotatedExecutableType) t).getReceiverType();
                        if (outer.shouldBeAnnotated(receiver)) {
                            outer.addAnnotation(receiver, qual);
                        }
                    }
                    return;
                case RETURN:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.METHOD
                            && t.getKind() == TypeKind.EXECUTABLE
                            && isTopLevelType) {
                        AnnotatedTypeMirror returnType =
                                ((AnnotatedExecutableType) t).getReturnType();
                        if (outer.shouldBeAnnotated(returnType)) {
                            outer.addAnnotation(returnType, qual);
                        }
                    }
                    return;
                case CONSTRUCTOR_RESULT:
                    if (outer.scope != null
                            && outer.scope.getKind() == ElementKind.CONSTRUCTOR
                            && t.getKind() == TypeKind.EXECUTABLE
                            && isTopLevelType) {
                        // This is the return type of a constructor declaration (not a
                        // constructor invocation).
                        AnnotatedTypeMirror returnType =
                                ((AnnotatedExecutableType) t).getReturnType();
                        if (outer.shouldBeAnnotated(returnType)) {
                            outer.addAnnotation(returnType, qual);
                        }
                    }
                    return;
                case IMPLICIT_LOWER_BOUND:
                    if (isLowerBound
                            && (boundType == BoundType.TYPEVAR_UNBOUNDED
                                    || boundType == BoundType.TYPEVAR_UPPER
                                    || boundType == BoundType.WILDCARD_UNBOUNDED
                                    || boundType == BoundType.WILDCARD_UPPER)) {
                        // TODO: split type variables and wildcards?
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case EXPLICIT_LOWER_BOUND:
                    if (isLowerBound && boundType == BoundType.WILDCARD_LOWER) {
                        // TODO: split type variables and wildcards?
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case LOWER_BOUND:
                    if (isLowerBound) {
                        // TODO: split type variables and wildcards?
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case IMPLICIT_UPPER_BOUND:
                    if (isUpperBound
                            && (boundType == BoundType.TYPEVAR_UNBOUNDED
                                    || boundType == BoundType.WILDCARD_UNBOUNDED
                                    || boundType == BoundType.WILDCARD_LOWER)) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case IMPLICIT_TYPE_PARAMETER_UPPER_BOUND:
                    if (isUpperBound && boundType == BoundType.TYPEVAR_UNBOUNDED) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case IMPLICIT_WILDCARD_UPPER_BOUND_NO_SUPER:
                    if (isUpperBound && boundType == BoundType.WILDCARD_UNBOUNDED) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case IMPLICIT_WILDCARD_UPPER_BOUND_SUPER:
                    if (isUpperBound && boundType == BoundType.WILDCARD_LOWER) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case IMPLICIT_WILDCARD_UPPER_BOUND:
                    if (isUpperBound
                            && (boundType == BoundType.WILDCARD_UNBOUNDED
                                    || boundType == BoundType.WILDCARD_LOWER)) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case EXPLICIT_UPPER_BOUND:
                    if (isUpperBound
                            && (boundType == BoundType.TYPEVAR_UPPER
                                    || boundType == BoundType.WILDCARD_UPPER)) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case EXPLICIT_TYPE_PARAMETER_UPPER_BOUND:
                    if (isUpperBound && boundType == BoundType.TYPEVAR_UPPER) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case EXPLICIT_WILDCARD_UPPER_BOUND:
                    if (isUpperBound && boundType == BoundType.WILDCARD_UPPER) {
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case UPPER_BOUND:
                    if (isUpperBound) {
                        // TODO: split type variables and wildcards?
                        outer.addAnnotation(t, qual);
                    }
                    return;
                case OTHERWISE:
                case ALL:
                    // TODO: forbid ALL if anything else was given.
                    outer.addAnnotation(t, qual);
                    return;
                case TYPE_VARIABLE_USE:
                    // This location is handled in visitTypeVariable below. Do nothing here.
                    return;
            }
            throw new BugInCF(
                    "QualifierDefaults.DefaultApplierElement: unhandled location: "
                            + outer.location);
        }

        @Override
        public void reset() {
            super.reset();
            inTypeVarBound = false;
            isLowerBound = false;
            isUpperBound = false;
            boundType = BoundType.TYPEVAR_UNBOUNDED;
        }

        /**
         * Are we currently inside a type variable's bounds? Used to exclude parametric qualifiers
         * there (they never annotate a type variable or its bounds), matching the per-default
         * behavior of {@link #visitTypeVariable}. Not set for wildcard bounds.
         */
        private boolean inTypeVarBound = false;

        /** Are we currently defaulting the lower bound of a type variable or wildcard? */
        private boolean isLowerBound = false;

        /** Are we currently defaulting the upper bound of a type variable or wildcard? */
        private boolean isUpperBound = false;

        /** The bound type of the current wildcard or type variable being defaulted. */
        private BoundType boundType = BoundType.TYPEVAR_UNBOUNDED;

        @Override
        public Void visitTypeVariable(@FindDistinct AnnotatedTypeVariable type, Void unusedQual) {
            if (hasVisited(type)) {
                return null;
            }

            // Always descend into the bounds FIRST so the bound/OTHERWISE defaults apply there
            // before any primary defaults (e.g., LOCAL_VARIABLE) can be smeared onto them.
            //
            // The bounds belong to the type variable's declaration, so they get the defaults in
            // scope there, not at this use: an UPPER_BOUND default on a method must not change the
            // bound of the class's type variable, which the method's callers do not see.
            List<Default> useSiteDefaults = outer.fusedDefaults;
            outer.fusedDefaults = boundDefaults(type, useSiteDefaults);
            try {
                visitBounds(type, type.getUpperBound(), type.getLowerBound(), true);
            } finally {
                outer.fusedDefaults = useSiteDefaults;
            }

            if (type.isDeclaration()) {
                // For a type variable declaration, only the bounds are defaulted. Do not apply
                // `TYPE_VARIABLE_USE` defaults.
                return null;
            }

            boolean isTopLevelType = type == outer.type;
            boolean isLocalVariable =
                    outer.scope != null && ElementUtils.isLocalVariable(outer.scope);

            // Apply the use-site defaults (TYPE_VARIABLE_USE, or LOCAL_VARIABLE for a top-level
            // type-variable local) at the use node. Parametric qualifiers are only applicable to
            // type-variable *declarations* and have no effect on a use or its bounds, so they are
            // skipped here and (via inTypeVarBound) when scanning the bounds below.
            List<Default> fused = outer.fusedDefaults;
            for (int defIdx = 0; defIdx < fused.size(); defIdx++) {
                Default def = fused.get(defIdx);
                if (outer.qualHierarchy.isParametricQualifier(def.anno)) {
                    continue;
                }
                if (isTopLevelType && isLocalVariable) {
                    if (outer.shouldDefaultTypeVarLocals
                            && outer.fromTree
                            && def.location == TypeUseLocation.LOCAL_VARIABLE) {
                        outer.addAnnotation(type, def.anno);
                    }
                } else if (def.location == TypeUseLocation.TYPE_VARIABLE_USE) {
                    outer.addAnnotation(type, def.anno);
                }
            }
            return null;
        }

        /**
         * Returns the defaults to apply to the bounds of {@code type}: those in scope at the
         * element that declares the type variable. A captured type variable is declared nowhere;
         * its bounds come from the wildcard at this use, so they get the use site's defaults.
         *
         * @param type a type variable, a declaration or a use
         * @param useSiteDefaults the defaults in scope at the type being defaulted
         * @return the defaults to apply to the bounds of {@code type}
         */
        private List<Default> boundDefaults(
                AnnotatedTypeVariable type, List<Default> useSiteDefaults) {
            TypeVariable typeVar = type.getUnderlyingType();
            if (TypesUtils.isCapturedTypeVariable(typeVar)) {
                return useSiteDefaults;
            }
            Element declaring = ((TypeParameterElement) typeVar.asElement()).getGenericElement();
            if (declaring == null || declaring.equals(outer.scope)) {
                return useSiteDefaults;
            }
            return fusedDefaultsAt(declaring);
        }

        @Override
        public Void visitWildcard(AnnotatedWildcardType type, Void unusedQual) {
            if (hasVisited(type)) {
                return null;
            }
            visitBounds(type, type.getExtendsBound(), type.getSuperBound(), false);
            return null;
        }

        /**
         * Visit the bounds of a type variable or a wildcard and potentially apply qual to those
         * bounds. This method will also update the boundType, isLowerBound, and isUpperbound
         * fields.
         */
        protected void visitBounds(
                AnnotatedTypeMirror boundedType,
                AnnotatedTypeMirror upperBound,
                AnnotatedTypeMirror lowerBound,
                boolean isTypeVar) {
            boolean prevInTypeVarBound = inTypeVarBound;
            boolean prevIsUpperBound = isUpperBound;
            boolean prevIsLowerBound = isLowerBound;
            BoundType prevBoundType = boundType;

            // Type-variable bound scope is sticky: once inside a type variable's bounds, a nested
            // wildcard's bounds are still "inside the type variable" for parametric-qualifier
            // exclusion. Wildcard bounds alone do not set it.
            if (isTypeVar) {
                inTypeVarBound = true;
            }
            boundType = getBoundType(boundedType);

            try {
                isLowerBound = true;
                isUpperBound = false;
                scanAndReduce(lowerBound, null, null);

                markVisited(boundedType, null);

                isLowerBound = false;
                isUpperBound = true;
                scanAndReduce(upperBound, null, null);

                markVisited(boundedType, null);
            } finally {
                inTypeVarBound = prevInTypeVarBound;
                isUpperBound = prevIsUpperBound;
                isLowerBound = prevIsLowerBound;
                boundType = prevBoundType;
            }
        }
    }

    /**
     * Specifies whether the type variable or wildcard has an explicit upper bound (UPPER), an
     * explicit lower bound (LOWER), or no explicit bounds (UNBOUNDED).
     */
    protected enum BoundType {

        /** Indicates an upper-bounded type variable. */
        TYPEVAR_UPPER,

        /**
         * Neither bound is specified, BOTH are implicit. (If a type variable is declared in
         * bytecode and the type of the upper bound is Object, then the checker assumes that the
         * bound was not explicitly written in source code.)
         *
         * <p>A primary annotation written directly on such a type variable, as in {@code <@NonNull
         * T>}, sets only the <em>lower</em> bound. The implicit {@code Object} upper bound is
         * defaulted independently to the top qualifier (see the {@code IMPLICIT_UPPER_BOUND} and
         * {@code IMPLICIT_TYPE_PARAMETER_UPPER_BOUND} cases in {@code applyOneAtNode}). The primary
         * annotation must <em>not</em> be copied onto the upper bound: {@code <@NonNull T>} is not
         * equivalent to {@code <@NonNull T extends @NonNull Object>}, but to {@code <@NonNull T
         * extends @TopQual Object>}. This is the CLIMB-to-top rule documented in the manual
         * sections "Syntax for upper and lower bounds" and "Defaults" (labels {@code
         * generics-bounds-syntax} and {@code generics-defaults}). The Map Key Checker's {@code
         * <@KeyForBottom E>} lower-bound idiom, and the {@code <@KeyForBottom T> @Nullable T[]
         * toArray(@PolyNull T[])} override in {@code Collection}, depend on the upper bound staying
         * at top; copying the primary annotation up would make such overrides fail compatibility
         * checks.
         */
        TYPEVAR_UNBOUNDED,

        /** Indicates an upper-bounded wildcard. */
        WILDCARD_UPPER,

        /** Indicates a lower-bounded wildcard. */
        WILDCARD_LOWER,

        /** Neither bound is specified, BOTH are implicit. */
        WILDCARD_UNBOUNDED;
    }

    /**
     * Returns the boundType for type.
     *
     * @param type the type whose boundType is returned. type must be an AnnotatedWildcardType or
     *     AnnotatedTypeVariable.
     * @return the boundType for type
     */
    private BoundType getBoundType(AnnotatedTypeMirror type) {
        if (type instanceof AnnotatedTypeVariable) {
            return getTypeVarBoundType((AnnotatedTypeVariable) type);
        }

        if (type instanceof AnnotatedWildcardType) {
            return getWildcardBoundType((AnnotatedWildcardType) type);
        }

        throw new BugInCF("Unexpected type kind: type=" + type);
    }

    /**
     * Returns the bound type of the input typeVar.
     *
     * @param typeVar the type variable
     * @return the bound type of the input typeVar
     */
    private BoundType getTypeVarBoundType(AnnotatedTypeVariable typeVar) {
        return getTypeVarBoundType((TypeParameterElement) typeVar.getUnderlyingType().asElement());
    }

    /**
     * Returns the boundType (TYPEVAR_UPPER or TYPEVAR_UNBOUNDED) of the declaration of
     * typeParamElem.
     *
     * @param typeParamElem the type parameter element
     * @return the boundType (TYPEVAR_UPPER or TYPEVAR_UNBOUNDED) of the declaration of
     *     typeParamElem
     */
    // Results are cached in {@link elementToBoundType}.
    private BoundType getTypeVarBoundType(TypeParameterElement typeParamElem) {
        BoundType prev = elementToBoundType.get(typeParamElem);
        if (prev != null) {
            return prev;
        }

        TypeParameterTree typeParamDecl = typeParameterTree(typeParamElem);

        final BoundType boundType;
        if (typeParamDecl == null) {
            // This is not only for elements from binaries, but also
            // when the compilation unit is no-longer available.
            if (typeParamElem.getBounds().size() == 1
                    && TypesUtils.isObject(typeParamElem.getBounds().get(0))) {
                // If the bound was Object, then it may or may not have been explicitly written.
                // Assume that it was not.
                boundType = BoundType.TYPEVAR_UNBOUNDED;
            } else {
                // The bound is not Object, so it must have been explicitly written and thus the
                // type variable has an upper bound.
                boundType = BoundType.TYPEVAR_UPPER;
            }
        } else {
            List<? extends Tree> bnds = typeParamDecl.getBounds();
            if (bnds != null && !bnds.isEmpty()) {
                boundType = BoundType.TYPEVAR_UPPER;
            } else {
                boundType = BoundType.TYPEVAR_UNBOUNDED;
            }
        }

        elementToBoundType.put(typeParamElem, boundType);
        return boundType;
    }

    /**
     * Returns the declaration of a type parameter, or null if its source code is not available.
     * Looks among the type parameters of its generic class or method rather than searching the
     * whole compilation unit for it, which made checking a file quadratic in its number of type
     * parameters.
     *
     * @param typeParamElem a type parameter
     * @return the declaration of {@code typeParamElem}, or null if its source code is not available
     */
    private @Nullable TypeParameterTree typeParameterTree(TypeParameterElement typeParamElem) {
        // declarationFromElement finds nothing without a current compilation unit, and the caller
        // caches the result, so a source type parameter looked up then would keep the bound type
        // of one from bytecode.
        assert atypeFactory.getRoot() != null
                        || !ElementUtils.isElementFromSourceCode(typeParamElem)
                : "No compilation unit to look up source type parameter " + typeParamElem;
        Tree genericDecl = atypeFactory.declarationFromElement(typeParamElem.getGenericElement());
        List<? extends TypeParameterTree> typeParams;
        if (genericDecl instanceof MethodTree) {
            typeParams = ((MethodTree) genericDecl).getTypeParameters();
        } else if (genericDecl instanceof ClassTree) {
            typeParams = ((ClassTree) genericDecl).getTypeParameters();
        } else {
            return null;
        }
        Name name = typeParamElem.getSimpleName();
        for (TypeParameterTree typeParam : typeParams) {
            if (typeParam.getName() == name) {
                return typeParam;
            }
        }
        return null;
    }

    /**
     * Returns the BoundType of wildcardType.
     *
     * @param wildcardType the annotated wildcard type
     * @return the BoundType of annotatedWildcard
     */
    private BoundType getWildcardBoundType(AnnotatedWildcardType wildcardType) {
        if (AnnotatedTypes.hasNoExplicitBound(wildcardType)) {
            return BoundType.WILDCARD_UNBOUNDED;
        } else if (AnnotatedTypes.hasExplicitSuperBound(wildcardType)) {
            return BoundType.WILDCARD_LOWER;
        } else {
            return BoundType.WILDCARD_UPPER;
        }
    }
}
