package org.checkerframework.framework.type;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.framework.qual.AnnotatedFor;
import org.checkerframework.framework.qual.Covariant;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.visitor.AbstractAtmComboVisitor;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.AtmCombo;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Types;

/**
 * Default implementation of TypeHierarchy that implements the JLS specification with minor
 * deviations as outlined by the Checker Framework manual. Changes to the JLS include forbidding
 * covariant array types, raw types, and allowing covariant type arguments depending on various
 * options passed to DefaultTypeHierarchy.
 *
 * <p>Subtyping rules of the JLS can be found in <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.10">section 4.10,
 * "Subtyping"</a>.
 *
 * <p>Note: The visit methods of this class must be public but it is intended to be used through a
 * TypeHierarchy interface reference which will only allow isSubtype to be called. Clients should
 * not call the visit methods.
 *
 * <p>The visit methods return true if the first argument is a subtype of the second argument.
 */
public class DefaultTypeHierarchy extends AbstractAtmComboVisitor<Boolean, Void>
        implements TypeHierarchy {
    /**
     * The type-checker that is associated with this.
     *
     * <p>Used for processingEnvironment when needed.
     */
    protected final BaseTypeChecker checker;

    /** The qualifier hierarchy that is associated with this. */
    protected final QualifierHierarchy qualHierarchy;

    /** The equality comparer. */
    protected final StructuralEqualityComparer equalityComparer;

    /** If true, ignore raw types. */
    protected final boolean ignoreRawTypes;

    /** If true, make array subtyping invariant with respect to array component types. */
    protected final boolean invariantArrayComponents;

    /** The top annotation of the hierarchy currently being checked. */
    protected AnnotationMirror currentTop;

    /** Stores the result of isSubtype, if that result is true. */
    protected final SubtypeVisitHistory isSubtypeVisitHistory;

    /**
     * Stores the result of {@link #areEqualInHierarchy(AnnotatedTypeMirror, AnnotatedTypeMirror)}
     * for type arguments. Prevents infinite recursion on types that refer to themselves. (Stores
     * both true and false results.)
     */
    protected final StructuralEqualityVisitHistory areEqualVisitHistory;

    /** The Covariant.value field/element. */
    protected final ExecutableElement covariantValueElement;

    /**
     * Creates a DefaultTypeHierarchy.
     *
     * @param checker the type-checker that is associated with this
     * @param qualHierarchy the qualifier hierarchy that is associated with this
     * @param ignoreRawTypes if true, ignore raw types
     * @param invariantArrayComponents if true, make array subtyping invariant with respect to array
     *     component types
     */
    @SuppressWarnings("this-escape")
    public DefaultTypeHierarchy(
            BaseTypeChecker checker,
            QualifierHierarchy qualHierarchy,
            boolean ignoreRawTypes,
            boolean invariantArrayComponents) {
        this.checker = checker;
        this.qualHierarchy = qualHierarchy;
        this.isSubtypeVisitHistory = new SubtypeVisitHistory();
        this.areEqualVisitHistory = new StructuralEqualityVisitHistory();
        this.equalityComparer = createEqualityComparer();

        this.ignoreRawTypes = ignoreRawTypes;
        this.invariantArrayComponents = invariantArrayComponents;

        covariantValueElement =
                TreeUtils.getMethod(
                        Covariant.class, "value", 0, checker.getProcessingEnvironment());
    }

    /**
     * Create the equality comparer.
     *
     * @return the equality comparer
     */
    protected StructuralEqualityComparer createEqualityComparer() {
        return new StructuralEqualityComparer(areEqualVisitHistory);
    }

    /**
     * Tracks re-entrant calls to {@link #isSubtype(AnnotatedTypeMirror, AnnotatedTypeMirror)}. The
     * visit histories are cleared only when this counter transitions from 1 to 0, i.e. at the end
     * of a true outermost entry. {@link #isContainedWithinBounds} internally invokes the public
     * 2-arg method, so a clear-on-every-exit would wipe the history mid-check and destroy cycle
     * detection for recursive wildcard bounds.
     */
    private int isSubtypeDepth = 0;

    /**
     * Returns true if subtype {@literal <:} supertype.
     *
     * <p>This implementation iterates over all top annotations and invokes {@link
     * #isSubtype(AnnotatedTypeMirror, AnnotatedTypeMirror, AnnotationMirror)}. Most type systems
     * should not override this method, but instead override {@link #isSubtype(AnnotatedTypeMirror,
     * AnnotatedTypeMirror, AnnotationMirror)} or some of the {@code visitXXX} methods.
     *
     * @param subtype expected subtype
     * @param supertype expected supertype
     * @return true if subtype is a subtype of supertype or equal to it
     */
    @Override
    public boolean isSubtype(AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype) {
        isSubtypeDepth++;
        try {
            for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
                if (!isSubtype(subtype, supertype, top)) {
                    return false;
                }
            }
            return true;
        } finally {
            isSubtypeDepth--;

            // Bound the lifetime of the visit histories to a single top-level check.
            if (isSubtypeDepth == 0) {
                isSubtypeVisitHistory.clear();
                areEqualVisitHistory.clear();
            }
        }
    }

    /** A set of annotations and a {@link TypeMirror}. */
    @AnnotatedFor("nullness")
    private static class ShallowType {

        /** A set of annotations. */
        AnnotationMirrorSet annos;

        /** A TypeMirror. */
        TypeMirror typeMirror;

        /**
         * Creates a {@code ShallowType}.
         *
         * @param annos a set of annotations
         * @param typeMirror a type mirror
         */
        private ShallowType(AnnotationMirrorSet annos, TypeMirror typeMirror) {
            this.annos = annos;
            this.typeMirror = typeMirror;
        }

        /**
         * Creates a {@code ShallowType} from {@code type}: the annotations are the effective
         * annotations on {@code type} and the type mirror is the underlying type of {@code type}.
         *
         * @param type an annotated type to convert to a {@code ShallowType}
         * @return a shallow type created from {@code type}
         */
        @SuppressWarnings("nullness") // AnnotatedTypeMirror isn't annotated for nullness.
        static ShallowType create(AnnotatedTypeMirror type) {
            AnnotatedTypeMirror erasedType = type.getErased();
            TypeMirror typeMirror =
                    erasedType.getKind() == type.getKind()
                            ? type.getUnderlyingType()
                            : erasedType.getUnderlyingType();
            // The effective annotations are the primary annotations on the erased type.
            return new ShallowType(erasedType.getAnnotationsField(), typeMirror);
        }
    }

    @Override
    public boolean isSubtypeShallowEffective(
            AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype) {
        ShallowType subShallowType = ShallowType.create(subtype);
        ShallowType superShallowType = ShallowType.create(supertype);
        return qualHierarchy.isSubtypeShallow(
                subShallowType.annos,
                subShallowType.typeMirror,
                superShallowType.annos,
                superShallowType.typeMirror);
    }

    @Override
    public boolean isSubtypeShallowEffective(
            AnnotatedTypeMirror subtype,
            AnnotatedTypeMirror supertype,
            AnnotationMirror hierarchy) {
        ShallowType subShallowType = ShallowType.create(subtype);
        ShallowType superShallowType = ShallowType.create(supertype);
        return qualHierarchy.isSubtypeShallow(
                qualHierarchy.findAnnotationInSameHierarchy(subShallowType.annos, hierarchy),
                subShallowType.typeMirror,
                qualHierarchy.findAnnotationInSameHierarchy(superShallowType.annos, hierarchy),
                superShallowType.typeMirror);
    }

    @Override
    public boolean isSubtypeShallowEffective(
            AnnotatedTypeMirror subtype, Collection<? extends AnnotationMirror> superQualifiers) {
        ShallowType subShallowType = ShallowType.create(subtype);
        return qualHierarchy.isSubtypeShallow(
                subShallowType.annos, superQualifiers, subShallowType.typeMirror);
    }

    @Override
    public boolean isSubtypeShallowEffective(
            Collection<? extends AnnotationMirror> subQualifiers, AnnotatedTypeMirror supertype) {
        ShallowType superShallowType = ShallowType.create(supertype);
        return qualHierarchy.isSubtypeShallow(
                subQualifiers, superShallowType.annos, superShallowType.typeMirror);
    }

    @Override
    public boolean isSubtypeShallowEffective(
            AnnotatedTypeMirror subtype, AnnotationMirror superQualifier) {
        ShallowType subShallowType = ShallowType.create(subtype);
        return qualHierarchy.isSubtypeShallow(
                qualHierarchy.findAnnotationInSameHierarchy(subShallowType.annos, superQualifier),
                superQualifier,
                subShallowType.typeMirror);
    }

    @Override
    public boolean isSubtypeShallowEffective(
            AnnotationMirror subQualifier, AnnotatedTypeMirror supertype) {
        ShallowType superShallowType = ShallowType.create(supertype);
        return qualHierarchy.isSubtypeShallow(
                subQualifier,
                qualHierarchy.findAnnotationInSameHierarchy(superShallowType.annos, subQualifier),
                superShallowType.typeMirror);
    }

    /**
     * Returns true if {@code subtype <: supertype}, but only for the hierarchy of which {@code top}
     * is the top.
     *
     * @param subtype expected subtype
     * @param supertype expected supertype
     * @param top the top of the hierarchy for which we want to make a comparison
     * @return true if {@code subtype} is a subtype of or equal to {@code supertype}, in the
     *     qualifier hierarchy whose top is {@code top}
     */
    protected boolean isSubtype(
            AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype, AnnotationMirror top) {
        assert top != null;
        currentTop = top;
        return AtmCombo.accept(subtype, supertype, null, this);
    }

    /**
     * Returns error message for the case when two types shouldn't be compared.
     *
     * @return error message for the case when two types shouldn't be compared
     */
    @Override
    public String defaultErrorMessage(
            AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype, Void p) {
        return super.defaultErrorMessage(subtype, supertype, p)
                + System.lineSeparator()
                + "  visitHistory = "
                + isSubtypeVisitHistory;
    }

    /**
     * Compare the primary annotations of {@code subtype} and {@code supertype}. Neither type can be
     * missing annotations.
     *
     * @param subtype a type that might be a subtype (with respect to primary annotations)
     * @param supertype a type that might be a supertype (with respect to primary annotations)
     * @return true if the primary annotation on subtype {@literal <:} primary annotation on
     *     supertype for the current top.
     */
    protected boolean isPrimarySubtype(AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype) {
        TypeMirror subTM = subtype.getUnderlyingType();
        TypeMirror superTM = supertype.getUnderlyingType();

        AnnotationMirror subtypeAnno = subtype.getAnnotationInHierarchy(currentTop);
        AnnotationMirror supertypeAnno = supertype.getAnnotationInHierarchy(currentTop);
        if (checker.getTypeFactory().hasQualifierParameterInHierarchy(supertype, currentTop)
                && checker.getTypeFactory().hasQualifierParameterInHierarchy(subtype, currentTop)) {
            // If the types have a class qualifier parameter, the qualifiers must be equivalent.
            return qualHierarchy.isSubtypeShallow(subtypeAnno, subTM, supertypeAnno, superTM)
                    && qualHierarchy.isSubtypeShallow(supertypeAnno, superTM, subtypeAnno, subTM);
        }

        return qualHierarchy.isSubtypeShallow(subtypeAnno, subTM, supertypeAnno, superTM);
    }

    /**
     * Like {@link #isSubtype(AnnotatedTypeMirror, AnnotatedTypeMirror)}, but uses a cache to
     * prevent infinite recursion on recursive types.
     *
     * @param subtype a type that may be a subtype
     * @param supertype a type that may be a supertype
     * @return true if subtype {@literal <:} supertype
     */
    protected boolean isSubtypeCaching(AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype) {
        if (isSubtypeVisitHistory.contains(subtype, supertype, currentTop)) {
            // visitHistory only contains pairs in a subtype relationship.
            return true;
        }

        boolean result = isSubtype(subtype, supertype, currentTop);
        // The call to put has no effect if result is false.
        isSubtypeVisitHistory.put(subtype, supertype, currentTop, result);
        return result;
    }

    /**
     * Are all the types in {@code subtypes} a subtype of {@code supertype}?
     *
     * <p>The underlying type mirrors of {@code subtypes} must be subtypes of the underlying type
     * mirror of {@code supertype}.
     */
    protected boolean areAllSubtypes(
            Iterable<? extends AnnotatedTypeMirror> subtypes, AnnotatedTypeMirror supertype) {
        for (AnnotatedTypeMirror subtype : subtypes) {
            if (!isSubtype(subtype, supertype, currentTop)) {
                return false;
            }
        }

        return true;
    }

    protected boolean areEqualInHierarchy(AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
        return equalityComparer.areEqualInHierarchy(type1, type2, currentTop);
    }

    /**
     * Returns true if {@code outside} contains {@code inside}, that is, if the set of types denoted
     * by {@code outside} is a superset of, or equal to, the set of types denoted by {@code inside}.
     *
     * <p>Containment is described in <a
     * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS section
     * 4.5.1 "Type Arguments of Parameterized Types"</a>.
     *
     * <p>As described in <a
     * href=https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.10.2>JLS section
     * 4.10.2 Subtyping among Class and Interface Types</a>, a declared type S is considered a
     * supertype of another declared type T only if all of S's type arguments "contain" the
     * corresponding type arguments of the subtype T.
     *
     * @param inside a possibly-contained type; its underlying type is contained by {@code
     *     outside}'s underlying type
     * @param outside a possibly-containing type; its underlying type contains {@code inside}'s
     *     underlying type
     * @param canBeCovariant true if type arguments are allowed to be covariant
     * @return true if inside is contained by outside, or if canBeCovariant == true and {@code
     *     inside <: outside}
     */
    protected boolean isContainedBy(
            AnnotatedTypeMirror inside, AnnotatedTypeMirror outside, boolean canBeCovariant) {
        Boolean previousResult = areEqualVisitHistory.get(inside, outside, currentTop);
        if (previousResult != null) {
            return previousResult;
        }

        if (shouldIgnoreRawTypeArgs(inside) || shouldIgnoreRawTypeArgs(outside)) {
            areEqualVisitHistory.put(inside, outside, currentTop, true);
            return true;
        }

        if (outside.getKind() == TypeKind.WILDCARD) {
            // This is all cases except bullet 6, "T <= T".
            AnnotatedWildcardType outsideWildcard = (AnnotatedWildcardType) outside;

            // Add a placeholder in case of recursion, to prevent infinite regress.
            areEqualVisitHistory.put(inside, outside, currentTop, true);
            boolean result =
                    isContainedWithinBounds(
                            inside,
                            outsideWildcard.getSuperBound(),
                            outsideWildcard.getExtendsBound(),
                            canBeCovariant);
            areEqualVisitHistory.put(inside, outside, currentTop, result);
            return result;
        } else if (TypesUtils.isCapturedTypeVariable(outside.getUnderlyingType())
                && !isSameCapture(inside, (AnnotatedTypeVariable) outside, canBeCovariant)) {
            // Sometimes the wildcard has been captured too early, so treat the captured type
            // variable as wildcard. A use of the same captured type variable is not such a case:
            // it is contained only if it is the same type, as for any other type variable, so
            // that `@Nullable CAP` is not contained by `CAP`.
            // This is all cases except bullet 6, "T <= T".
            AnnotatedTypeVariable outsideTypeVar = (AnnotatedTypeVariable) outside;

            // Add a placeholder in case of recursion, to prevent infinite regress.
            areEqualVisitHistory.put(inside, outside, currentTop, true);
            boolean result =
                    isContainedWithinBounds(
                            inside,
                            outsideTypeVar.getLowerBound(),
                            outsideTypeVar.getUpperBound(),
                            canBeCovariant);
            areEqualVisitHistory.put(inside, outside, currentTop, result);
            if (result) {
                return true;
            }
            areEqualVisitHistory.remove(inside, outsideTypeVar, currentTop);
        }

        // The remainder of the method is bullet 6, "T <= T".
        if (canBeCovariant) {
            return isSubtype(inside, outside, currentTop);
        }

        // "T <= T" holds only if inside and outside are the same type. A wildcard is not a type,
        // and types of different kinds are not the same type, except that a captured type variable
        // may stand for the declared type that javac collapsed it to, which
        // StructuralEqualityComparer handles. A wildcard argument of a subtype that is not
        // contained is handled by visitOwnTypeArgs, which then applies capture conversion to the
        // subtype and checks containment again.
        if (inside.getKind() == TypeKind.WILDCARD
                || (inside.getKind() != outside.getKind()
                        && !TypesUtils.isCapturedTypeVariable(inside.getUnderlyingType())
                        && !TypesUtils.isCapturedTypeVariable(outside.getUnderlyingType()))) {
            return false;
        }
        return areEqualInHierarchy(inside, outside);
    }

    /**
     * Let {@code outside} be {@code ? super outsideLower extends outsideUpper}. Returns true if
     * {@code outside} contains {@code inside}, that is, if the set of types denoted by {@code
     * outside} is a superset of, or equal to, the set of types denoted by {@code inside}.
     *
     * <p>This method is a helper method for {@link #isContainedBy(AnnotatedTypeMirror,
     * AnnotatedTypeMirror, boolean)}.
     *
     * @param inside a possibly-contained type
     * @param outsideLower the lower bound of the possibly-containing type
     * @param outsideUpper the upper bound of the possibly-containing type
     * @param canBeCovariant true if type arguments are allowed to be covariant
     * @return true if inside is contained by outside, or if canBeCovariant == true and {@code
     *     inside <: outside}
     */
    protected boolean isContainedWithinBounds(
            AnnotatedTypeMirror inside,
            AnnotatedTypeMirror outsideLower,
            AnnotatedTypeMirror outsideUpper,
            boolean canBeCovariant) {
        try {
            if (canBeCovariant) {
                if (outsideLower.getKind() == TypeKind.NULL) {
                    return isSubtype(inside, outsideUpper);
                } else {
                    return isSubtype(outsideLower, inside);
                }
            }
            // If inside is a wildcard, then isSubtype(outsideLower, inside) calls
            // isSubtype(outsideLower, inside.getLowerBound()) and isSubtype(inside, outsideUpper)
            // calls isSubtype(inside.getUpperBound(), outsideUpper). This is slightly different
            // from the algorithm in the JLS.  Only one of the Java type bounds can be specified,
            // but there can be annotations on both the upper and lower bound of a wildcard.
            return isSubtype(outsideLower, inside) && isSubtype(inside, outsideUpper);
        } catch (Exception ex) {
            // Work around:
            // https://bugs.java.com/bugdatabase/view_bug.do?bug_id=JDK-8265255
            if (ex.getMessage().contains("AsSuperVisitor")) {
                return false;
            }
            throw ex;
        }
    }

    /**
     * Returns true if {@code type} is a type argument from a raw type and if the checker should not
     * issue warnings about such type arguments.
     *
     * @param type type to check
     * @return true if {@code type} is a type argument from a raw type and if the checker should not
     *     issue warnings about such type arguments
     */
    private boolean shouldIgnoreRawTypeArgs(AnnotatedTypeMirror type) {
        return this.ignoreRawTypes && AnnotatedTypes.isTypeArgOfRawType(type);
    }

    // ------------------------------------------------------------------------
    // The rest of this file is the visitor methods.  It is a lot of methods, one for each
    // combination of types.

    // ------------------------------------------------------------------------
    // Arrays as subtypes

    @Override
    public Boolean visitArray_Array(
            AnnotatedArrayType subtype, AnnotatedArrayType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype)
                && (invariantArrayComponents
                        ? areComponentsInvariant(
                                subtype.getComponentType(), supertype.getComponentType())
                        : isSubtype(
                                subtype.getComponentType(),
                                supertype.getComponentType(),
                                currentTop));
    }

    /**
     * Returns true if an array whose component type is {@code subtype} can be used as an array
     * whose component type is {@code supertype}, when arrays are invariant. As in Java, the
     * component types can be different classes, but their primary qualifiers must be the same. For
     * two parameterizations of the same class, so must the qualifiers of the type arguments.
     *
     * @param subtype the component type of an array
     * @param supertype the component type of another array
     * @return true if an array of {@code subtype} can be used as an array of {@code supertype}
     */
    private boolean areComponentsInvariant(
            AnnotatedTypeMirror subtype, AnnotatedTypeMirror supertype) {
        Types types = subtype.atypeFactory.types;
        if (types.isSameType(subtype.getUnderlyingType(), supertype.getUnderlyingType())) {
            return areEqualInHierarchy(subtype, supertype);
        }
        if (subtype.getKind() == TypeKind.DECLARED
                && supertype.getKind() == TypeKind.DECLARED
                && !((AnnotatedDeclaredType) subtype).isUnderlyingTypeRaw()
                && !((AnnotatedDeclaredType) supertype).isUnderlyingTypeRaw()
                && types.isSameType(
                        types.erasure(subtype.getUnderlyingType()),
                        types.erasure(supertype.getUnderlyingType()))) {
            // A List<String>[] is not a List<?>[]: a List<@Nullable String> could be stored in it,
            // which the array store check at run time cannot detect.
            List<AnnotatedTypeMirror> subArgs =
                    ((AnnotatedDeclaredType) subtype).getTypeArguments();
            List<AnnotatedTypeMirror> superArgs =
                    ((AnnotatedDeclaredType) supertype).getTypeArguments();
            for (int i = 0; i < subArgs.size(); i++) {
                if (!haveSameQualifiers(subArgs.get(i), superArgs.get(i), types)) {
                    return false;
                }
            }
        }
        // Different types cannot be compared structurally. isSubtype compares the type arguments.
        // The qualifier of a type variable is known only if its bounds have the same one.
        AnnotationMirror qualifier = supertype.getEffectiveAnnotationInHierarchy(currentTop);
        return qualifier != null
                && hasOnlyQualifier(subtype, qualifier)
                && hasOnlyQualifier(supertype, qualifier)
                && isSubtype(subtype, supertype, currentTop);
    }

    /**
     * Returns true if two type arguments have the same qualifier. This holds for {@code String} and
     * {@code ? extends String}, but not for {@code String} and {@code ?}, whose upper bound is
     * {@code @Nullable Object}.
     *
     * <p>A wildcard with a {@code super} bound has a qualifier only if both of its bounds have it.
     * For other type arguments, only the upper bound is compared: the lower bound is usually a
     * default, which in some type systems differs from the qualifier of an unannotated type.
     *
     * @param arg1 a type argument
     * @param arg2 a type argument
     * @param types the type utilities
     * @return true if the two type arguments have the same qualifier
     */
    private boolean haveSameQualifiers(
            AnnotatedTypeMirror arg1, AnnotatedTypeMirror arg2, Types types) {
        TypeMirror javaType1 = arg1.getUnderlyingType();
        TypeMirror javaType2 = arg2.getUnderlyingType();
        if (types.contains(javaType1, javaType2) && types.contains(javaType2, javaType1)) {
            return areEqualInHierarchy(arg1, arg2);
        }
        AnnotationMirror qualifier1 = arg1.getEffectiveAnnotationInHierarchy(currentTop);
        AnnotationMirror qualifier2 = arg2.getEffectiveAnnotationInHierarchy(currentTop);
        return qualifier1 != null
                && qualifier2 != null
                && AnnotationUtils.areSame(qualifier1, qualifier2)
                && (!TypesUtils.hasExplicitSuperBound(javaType1)
                        || hasOnlyQualifier(arg1, qualifier1))
                && (!TypesUtils.hasExplicitSuperBound(javaType2)
                        || hasOnlyQualifier(arg2, qualifier2));
    }

    /**
     * Returns true if the upper and the lower bound of a type have the given qualifier. For a type
     * other than a type variable, both are its primary annotation.
     *
     * @param type a type
     * @param qualifier a qualifier in the hierarchy that is being checked
     * @return true if the upper and the lower bound of {@code type} have the given qualifier
     */
    private boolean hasOnlyQualifier(AnnotatedTypeMirror type, AnnotationMirror qualifier) {
        AnnotationMirrorSet lower =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, type);
        return AnnotationUtils.areSame(
                        type.getEffectiveAnnotationInHierarchy(currentTop), qualifier)
                && AnnotationUtils.containsSame(lower, qualifier);
    }

    @Override
    public Boolean visitArray_Declared(
            AnnotatedArrayType subtype, AnnotatedDeclaredType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitArray_Null(
            AnnotatedArrayType subtype, AnnotatedNullType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitArray_Intersection(
            AnnotatedArrayType subtype, AnnotatedIntersectionType supertype, Void p) {
        return isSubtype(
                AnnotatedTypes.castedAsSuper(subtype.atypeFactory, subtype, supertype),
                supertype,
                currentTop);
    }

    @Override
    public Boolean visitArray_Wildcard(
            AnnotatedArrayType subtype, AnnotatedWildcardType supertype, Void p) {
        return visitType_Wildcard(subtype, supertype);
    }

    @Override
    public Boolean visitArray_Typevar(
            AnnotatedArrayType subtype, AnnotatedTypeVariable superType, Void p) {
        return visitType_Typevar(subtype, superType);
    }

    // ------------------------------------------------------------------------
    // Declared as subtype
    @Override
    public Boolean visitDeclared_Array(
            AnnotatedDeclaredType subtype, AnnotatedArrayType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitDeclared_Declared(
            AnnotatedDeclaredType subtype, AnnotatedDeclaredType supertype, Void p) {
        if (!isPrimarySubtype(subtype, supertype)) {
            return false;
        }

        if (isSubtypeVisitHistory.contains(subtype, supertype, currentTop)) {
            return true;
        }

        boolean result =
                visitTypeArgs(
                        subtype,
                        supertype,
                        subtype.isUnderlyingTypeRaw(),
                        supertype.isUnderlyingTypeRaw());
        isSubtypeVisitHistory.put(subtype, supertype, currentTop, result);

        return result;
    }

    /**
     * Returns true if the type arguments in {@code supertype} contain the type arguments in {@code
     * subtype} and false otherwise. See {@link #isContainedBy} for an explanation of containment.
     *
     * <p>The type arguments of an inner class type include those of its enclosing types (JLS 4.5),
     * so this method also compares the type arguments of the enclosing types. It does not compare
     * the primary annotations of the enclosing types.
     *
     * @param subtype a possible subtype
     * @param supertype a possible supertype
     * @param subtypeRaw true if {@code subtype} is a raw type
     * @param supertypeRaw true if {@code supertype} is a raw type
     * @return true if the type arguments in {@code supertype} contain the type arguments in {@code
     *     subtype} and false otherwise
     */
    protected boolean visitTypeArgs(
            AnnotatedDeclaredType subtype,
            AnnotatedDeclaredType supertype,
            boolean subtypeRaw,
            boolean supertypeRaw) {
        AnnotatedTypeFactory typeFactory = subtype.atypeFactory;
        Types types = typeFactory.types;
        TypeMirror subtypeErasure = types.erasure(subtype.getUnderlyingType());
        TypeMirror supertypeErasure = types.erasure(supertype.getUnderlyingType());

        // JLS 11: 4.10.2. Subtyping among Class and Interface Types
        // 4th paragraph, bullet 1.
        AnnotatedDeclaredType subtypeAsSuper;
        if (types.isSameType(subtypeErasure, supertypeErasure)
                && !AnnotatedTypes.isEnum(supertype)) {
            // subtype is a type of the class of supertype, so castedAsSuper would return a copy of
            // subtype. This method only reads subtypeAsSuper, so it does not need a copy.
            subtypeAsSuper = subtype;
        } else if (supertype.getEnclosingType() == null
                && ((TypeElement) supertype.getUnderlyingType().asElement())
                        .getTypeParameters()
                        .isEmpty()
                && types.isSubtype(subtypeErasure, supertypeErasure)) {
            // The class of supertype is not generic, and supertype has no enclosing type. So
            // neither supertype nor subtype as a type of that class has a type argument, and there
            // is nothing to compare.
            return true;
        } else if (!types.isSubtype(subtypeErasure, supertypeErasure)
                && !TypesUtils.isString(supertype.getUnderlyingType())) {
            // The class of subtype is not a subclass of the class of supertype, so the types are
            // not subtypes. One way to get here is an unchecked conversion that javac performed
            // on a type that it considers raw, but whose type arguments are known here, as
            // Supplier<Number> where Supplier<Integer> is expected: then the type argument Number
            // is compared with Integer. Another is a bound that javac computed imprecisely, which
            // isContainedWithinBounds and visitTypevar_Type describe.
            // A supertype String is excluded because any type can be converted to String, as an
            // operand of a string concatenation is; castedAsSuper performs that conversion. This
            // method cannot tell such a use from String as a type argument, so the type arguments
            // Number and String of the example above are compared by their qualifiers only.
            return false;
        } else {
            subtypeAsSuper = AnnotatedTypes.castedAsSuper(typeFactory, subtype, supertype);
        }

        if (ignoreRawTypes && (subtypeRaw || supertypeRaw)) {
            return true;
        }

        if (!visitOwnTypeArgs(subtype, subtypeAsSuper, supertype)) {
            return false;
        }

        // subtypeAsSuper and supertype are types of the same class, so their enclosing types are
        // types of the same class, too.
        AnnotatedDeclaredType subtypeEnclosing = subtypeAsSuper.getEnclosingType();
        AnnotatedDeclaredType supertypeEnclosing = supertype.getEnclosingType();
        if (subtypeEnclosing == null || supertypeEnclosing == null) {
            return true;
        }
        return visitEnclosingTypeArgs(subtypeEnclosing, supertypeEnclosing);
    }

    /**
     * Returns true if the type arguments of {@code supertypeEnclosing} contain those of {@code
     * subtypeEnclosing}, the enclosing types of two inner class types whose own type arguments
     * {@link #visitTypeArgs} has already compared. By default this is {@link #visitTypeArgs} on the
     * enclosing types; a subclass that compares the type arguments of enclosing types differently
     * from a type's own overrides this method.
     *
     * @param subtypeEnclosing the enclosing type of a possible subtype
     * @param supertypeEnclosing the enclosing type of a possible supertype, of the same class as
     *     {@code subtypeEnclosing}
     * @return true if the type arguments of {@code supertypeEnclosing} contain those of {@code
     *     subtypeEnclosing}
     */
    protected boolean visitEnclosingTypeArgs(
            AnnotatedDeclaredType subtypeEnclosing, AnnotatedDeclaredType supertypeEnclosing) {
        return visitTypeArgs(
                subtypeEnclosing,
                supertypeEnclosing,
                subtypeEnclosing.isUnderlyingTypeRaw(),
                supertypeEnclosing.isUnderlyingTypeRaw());
    }

    /**
     * Returns true if the type arguments in {@code supertype} contain the type arguments in {@code
     * subtypeAsSuper}, ignoring the type arguments of the enclosing types. Helper method for {@link
     * #visitTypeArgs}.
     *
     * @param subtype a possible subtype
     * @param subtypeAsSuper {@code subtype} as a type of the class of {@code supertype}
     * @param supertype a possible supertype
     * @return true if the type arguments in {@code supertype} contain the type arguments in {@code
     *     subtypeAsSuper}
     */
    private boolean visitOwnTypeArgs(
            AnnotatedDeclaredType subtype,
            AnnotatedDeclaredType subtypeAsSuper,
            AnnotatedDeclaredType supertype) {
        AnnotatedTypeFactory typeFactory = subtype.atypeFactory;

        List<? extends AnnotatedTypeMirror> subtypeTypeArgs = subtypeAsSuper.getTypeArguments();
        List<? extends AnnotatedTypeMirror> supertypeTypeArgs = supertype.getTypeArguments();

        if (subtypeTypeArgs.size() != supertypeTypeArgs.size()) {
            throw new BugInCF(
                    "Type arguments are not the same size: %s %s", subtypeAsSuper, supertype);
        }
        // This method, `visitTypeArgs`, is called even if `subtype` doesn't have type arguments.
        if (subtypeTypeArgs.isEmpty()) {
            return true;
        }

        List<Integer> covariantArgIndexes = getCovariantArgIndexes(supertype);

        // JLS 11: 4.10.2. Subtyping among Class and Interface Types
        // 4th paragraph, bullet 2
        if (isContainedMany(subtypeTypeArgs, supertypeTypeArgs, covariantArgIndexes)) {
            return true;
        }
        // 5th paragraph:
        // Instead of calling isSubtype with the captured type, just check for containment.
        AnnotatedDeclaredType capturedSubtype =
                (AnnotatedDeclaredType) typeFactory.applyCaptureConversion(subtype);
        AnnotatedDeclaredType capturedSubtypeAsSuper =
                AnnotatedTypes.castedAsSuper(typeFactory, capturedSubtype, supertype);
        return isContainedMany(
                capturedSubtypeAsSuper.getTypeArguments(), supertypeTypeArgs, covariantArgIndexes);
    }

    @Override
    public List<Integer> getCovariantArgIndexes(AnnotatedDeclaredType type) {
        TypeElement supertypeElem = (TypeElement) type.getUnderlyingType().asElement();
        AnnotationMirror covariantAnno =
                type.atypeFactory.getDeclAnnotation(supertypeElem, Covariant.class);
        if (covariantAnno == null) {
            return Collections.emptyList();
        }

        return AnnotationUtils.getElementValueArray(
                covariantAnno, covariantValueElement, Integer.class);
    }

    /**
     * Calls {@link #isContainedBy(AnnotatedTypeMirror, AnnotatedTypeMirror, boolean)} on the two
     * lists of type arguments. Returns true if every type argument in {@code supertypeTypeArgs}
     * contains the type argument at the same index in {@code subtypeTypeArgs}.
     *
     * @param subtypeTypeArgs subtype arguments
     * @param supertypeTypeArgs supertype arguments
     * @param covariantArgIndexes indexes into the type arguments list which correspond to the type
     *     arguments that are marked @{@link Covariant}.
     * @return true if {@code supertypeTypeArgs} contain {@code subtypeTypeArgs}
     */
    protected boolean isContainedMany(
            List<? extends AnnotatedTypeMirror> subtypeTypeArgs,
            List<? extends AnnotatedTypeMirror> supertypeTypeArgs,
            List<Integer> covariantArgIndexes) {
        boolean anyCovariant = !covariantArgIndexes.isEmpty();
        for (int i = 0; i < supertypeTypeArgs.size(); i++) {
            AnnotatedTypeMirror superTypeArg = supertypeTypeArgs.get(i);
            AnnotatedTypeMirror subTypeArg = subtypeTypeArgs.get(i);
            // Avoid per-iteration autoboxing of i when no type argument is covariant, which is the
            // overwhelmingly common case.
            boolean covariant = anyCovariant && covariantArgIndexes.contains(i);
            if (!isContainedBy(subTypeArg, superTypeArg, covariant)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Boolean visitDeclared_Intersection(
            AnnotatedDeclaredType subtype, AnnotatedIntersectionType supertype, Void p) {
        return visitType_Intersection(subtype, supertype);
    }

    @Override
    public Boolean visitDeclared_Null(
            AnnotatedDeclaredType subtype, AnnotatedNullType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitDeclared_Primitive(
            AnnotatedDeclaredType subtype, AnnotatedPrimitiveType supertype, Void p) {
        AnnotatedTypeMirror unboxedType;
        try {
            unboxedType = subtype.atypeFactory.getUnboxedType(subtype);
        } catch (IllegalArgumentException ex) {
            throw new BugInCF(
                    "DefaultTypeHierarchy: subtype isn't a boxed type: subtype: %s superType: %s",
                    subtype, supertype);
        }
        return isPrimarySubtype(unboxedType, supertype);
    }

    @Override
    public Boolean visitDeclared_Typevar(
            AnnotatedDeclaredType subtype, AnnotatedTypeVariable supertype, Void p) {
        return visitType_Typevar(subtype, supertype);
    }

    @Override
    public Boolean visitDeclared_Union(
            AnnotatedDeclaredType subtype, AnnotatedUnionType supertype, Void p) {
        AnnotatedDeclaredType alternative = findSuperclassAlternative(subtype, supertype);
        return alternative != null
                ? isSubtype(subtype, alternative, currentTop)
                : isSubtypeOfUnionLub(subtype, supertype);
    }

    @Override
    public Boolean visitDeclared_Wildcard(
            AnnotatedDeclaredType subtype, AnnotatedWildcardType supertype, Void p) {
        return visitType_Wildcard(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // Intersection as subtype
    @Override
    public Boolean visitIntersection_Declared(
            AnnotatedIntersectionType subtype, AnnotatedDeclaredType supertype, Void p) {
        return visitIntersection_Type(subtype, supertype);
    }

    @Override
    public Boolean visitIntersection_Primitive(
            AnnotatedIntersectionType subtype, AnnotatedPrimitiveType supertype, Void p) {
        for (AnnotatedTypeMirror subtypeBound : subtype.getBounds()) {
            if (TypesUtils.isBoxedPrimitive(subtypeBound.getUnderlyingType())
                    && isSubtype(subtypeBound, supertype, currentTop)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Boolean visitIntersection_Intersection(
            AnnotatedIntersectionType subtype, AnnotatedIntersectionType supertype, Void p) {
        Types types = checker.getTypeUtils();
        for (AnnotatedTypeMirror superBound : supertype.getBounds()) {
            // The erasure of a type variable, such as Object, does not tell which bounds of the
            // subtype have to be a subtype of it.
            if (superBound.getKind() == TypeKind.TYPEVAR
                    && !visitIntersection_Type(subtype, superBound)) {
                return false;
            }
        }
        for (AnnotatedTypeMirror subBound : subtype.getBounds()) {
            TypeMirror subBoundTM = subBound.getUnderlyingType();
            for (AnnotatedTypeMirror superBound : supertype.getBounds()) {
                if (superBound.getKind() != TypeKind.TYPEVAR
                        && TypesUtils.isErasedSubtype(
                                subBoundTM, superBound.getUnderlyingType(), types)
                        && !isSubtype(subBound, superBound, currentTop)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public Boolean visitIntersection_Null(
            AnnotatedIntersectionType subtype, AnnotatedNullType supertype, Void p) {
        // this can occur through capture conversion/comparing bounds
        for (AnnotatedTypeMirror bound : subtype.getBounds()) {
            if (isPrimarySubtype(bound, supertype)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Boolean visitIntersection_Typevar(
            AnnotatedIntersectionType subtype, AnnotatedTypeVariable supertype, Void p) {
        return visitIntersection_Type(subtype, supertype);
    }

    @Override
    public Boolean visitIntersection_Union(
            AnnotatedIntersectionType subtype, AnnotatedUnionType supertype, Void p) {
        // For example, inferring T for the arguments `e` and `f` of
        //   <T> T two(T t, T u)
        // where e and f are multi-catch parameters with different alternatives, all of which
        // implement the same interface.
        for (AnnotatedTypeMirror bound : subtype.getBounds()) {
            AnnotatedDeclaredType alternative = findSuperclassAlternative(bound, supertype);
            if (alternative != null) {
                return isSubtype(bound, alternative, currentTop);
            }
        }
        // Do not compare each bound with the union type: a bound such as RuntimeException does not
        // have the other supertypes that the alternatives have in common.
        return isSubtypeOfUnionLub(subtype, supertype);
    }

    @Override
    public Boolean visitIntersection_Wildcard(
            AnnotatedIntersectionType subtype, AnnotatedWildcardType supertype, Void p) {
        return visitIntersection_Type(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // Null as subtype
    @Override
    public Boolean visitNull_Array(
            AnnotatedNullType subtype, AnnotatedArrayType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitNull_Declared(
            AnnotatedNullType subtype, AnnotatedDeclaredType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitNull_Typevar(
            AnnotatedNullType subtype, AnnotatedTypeVariable supertype, Void p) {
        return visitType_Typevar(subtype, supertype);
    }

    @Override
    public Boolean visitNull_Wildcard(
            AnnotatedNullType subtype, AnnotatedWildcardType supertype, Void p) {
        return visitType_Wildcard(subtype, supertype);
    }

    @Override
    public Boolean visitNull_Null(AnnotatedNullType subtype, AnnotatedNullType supertype, Void p) {
        // this can occur when comparing typevar lower bounds since they are usually null types
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitNull_Union(
            AnnotatedNullType subtype, AnnotatedUnionType supertype, Void p) {
        for (AnnotatedDeclaredType supertypeAltern : supertype.getAlternatives()) {
            if (isSubtype(subtype, supertypeAltern, currentTop)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Boolean visitNull_Intersection(
            AnnotatedNullType subtype, AnnotatedIntersectionType supertype, Void p) {
        if (!isPrimarySubtype(subtype, supertype)) {
            return false;
        }
        // The primary annotation is only an upper bound for a type variable without one.
        for (AnnotatedTypeMirror bound : supertype.getBounds()) {
            if (bound.getKind() == TypeKind.TYPEVAR && !isSubtype(subtype, bound, currentTop)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Boolean visitNull_Primitive(
            AnnotatedNullType subtype, AnnotatedPrimitiveType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // Primitive as subtype
    @Override
    public Boolean visitPrimitive_Declared(
            AnnotatedPrimitiveType subtype, AnnotatedDeclaredType supertype, Void p) {
        AnnotatedTypeFactory atypeFactory = subtype.atypeFactory;
        Types types = atypeFactory.types;
        AnnotatedPrimitiveType narrowedType = subtype;
        if (TypesUtils.isBoxedPrimitive(supertype.getUnderlyingType())) {
            TypeMirror unboxedSuper = types.unboxedType(supertype.getUnderlyingType());
            if (unboxedSuper.getKind() != subtype.getKind()
                    && TypesUtils.canBeNarrowingPrimitiveConversion(unboxedSuper, types)) {
                narrowedType = atypeFactory.getNarrowedPrimitive(subtype, unboxedSuper);
            }
        }
        AnnotatedTypeMirror boxedSubtype = atypeFactory.getBoxedType(narrowedType);
        return isPrimarySubtype(boxedSubtype, supertype);
    }

    @Override
    public Boolean visitPrimitive_Primitive(
            AnnotatedPrimitiveType subtype, AnnotatedPrimitiveType supertype, Void p) {
        return isPrimarySubtype(subtype, supertype);
    }

    @Override
    public Boolean visitPrimitive_Intersection(
            AnnotatedPrimitiveType subtype, AnnotatedIntersectionType supertype, Void p) {
        return visitType_Intersection(subtype, supertype);
    }

    @Override
    public Boolean visitPrimitive_Typevar(
            AnnotatedPrimitiveType subtype, AnnotatedTypeVariable supertype, Void p) {
        // As for any other type, the value has to be below the lower bound of the type variable,
        // such as the capture of `? super Integer`, as it is assignable to every type that the
        // type variable stands for. A primitive is assignable to a type variable only if it has
        // such a lower bound.
        if (supertype.getLowerBound().getKind() != TypeKind.NULL) {
            return AtmCombo.accept(subtype, supertype.getLowerBound(), null, this);
        }
        return AtmCombo.accept(subtype, supertype.getUpperBound(), null, this);
    }

    @Override
    public Boolean visitPrimitive_Wildcard(
            AnnotatedPrimitiveType subtype, AnnotatedWildcardType supertype, Void p) {
        if (shouldIgnoreRawTypeArgs(supertype)) {
            return true;
        }
        // This can occur when passing a primitive to a method on a raw type (see test
        // checker/tests/nullness/RawAndPrimitive.java).  This can also occur because we don't box
        // primitives when we should and don't capture convert.
        return isPrimarySubtype(subtype, supertype.getSuperBound());
    }

    // ------------------------------------------------------------------------
    // Union as subtype
    @Override
    public Boolean visitUnion_Declared(
            AnnotatedUnionType subtype, AnnotatedDeclaredType supertype, Void p) {
        // The type of a method that is called on a union type, including the type of its receiver,
        // is computed from the first alternative. The type arguments of another alternative can be
        // of different classes: for A | B, where A implements Iterable<String> and B implements
        // Iterable<Integer>, the receiver type of iterator() is Iterable<String>. An alternative
        // that implements a raw Iterable is assignable to that type, but not a subtype of it.
        Types types = checker.getTypeUtils();
        for (AnnotatedDeclaredType alternative : subtype.getAlternatives()) {
            if (!types.isAssignable(
                    alternative.getUnderlyingType(), supertype.getUnderlyingType())) {
                return false;
            }
        }
        return visitUnion_Type(subtype, supertype);
    }

    @Override
    public Boolean visitUnion_Intersection(
            AnnotatedUnionType subtype, AnnotatedIntersectionType supertype, Void p) {
        // For example:
        // <T extends Throwable & Cloneable> void method(T param) {}
        // ...
        // catch (Exception1 | Exception2 union) { // Assuming Exception1 and Exception2 implement
        // Cloneable
        //   method(union);
        // This case happens when checking that the inferred type argument is a subtype of the
        // declared type argument of method.
        // See org.checkerframework.common.basetype.BaseTypeVisitor#checkTypeArguments
        return visitUnion_Type(subtype, supertype);
    }

    @Override
    public Boolean visitUnion_Union(
            AnnotatedUnionType subtype, AnnotatedUnionType supertype, Void p) {
        // For example:
        // <T> void method(T param) {}
        // ...
        // catch (Exception1 | Exception2 union) {
        //   method(union);
        // This case happens when checking the arguments to method after type variable substitution
        return visitUnion_Type(subtype, supertype);
    }

    @Override
    public Boolean visitUnion_Wildcard(
            AnnotatedUnionType subtype, AnnotatedWildcardType supertype, Void p) {
        // For example:
        // } catch (RuntimeException | IOException e) {
        //     ArrayList<? super Exception> lWildcard = new ArrayList<>();
        //     lWildcard.add(e);

        return visitType_Wildcard(subtype, supertype);
    }

    @Override
    public Boolean visitUnion_Typevar(
            AnnotatedUnionType subtype, AnnotatedTypeVariable supertype, Void p) {
        // For example:
        // } catch (RuntimeException | IOException e) {
        //     ArrayList<? super Exception> lWildcard = new ArrayList<>();
        //     lWildcard.add(e);

        return visitType_Typevar(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // typevar as subtype
    @Override
    public Boolean visitTypevar_Declared(
            AnnotatedTypeVariable subtype, AnnotatedDeclaredType supertype, Void p) {
        return visitTypevar_Type(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Intersection(
            AnnotatedTypeVariable subtype, AnnotatedIntersectionType supertype, Void p) {
        // This can happen when checking type param bounds.
        return visitType_Intersection(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Primitive(
            AnnotatedTypeVariable subtype, AnnotatedPrimitiveType supertype, Void p) {
        return visitTypevar_Type(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Array(
            AnnotatedTypeVariable subtype, AnnotatedArrayType supertype, Void p) {
        // This happens when the type variable is a captured wildcard.
        return visitTypevar_Type(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Typevar(
            AnnotatedTypeVariable subtype, AnnotatedTypeVariable supertype, Void p) {
        TypeMirror subTM = subtype.getUnderlyingType();
        TypeMirror superTM = supertype.getUnderlyingType();
        if (AnnotatedTypes.haveSameDeclaration(checker.getTypeUtils(), subtype, supertype)) {
            // The underlying types of subtype and supertype are uses of the same type parameter,
            // but they may have different primary annotations.
            return isSubtypeAsSameTypeVariable(subtype, supertype);
        }

        if (AnnotatedTypes.areCorrespondingTypeVariables(
                checker.getProcessingEnvironment().getElementUtils(), subtype, supertype)) {
            if (areEqualInHierarchy(subtype, supertype)) {
                return true;
            }
        }

        boolean superHasLowerBound = supertype.getLowerBound().getKind() != TypeKind.NULL;
        if (TypesUtils.isCapturedTypeVariable(subTM)
                && TypesUtils.isCapturedTypeVariable(superTM)
                && !checker.getTypeUtils().isSubtype(subTM, superTM)) {
            // This case happens when the captured type variables should be the same type, but
            // each capture conversion of the same type creates new ones: for example, inference
            // and the visitor each capture the type before :: of a method reference. It does not
            // apply if the Java types are subtypes, as for the capture of `? extends T` where T is
            // the other captured type variable: then the checks below compare them.
            if ((subtype.getAnnotationInHierarchy(currentTop) != null
                            || supertype.getAnnotationInHierarchy(currentTop) != null)
                    && haveSameJavaBounds((TypeVariable) subTM, (TypeVariable) superTM)) {
                // Two captures with the same Java bounds: compare them as the same type
                // variable, so that a qualifier written on one of them is compared with a bound of
                // the other, as for "@Nullable CAP <: CAP".
                return isSubtypeAsSameTypeVariable(subtype, supertype);
            }
            // For a supertype with a lower bound L, being within its bounds only shows that L is
            // a subtype of the subtype, unless the two captures should be the same type; the
            // subtype is otherwise compared with L and with its own upper bound below.
            if ((!superHasLowerBound
                            || haveSameJavaBounds((TypeVariable) subTM, (TypeVariable) superTM))
                    && isContainedWithinBounds(
                            subtype, supertype.getLowerBound(), supertype.getUpperBound(), false)) {
                return true;
            }
        }

        if (superHasLowerBound) {
            if (visit(subtype, supertype.getLowerBound(), p)) {
                return true;
            }
            // The subtype may still be a subtype through its upper bound, as the capture of
            // `? extends CAP` is a subtype of CAP.
            if (subtype.getUpperBound().getKind() != TypeKind.TYPEVAR) {
                return false;
            }
        }
        // check that the upper bound of the subtype is below the lower bound of the supertype
        return visitTypevar_Type(subtype, supertype);
    }

    /**
     * Returns true if {@code inside} is a use of the captured type variable {@code outside}. For
     * invariant containment, this includes another capture with the same Java bounds, as when
     * inference and the visitor each capture the same type.
     *
     * @param inside the contained type argument
     * @param outside a captured type variable
     * @param canBeCovariant whether {@code inside} may be a subtype of {@code outside}
     * @return true if {@code inside} is a use of the captured type variable {@code outside}
     */
    private boolean isSameCapture(
            AnnotatedTypeMirror inside, AnnotatedTypeVariable outside, boolean canBeCovariant) {
        if (inside.getKind() != TypeKind.TYPEVAR) {
            return false;
        }
        AnnotatedTypeVariable insideTypeVar = (AnnotatedTypeVariable) inside;
        if (AnnotatedTypes.haveSameDeclaration(checker.getTypeUtils(), insideTypeVar, outside)) {
            return true;
        }
        return !canBeCovariant
                && TypesUtils.isCapturedTypeVariable(insideTypeVar.getUnderlyingType())
                && haveSameJavaBounds(
                        insideTypeVar.getUnderlyingType(), outside.getUnderlyingType());
    }

    /**
     * Returns true if the two type variables have the same Java upper bounds and the same Java
     * lower bounds.
     *
     * @param a a type variable
     * @param b a type variable
     * @return true if {@code a} and {@code b} have the same upper and the same lower bounds
     */
    private boolean haveSameJavaBounds(TypeVariable a, TypeVariable b) {
        Types types = checker.getTypeUtils();
        return types.isSameType(a.getUpperBound(), b.getUpperBound())
                && types.isSameType(a.getLowerBound(), b.getLowerBound());
    }

    /**
     * Returns true if {@code subtype} is a subtype of {@code supertype} in the current hierarchy,
     * comparing them as two uses of the same type variable that may have different primary
     * annotations: the bounds are the same, so a primary annotation of one is compared with the
     * corresponding bound of the other.
     *
     * @param subtype a use of a type variable
     * @param supertype a use of the same type variable, or of a captured type variable that should
     *     be the same as {@code subtype}
     * @return true if {@code subtype} is a subtype of {@code supertype} in the current hierarchy
     */
    private boolean isSubtypeAsSameTypeVariable(
            AnnotatedTypeVariable subtype, AnnotatedTypeVariable supertype) {
        TypeMirror subTM = subtype.getUnderlyingType();
        TypeMirror superTM = supertype.getUnderlyingType();
        AnnotationMirror subtypeAnno = subtype.getAnnotationInHierarchy(currentTop);
        boolean subtypeHasAnno = subtypeAnno != null;
        AnnotationMirror supertypeAnno = supertype.getAnnotationInHierarchy(currentTop);
        boolean supertypeHasAnno = supertypeAnno != null;

        if (subtypeHasAnno && supertypeHasAnno) {
            // If both have primary annotations then just check the primary annotations
            // as the bounds are the same.
            return isPrimarySubtype(subtype, supertype);
        } else if (!subtypeHasAnno && !supertypeHasAnno) {
            // Two unannotated uses of the same type parameter need to compare
            // both upper and lower bounds.

            // Upper bound of the subtype needs to be below the upper bound of the supertype.
            if (!qualHierarchy.isSubtypeShallow(
                    subtype.getEffectiveAnnotationInHierarchy(currentTop),
                    subTM,
                    supertype.getEffectiveAnnotationInHierarchy(currentTop),
                    superTM)) {
                return false;
            }

            // Lower bound of the subtype needs to be below the lower bound of the supertype.
            // TODO: Think through this and add better test coverage.
            AnnotationMirrorSet subLBs =
                    AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, subtype);
            AnnotationMirror subLB = qualHierarchy.findAnnotationInHierarchy(subLBs, currentTop);
            AnnotationMirrorSet superLBs =
                    AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, supertype);
            AnnotationMirror superLB =
                    qualHierarchy.findAnnotationInHierarchy(superLBs, currentTop);
            return qualHierarchy.isSubtypeShallow(subLB, subTM, superLB, superTM);
        } else if (subtypeHasAnno && !supertypeHasAnno) {
            // This is the case "@A T <: T" where T is a type variable.
            // TODO: should this also test the upper bounds?
            AnnotationMirrorSet superLBs =
                    AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, supertype);
            AnnotationMirror superLB =
                    qualHierarchy.findAnnotationInHierarchy(superLBs, currentTop);
            return qualHierarchy.isSubtypeShallow(subtypeAnno, subTM, superLB, superTM);
        } else if (!subtypeHasAnno && supertypeHasAnno) {
            // This is the case "T <: @A T" where T is a type variable.
            // TODO: should this also test the lower bounds?
            return qualHierarchy.isSubtypeShallow(
                    subtype.getEffectiveAnnotationInHierarchy(currentTop),
                    subTM,
                    supertypeAnno,
                    superTM);
        } else {
            throw new BugInCF("Unreachable");
        }
    }

    @Override
    public Boolean visitTypevar_Null(
            AnnotatedTypeVariable subtype, AnnotatedNullType supertype, Void p) {
        return visitTypevar_Type(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Union(
            AnnotatedTypeVariable subtype, AnnotatedUnionType supertype, Void p) {
        // For example, inferring T for the arguments `e` and `s` of
        //   <T> T get(T t, Supplier<? extends T> s)
        // where e is a multi-catch parameter and s is a Supplier<? extends RuntimeException>.
        return visitTypevar_Type(subtype, supertype);
    }

    @Override
    public Boolean visitTypevar_Wildcard(
            AnnotatedTypeVariable subtype, AnnotatedWildcardType supertype, Void p) {
        return visitType_Wildcard(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // wildcard as subtype

    @Override
    public Boolean visitWildcard_Array(
            AnnotatedWildcardType subtype, AnnotatedArrayType supertype, Void p) {
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Declared(
            AnnotatedWildcardType subtype, AnnotatedDeclaredType supertype, Void p) {
        if (subtype.isTypeArgOfRawType()) {
            if (ignoreRawTypes) {
                return true;
            } else if (supertype.getTypeArguments().isEmpty()) {
                // visitWildcard_Type doesn't check type arguments from raw types, because the
                // underlying Java types may not be in the correct relationship.  But, if the
                // declared type does not have type arguments, then checking primary annotations is
                // sufficient.
                // For example, if the wildcard is ? extends @Nullable Object and the supertype is
                // @Nullable String, then it is safe to return true. However if the supertype is
                // @NullableList<@NonNull String> then it's not possible to decide if it is a
                // subtype of the wildcard.
                return isSubtypeShallowEffective(subtype, supertype, currentTop);
            }
        }
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Intersection(
            AnnotatedWildcardType subtype, AnnotatedIntersectionType supertype, Void p) {
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Primitive(
            AnnotatedWildcardType subtype, AnnotatedPrimitiveType supertype, Void p) {
        if (subtype.isTypeArgOfRawType()) {
            return isSubtypeShallowEffective(subtype, supertype, currentTop);
        }
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Typevar(
            AnnotatedWildcardType subtype, AnnotatedTypeVariable supertype, Void p) {
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Union(
            AnnotatedWildcardType subtype, AnnotatedUnionType supertype, Void p) {
        // For example, the least upper bound of two List<E1 | E2> with different alternatives is
        // a List<? extends E1 | E2>.
        return visitWildcard_Type(subtype, supertype);
    }

    @Override
    public Boolean visitWildcard_Wildcard(
            AnnotatedWildcardType subtype, AnnotatedWildcardType supertype, Void p) {
        return visitWildcard_Type(subtype, supertype);
    }

    // ------------------------------------------------------------------------
    // These "visit" methods are utility methods that aren't part of the visit interface
    // but that handle cases that more than one visit method shares in common.

    /**
     * An intersection is a supertype if all of its bounds are a supertype of subtype.
     *
     * <p>See {@link #visitIntersection_Type} for why this iterates over the bounds individually
     * rather than checking a single homogenized qualifier: each bound is a structurally distinct
     * Java type, and the recursive subtype check needs a specific bound's full type structure to
     * recurse into, not just its (already homogenized) primary annotation.
     *
     * @param subtype the possible subtype
     * @param supertype the possible supertype
     * @return true {@code subtype} is a subtype of {@code supertype}
     */
    protected boolean visitType_Intersection(
            AnnotatedTypeMirror subtype, AnnotatedIntersectionType supertype) {
        if (isSubtypeVisitHistory.contains(subtype, supertype, currentTop)) {
            return true;
        }
        TypeMirror subTM = subtype.getUnderlyingType();
        Types types = subtype.atypeFactory.types;
        boolean result = true;
        for (AnnotatedTypeMirror bound : supertype.getBounds()) {
            // Only call isSubtype if the Java type is actually a subtype; otherwise,
            // only check primary qualifiers.
            if (TypesUtils.isErasedSubtype(subTM, bound.getUnderlyingType(), types)
                    && !isSubtype(subtype, bound, currentTop)) {
                result = false;
                break;
            }
        }
        isSubtypeVisitHistory.put(subtype, supertype, currentTop, result);
        return result;
    }

    /**
     * Returns the alternative of {@code union} whose class is a superclass of the class of {@code
     * type}. There is at most one, because the alternatives are not subclasses of each other.
     *
     * @param type a type
     * @param union a union type
     * @return the alternative whose class is a superclass of that of {@code type}, or null if there
     *     is none
     */
    private @Nullable AnnotatedDeclaredType findSuperclassAlternative(
            AnnotatedTypeMirror type, AnnotatedUnionType union) {
        Types types = checker.getTypeUtils();
        for (AnnotatedDeclaredType alternative : union.getAlternatives()) {
            if (TypesUtils.isErasedSubtype(
                    type.getUnderlyingType(), alternative.getUnderlyingType(), types)) {
                return alternative;
            }
        }
        return null;
    }

    /**
     * Returns true if {@code subtype} is a subtype of the least upper bound of the alternatives of
     * {@code supertype}. javac treats a union type in a type argument as that least upper bound, so
     * {@code subtype} need not be a subclass of an alternative: it can be {@code RuntimeException}
     * for {@code E1 | E2}.
     *
     * <p>The least upper bound is an intersection type if the alternatives have several supertypes
     * in common, such as {@code RuntimeException & Source<@NonNull String>}. The primary annotation
     * of the union type does not include the qualifiers on the type arguments of those supertypes.
     *
     * @param subtype a type whose class is not a subclass of an alternative of {@code supertype}
     * @param supertype a union type
     * @return true if {@code subtype} is a subtype of the least upper bound of the alternatives
     */
    private boolean isSubtypeOfUnionLub(AnnotatedTypeMirror subtype, AnnotatedUnionType supertype) {
        if (!isPrimarySubtype(subtype, supertype)) {
            return false;
        }
        if (!TypesUtils.hasTypeArguments(supertype.getUnderlyingType())) {
            // The primary annotations are the only ones.
            return true;
        }
        return isSubtype(
                subtype,
                AnnotatedTypes.leastUpperBound(supertype.atypeFactory, supertype),
                currentTop);
    }

    /**
     * An intersection is a subtype if one of its bounds is a subtype of {@code supertype}.
     *
     * <p>This still iterates over every bound even though {@link
     * AnnotatedIntersectionType#getBounds()} has already homogenized their primary annotations to
     * the same qualifier per hierarchy: homogenization makes the <em>qualifier</em> the same no
     * matter which bound is consulted, but the bounds remain structurally distinct Java types (for
     * example, {@code Object} and {@code Cloneable} in {@code Object & Cloneable}), and only one of
     * them may be erased-subtype-comparable to {@code supertype} at all. That bound also carries
     * the full type structure the recursive subtype check needs to recurse into &mdash; type
     * arguments of a generic bound, for instance &mdash; which the intersection type's own primary
     * annotation, a flat per-hierarchy qualifier with no such structure, cannot supply.
     *
     * @param subtype an intersection type
     * @param supertype an annotated type
     * @return true if {@code subtype} is a subtype of {@code supertype}
     */
    protected boolean visitIntersection_Type(
            AnnotatedIntersectionType subtype, AnnotatedTypeMirror supertype) {
        Types types = checker.getTypeUtils();
        TypeMirror superTM = supertype.getUnderlyingType();
        // The primary annotations of the bounds should already be the same as the annotations on
        // the intersection type.
        for (AnnotatedTypeMirror subtypeBound : subtype.getBounds()) {
            if (TypesUtils.isErasedSubtype(subtypeBound.getUnderlyingType(), superTM, types)
                    && isSubtype(subtypeBound, supertype, currentTop)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A type variable is a supertype if its lower bound is above subtype.
     *
     * @param subtype a type that might be a subtype
     * @param supertype a type that might be a supertype
     * @return true if {@code subtype} is a subtype of {@code supertype}
     */
    protected boolean visitType_Typevar(
            AnnotatedTypeMirror subtype, AnnotatedTypeVariable supertype) {
        return isSubtypeCaching(subtype, supertype.getLowerBound());
    }

    /**
     * A type variable is a subtype if its upper bound is below the supertype.
     *
     * @param subtype a type that might be a subtype
     * @param supertype a type that might be a supertype
     * @return true if {@code subtype} is a subtype of {@code supertype}
     */
    protected boolean visitTypevar_Type(
            AnnotatedTypeVariable subtype, AnnotatedTypeMirror supertype) {
        AnnotatedTypeMirror subtypeUpperBound = subtype.getUpperBound();
        if (TypesUtils.isBoxedPrimitive(subtypeUpperBound.getUnderlyingType())
                && supertype instanceof AnnotatedPrimitiveType) {
            subtypeUpperBound =
                    subtype.atypeFactory.getUnboxedType((AnnotatedDeclaredType) subtypeUpperBound);
        }
        if (supertype.getKind() == TypeKind.DECLARED
                && TypesUtils.getTypeElement(supertype.getUnderlyingType()).getKind()
                        == ElementKind.INTERFACE) {
            // The supertype is an interface.
            subtypeUpperBound = getNonWildcardOrTypeVarUpperBound(subtypeUpperBound);
            if (subtypeUpperBound.getKind() == TypeKind.INTERSECTION) {
                // Only compare the primary annotations.
                Types types = checker.getTypeUtils();
                TypeMirror superTM = supertype.getUnderlyingType();
                for (AnnotatedTypeMirror bound :
                        ((AnnotatedIntersectionType) subtypeUpperBound).getBounds()) {
                    // Make sure the upper bound is no wildcard or type variable.
                    bound = getNonWildcardOrTypeVarUpperBound(bound);
                    if (TypesUtils.isErasedSubtype(bound.getUnderlyingType(), superTM, types)
                            && isPrimarySubtype(bound, supertype)) {
                        return true;
                    }
                }
                return false;
            }
        }
        try {
            return isSubtypeCaching(subtypeUpperBound, supertype);
        } catch (BugInCF e) {
            if (TypesUtils.isCapturedTypeVariable(subtype.underlyingType)) {
                // The upper bound of captured type variable may be computed incorrectly by javac.
                // javac computes the upper bound as a declared type, when it should be an
                // intersection type.
                // (This is a bug in the GLB algorithm; see
                // https://bugs.openjdk.org/browse/JDK-8039222)
                // In this case, the upperbound is not a subtype of `supertype` and the Checker
                // Framework crashes. So catch that crash and just return false.
                // TODO: catch the problem more locally.
                return false;
            }
            throw e;
        }
    }

    /**
     * If {@code type} is a type variable or wildcard recur on its upper bound until an upper bound
     * is found that is neither a type variable nor a wildcard.
     *
     * @param type the type
     * @return if {@code type} is a type variable or wildcard, recur on its upper bound until an
     *     upper bound is found that is neither a type variable nor a wildcard. Otherwise, return
     *     {@code type} itself.
     */
    private AnnotatedTypeMirror getNonWildcardOrTypeVarUpperBound(AnnotatedTypeMirror type) {
        while (type.getKind() == TypeKind.TYPEVAR || type.getKind() == TypeKind.WILDCARD) {
            if (type.getKind() == TypeKind.TYPEVAR) {
                type = ((AnnotatedTypeVariable) type).getUpperBound();
            }
            if (type.getKind() == TypeKind.WILDCARD) {
                type = ((AnnotatedWildcardType) type).getExtendsBound();
            }
        }
        return type;
    }

    /**
     * A union type is a subtype if ALL of its alternatives are subtypes of supertype.
     *
     * @param subtype the potential subtype to check
     * @param supertype the supertype to check
     * @return true if all the alternatives of subtype are subtypes of supertype
     */
    protected boolean visitUnion_Type(AnnotatedUnionType subtype, AnnotatedTypeMirror supertype) {
        return areAllSubtypes(subtype.getAlternatives(), supertype);
    }

    /**
     * Check a wildcard type's relation against a subtype.
     *
     * @param subtype the potential subtype to check
     * @param supertype the wildcard supertype to check
     * @return true if the subtype is a subtype of the supertype's super bound
     */
    protected boolean visitType_Wildcard(
            AnnotatedTypeMirror subtype, AnnotatedWildcardType supertype) {
        if (supertype.isTypeArgOfRawType()) {
            return ignoreRawTypes;
        }
        return isSubtype(subtype, supertype.getSuperBound(), currentTop);
    }

    /**
     * Check a wildcard type's relation against a supertype.
     *
     * @param subtype the potential wildcard subtype to check
     * @param supertype the supertype to check
     * @return true if the subtype's extends bound is a subtype of the supertype
     */
    protected boolean visitWildcard_Type(
            AnnotatedWildcardType subtype, AnnotatedTypeMirror supertype) {
        if (subtype.isTypeArgOfRawType()) {
            return ignoreRawTypes;
        }

        if (supertype.getKind() == TypeKind.WILDCARD) {
            // This can happen at a method invocation where a type variable in the method
            // declaration is substituted with a wildcard.
            // For example:
            //   <T> void method(Gen<T> t) {}
            //   Gen<?> x;
            //   method(x);
            // visitWildcard_Type is called when checking the method call `method(x)`,
            // and also when checking lambdas.

            boolean subtypeHasAnno = subtype.getAnnotationInHierarchy(currentTop) != null;
            boolean supertypeHasAnno = supertype.getAnnotationInHierarchy(currentTop) != null;

            if (subtypeHasAnno && supertypeHasAnno) {
                // If both have primary annotations then just check the primary annotations
                // as the bounds are the same.
                return isPrimarySubtype(subtype, supertype);
            } else if (!subtypeHasAnno
                    && !supertypeHasAnno
                    && areEqualInHierarchy(subtype, supertype)) {
                // Two unannotated uses of wildcard types are the same type
                return true;
            }
        }

        return isSubtype(subtype.getExtendsBound(), supertype, currentTop);
    }
}
