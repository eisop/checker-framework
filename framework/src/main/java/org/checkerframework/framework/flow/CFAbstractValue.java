package org.checkerframework.framework.flow;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.analysis.AbstractValue;
import org.checkerframework.dataflow.analysis.Analysis;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.plumelib.util.StringsPlume;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.Types;

/**
 * An implementation of an abstract value used by the Checker Framework
 * org.checkerframework.dataflow analysis.
 *
 * <p>A value holds a set of annotations and a type mirror. The set of annotations represents the
 * primary annotation on a type; therefore, the set of annotations must have an annotation for each
 * hierarchy unless the type mirror is a type variable or a wildcard that extends a type variable.
 * Both type variables and wildcards may be missing a primary annotation. For this set of
 * annotations, there is an additional constraint that only wildcards that extend type variables can
 * be missing annotations.
 *
 * <p>In order to compute {@link #leastUpperBound(CFAbstractValue)} and {@link
 * #mostSpecific(CFAbstractValue, CFAbstractValue)}, the case where one value has an annotation in a
 * hierarchy and the other does not must be handled. For type variables, the {@link
 * AnnotatedTypeVariable} for the declaration of the type variable is used. The {@link
 * AnnotatedTypeVariable} is computed using the type mirror. For wildcards, it is not always
 * possible to get the {@link AnnotatedWildcardType} for the type mirror. However, a
 * CFAbstractValue's type mirror is only a wildcard if the type of some expression is a wildcard.
 * The type of an expression is only a wildcard because the Checker Framework does not implement
 * capture conversion. For these uses of uncaptured wildcards, only the primary annotation on the
 * upper bound is ever used. So, the set of annotations represents the primary annotation on the
 * wildcard's upper bound. If that upper bound is a type variable, then the set of annotations could
 * be missing an annotation in a hierarchy.
 *
 * @param <V> the values that this CFAbstractValue wraps
 */
public abstract class CFAbstractValue<V extends CFAbstractValue<V>> implements AbstractValue<V> {

    /** The analysis class this value belongs to. */
    protected final CFAbstractAnalysis<V, ?, ?> analysis;

    /** The underlying (Java) type in this abstract value. */
    protected final TypeMirror underlyingType;

    /** The annotations in this abstract value. */
    protected final AnnotationMirrorSet annotations;

    /**
     * Cached hash code. Lazily computed on first call to {@link #hashCode()} and gated by {@link
     * #hashCodeComputed}.
     */
    private transient int hashCodeCache = 0;

    /** True if {@link #hashCodeCache} contains the current hash code. */
    private transient boolean hashCodeComputed = false;

    /**
     * Creates a new CFAbstractValue.
     *
     * @param analysis the analysis class this value belongs to
     * @param annotations the annotations in this abstract value
     * @param underlyingType the underlying (Java) type in this abstract value
     */
    @SuppressWarnings("this-escape")
    protected CFAbstractValue(
            CFAbstractAnalysis<V, ?, ?> analysis,
            AnnotationMirrorSet annotations,
            TypeMirror underlyingType) {
        this.analysis = analysis;
        this.annotations = annotations;
        this.underlyingType = underlyingType;

        assert validateSet(
                        this.getAnnotations(), this.getUnderlyingType(), analysis.getTypeFactory())
                : "Encountered invalid type: "
                        + underlyingType
                        + " annotations: "
                        + StringsPlume.join(", ", annotations);
    }

    /**
     * Returns true if the set has an annotation from every hierarchy (or if it doesn't need to);
     * returns false if the set is missing an annotation from some hierarchy.
     *
     * @param annos a set of annotations
     * @param typeMirror where the annotations are written
     * @param atypeFactory the type factory
     * @return true if no annotations are missing
     */
    public static boolean validateSet(
            AnnotationMirrorSet annos, TypeMirror typeMirror, AnnotatedTypeFactory atypeFactory) {

        boolean canBeMissing = canBeMissingAnnotations(typeMirror);
        if (canBeMissing) {
            return true;
        }

        // TODO: temporarily disable stricter size comparison.
        // if (annos.size() != hierarchy.getTopAnnotations().size()) {
        //     return false;
        // }

        // The size of the set matches, but maybe it contains multiple annos of one
        // hierarchy and none of another.
        QualifierHierarchy qualHierarchy = atypeFactory.getQualifierHierarchy();
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror anno = qualHierarchy.findAnnotationInHierarchy(annos, top);
            if (anno == null) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns true if the set of annotations can be missing an annotation for any hierarchy.
     *
     * @return true if the set of annotations can be missing an annotation
     */
    public boolean canBeMissingAnnotations() {
        return canBeMissingAnnotations(underlyingType);
    }

    /**
     * Returns true if it is OK for the given type mirror not to be annotated, such as for VOID,
     * NONE, PACKAGE, TYPEVAR, and some WILDCARD.
     *
     * @param typeMirror a type
     * @return true if it is OK for the given type mirror not to be annotated
     */
    private static boolean canBeMissingAnnotations(TypeMirror typeMirror) {
        if (typeMirror == null) {
            return false;
        }
        if (typeMirror.getKind() == TypeKind.VOID
                || typeMirror.getKind() == TypeKind.NONE
                || typeMirror.getKind() == TypeKind.PACKAGE) {
            return true;
        }
        if (typeMirror.getKind() == TypeKind.WILDCARD) {
            return canBeMissingAnnotations(((WildcardType) typeMirror).getExtendsBound());
        }
        return typeMirror.getKind() == TypeKind.TYPEVAR;
    }

    /**
     * Returns a set of annotations. If {@link #canBeMissingAnnotations()} returns true, then the
     * set of annotations may not have an annotation for every hierarchy.
     *
     * <p>To get the single annotation in a particular hierarchy, use {@link
     * QualifierHierarchy#findAnnotationInHierarchy}.
     *
     * @return a set of annotations
     */
    @Pure
    public AnnotationMirrorSet getAnnotations() {
        return annotations;
    }

    @Pure
    public TypeMirror getUnderlyingType() {
        return underlyingType;
    }

    // efficiency pre-test
    @SuppressWarnings({"interning:not.interned", "TypeEquals"})
    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof CFAbstractValue)) {
            return false;
        }

        CFAbstractValue<?> other = (CFAbstractValue<?>) obj;
        if (this.getUnderlyingType() != other.getUnderlyingType()
                && !analysis.getTypes()
                        .isSameType(this.getUnderlyingType(), other.getUnderlyingType())) {
            return false;
        }
        return AnnotationUtils.areSame(this.getAnnotations(), other.getAnnotations());
    }

    @Pure
    @Override
    public int hashCode() {
        if (!hashCodeComputed) {
            int h = annotations.hashCode();
            h = 31 * h + (underlyingType == null ? 0 : underlyingType.hashCode());
            hashCodeCache = h == 0 ? 1 : h;
            hashCodeComputed = true;
        }
        return hashCodeCache;
    }

    /**
     * Returns the string representation, using fully-qualified names.
     *
     * @return the string representation, using fully-qualified names
     */
    @SideEffectFree
    public String toStringFullyQualified() {
        return "CFAV{" + annotations + ", " + underlyingType + '}';
    }

    /**
     * Returns the string representation, using simple (not fully-qualified) names.
     *
     * @return the string representation, using simple (not fully-qualified) names
     */
    @SideEffectFree
    public String toStringSimple() {
        return "CFAV{"
                + AnnotationUtils.toStringSimple(annotations)
                + ", "
                + TypesUtils.simpleTypeName(underlyingType)
                + '}';
    }

    /**
     * Returns the string representation.
     *
     * @return the string representation
     */
    @SideEffectFree
    @Override
    public String toString() {
        return toStringSimple();
    }

    /**
     * Returns this value as a {@code V}.
     *
     * @return this value
     */
    @SuppressWarnings({
        "unchecked", // V is the type of this value
        // The cast type has the qualifiers of `this`, which V need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    private V thisAsV() {
        return (V) this;
    }

    /**
     * Returns the more specific of two values {@code this} and {@code other}. If they do not
     * contain information for all hierarchies, then it is possible that information from both
     * {@code this} and {@code other} are taken.
     *
     * <p>If neither of the two is more specific for one of the hierarchies (i.e., if the two are
     * incomparable as determined by {@link QualifierHierarchy#isSubtypeShallow(AnnotationMirror,
     * TypeMirror, AnnotationMirror, TypeMirror)}, then the respective value from {@code backup} is
     * used.
     *
     * @param other the other value to obtain information from
     * @param backup the value to use if {@code this} and {@code other} are incomparable
     * @return the more specific of two values {@code this} and {@code other}
     */
    public V mostSpecific(@Nullable V other, @Nullable V backup) {
        if (other == null) {
            return thisAsV();
        }
        TypeMirror thisType = this.getUnderlyingType();
        TypeMirror otherType = other.getUnderlyingType();
        TypeMirror mostSpecifTypeMirror;
        // Reference-identity fast path: if both values share the same TypeMirror reference
        // (the common case for assignments, refinement of a single variable, etc.), we can
        // skip up to four javac calls into Types.isAssignable / TypesUtils.isErasedSubtype.
        // identity fast path
        @SuppressWarnings({"interning:not.interned", "TypeEquals"})
        boolean sameTM = (thisType == otherType);
        if (sameTM) {
            mostSpecifTypeMirror = thisType;
        } else {
            Types types = analysis.getTypes();
            if (types.isAssignable(thisType, otherType)) {
                mostSpecifTypeMirror = thisType;
            } else if (types.isAssignable(otherType, thisType)) {
                mostSpecifTypeMirror = otherType;
            } else if (TypesUtils.isErasedSubtype(thisType, otherType, types)) {
                mostSpecifTypeMirror = thisType;
            } else if (TypesUtils.isErasedSubtype(otherType, thisType, types)) {
                mostSpecifTypeMirror = otherType;
            } else {
                mostSpecifTypeMirror = thisType;
            }
            if (mostSpecifTypeMirror.getKind() == TypeKind.INTERSECTION) {
                // One value is that of a type variable B, and the other one has the type
                // `B & Named`. The result is a value of B, too, whose annotations can be missing,
                // unlike those of an intersection type.
                if (thisType.getKind() == TypeKind.TYPEVAR) {
                    mostSpecifTypeMirror = thisType;
                } else if (otherType.getKind() == TypeKind.TYPEVAR) {
                    mostSpecifTypeMirror = otherType;
                }
            }
        }

        MostSpecificVisitor ms = new MostSpecificVisitor(backup);
        AnnotationMirrorSet mostSpecific =
                ms.combineSets(
                        thisType,
                        this.getAnnotations(),
                        otherType,
                        other.getAnnotations(),
                        canBeMissingAnnotations(mostSpecifTypeMirror));
        if (ms.error) {
            // return null because `ms.error` is only set to true when `backup` is null.
            return null;
        }
        return analysis.createAbstractValue(mostSpecific, mostSpecifTypeMirror);
    }

    /** Computes the most specific annotations. */
    private class MostSpecificVisitor extends AnnotationSetCombiner {
        /** If set to true, then this visitor was unable to find a most specific annotation. */
        boolean error = false;

        /** Set of annotations to use if a most specific value cannot be found. */
        final @Nullable AnnotationMirrorSet backupAMSet;

        /**
         * Create a {@link MostSpecificVisitor}.
         *
         * @param backup value to use if no most specific value is found
         */
        MostSpecificVisitor(@Nullable V backup) {
            if (backup != null) {
                this.backupAMSet = backup.getAnnotations();
            } else {
                this.backupAMSet = null;
            }
        }

        /**
         * Returns the backup annotation that is in the same hierarchy as {@code top}.
         *
         * @param top an annotation
         * @return the backup annotation that is in the same hierarchy as {@code top}
         */
        private @Nullable AnnotationMirror getBackupAnnoIn(AnnotationMirror top) {
            if (backupAMSet == null) {
                // If there is no backup value, but one is required, then the resulting set will
                // not be the most specific.  Indicate this with the error.
                error = true;
                return null;
            }
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            return qualHierarchy.findAnnotationInHierarchy(backupAMSet, top);
        }

        @Override
        protected @Nullable AnnotationMirror combineTwoAnnotations(
                AnnotationMirror a,
                TypeMirror aTypeMirror,
                AnnotationMirror b,
                TypeMirror bTypeMirror,
                AnnotationMirror top) {
            if (aTypeMirror == null) {
                throw new NullPointerException("combineTwoAnnotations: aTypeMirror==null");
            }
            if (bTypeMirror == null) {
                throw new NullPointerException("combineTwoAnnotations: bTypeMirror==null");
            }
            GenericAnnotatedTypeFactory<?, ?, ?, ?> gatf = analysis.getTypeFactory();
            QualifierHierarchy qualHierarchy = gatf.getQualifierHierarchy();
            if (gatf.hasQualifierParameterInHierarchy(TypesUtils.getTypeElement(aTypeMirror), top)
                    && gatf.hasQualifierParameterInHierarchy(
                            TypesUtils.getTypeElement(bTypeMirror), top)) {
                // Both types have qualifier parameters, so they are related by invariance rather
                // than subtyping.
                if (qualHierarchy.isSubtypeShallow(a, aTypeMirror, b, bTypeMirror)
                        && qualHierarchy.isSubtypeShallow(b, bTypeMirror, a, aTypeMirror)) {
                    return b;
                }
            } else if (qualHierarchy.isSubtypeShallow(a, aTypeMirror, b, bTypeMirror)) {
                // `a` may not be a subtype of `b`, if one of the type mirrors isn't relevant,
                // so return the lower of the two.
                return lowestQualifier(a, b);
            } else if (qualHierarchy.isSubtypeShallow(b, bTypeMirror, a, aTypeMirror)) {
                // `b` may not be a subtype of `a`, if one of the type mirrors isn't relevant,
                // so return the lower of the two.
                return lowestQualifier(a, b);
            }
            return getBackupAnnoIn(top);
        }

        /**
         * Returns the qualifier that is the lowest in the hierarchy. If the two qualifiers are not
         * comparable, then returns the qualifier that is ordered first by {@link
         * AnnotationUtils#compareAnnotationMirrors(AnnotationMirror, AnnotationMirror)}.
         *
         * <p>This is similar to glb, but one of the given qualifiers is always returned.
         *
         * @param qual1 a qualifier
         * @param qual2 a qualifier
         * @return the qualifier that is the lowest in the hierarchy
         */
        private final AnnotationMirror lowestQualifier(
                AnnotationMirror qual1, AnnotationMirror qual2) {
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            if (qualHierarchy.isSubtypeQualifiersOnly(qual1, qual2)) {
                return qual1;
            } else if (qualHierarchy.isSubtypeQualifiersOnly(qual2, qual1)) {
                return qual2;
            } else {
                int i = AnnotationUtils.compareAnnotationMirrors(qual1, qual2);
                if (i > 0) {
                    return qual2;
                } else {
                    return qual1;
                }
            }
        }

        @Override
        protected @Nullable AnnotationMirror combineTwoTypeVars(
                AnnotatedTypeVariable aAtv,
                AnnotatedTypeVariable bAtv,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            if (canCombinedSetBeMissingAnnos) {
                return null;
            } else {
                AnnotationMirror aUB = aAtv.getEffectiveAnnotationInHierarchy(top);
                AnnotationMirror bUB = bAtv.getEffectiveAnnotationInHierarchy(top);
                TypeMirror aTM = aAtv.getUnderlyingType();
                TypeMirror bTM = bAtv.getUnderlyingType();
                return combineTwoAnnotations(aUB, aTM, bUB, bTM, top);
            }
        }

        @Override
        protected @Nullable AnnotationMirror combineAnnotationWithTypeVar(
                AnnotationMirror annotation,
                AnnotatedTypeVariable typeVar,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {

            AnnotationMirror upperBound = typeVar.getEffectiveAnnotationInHierarchy(top);
            TypeMirror upperBoundTM = typeVar.getUpperBound().getUnderlyingType();

            if (!canCombinedSetBeMissingAnnos) {
                TypeVariable typeVarTM = typeVar.getUnderlyingType();
                return combineTwoAnnotations(annotation, typeVarTM, upperBound, typeVarTM, top);
            }
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            AnnotationMirrorSet lBSet =
                    AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, typeVar);
            AnnotationMirror lowerBound = qualHierarchy.findAnnotationInHierarchy(lBSet, top);
            TypeMirror lowerBoundTM = typeVar.getLowerBound().getUnderlyingType();

            TypeMirror typeVarTM = typeVar.getUnderlyingType();
            if (qualHierarchy.isSubtypeShallow(upperBound, upperBoundTM, annotation, typeVarTM)) {
                // no anno is more specific than anno
                return null;
            } else if (qualHierarchy.isSubtypeShallow(
                    annotation, typeVarTM, lowerBound, lowerBoundTM)) {
                return lowestQualifier(annotation, lowerBound);
            } else {
                return getBackupAnnoIn(top);
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Subclasses should override {@link #upperBound(CFAbstractValue, TypeMirror, boolean)}
     * instead of this method.
     */
    @Override
    public final V leastUpperBound(@Nullable V other) {
        return upperBound(other, false);
    }

    /**
     * Compute the least upper bound of two abstract values. The returned value has a Java type of
     * {@code typeMirror}. {@code typeMirror} should be an upper bound of the Java types of {@code
     * this} and {@code other}, but it does not have to be the least upper bound.
     *
     * <p>If {@code typeMirror} is an intersection type or a captured type variable, and both values
     * are values of the same type variable, or one is and the other is null, then the returned
     * value has the type variable as its Java type.
     *
     * <p>Subclasses should override {@link #upperBound(CFAbstractValue, TypeMirror, boolean)}
     * instead of this method.
     *
     * @param other another value
     * @param typeMirror an upper bound of the Java types of the two values, which may or may not be
     *     the least upper bound
     * @return the least upper bound of two abstract values
     */
    public final V leastUpperBound(@Nullable V other, TypeMirror typeMirror) {
        if (other != null
                && (typeMirror.getKind() == TypeKind.INTERSECTION
                        || TypesUtils.isCapturedTypeVariable(typeMirror))) {
            // For example, for a conditional expression whose type is `B & Named`, or a captured
            // type variable with that upper bound. If each operand is a value of the type variable
            // B or null, the result is a value of B, too, whose annotations can be missing, unlike
            // those of an intersection type.
            TypeMirror otherType = other.getUnderlyingType();
            if (underlyingType.getKind() == TypeKind.TYPEVAR
                    && !TypesUtils.isCapturedTypeVariable(underlyingType)
                    && (otherType.getKind() == TypeKind.NULL
                            || analysis.getTypes().isSameType(underlyingType, otherType))) {
                typeMirror = underlyingType;
            } else if (otherType.getKind() == TypeKind.TYPEVAR
                    && !TypesUtils.isCapturedTypeVariable(otherType)
                    && underlyingType.getKind() == TypeKind.NULL) {
                typeMirror = otherType;
            }
        }
        return upperBound(other, typeMirror, false);
    }

    /**
     * Compute an upper bound of two values that is wider than the least upper bound of the two
     * values. Used to jump to a higher abstraction to allow faster termination of the fixed point
     * computations in {@link Analysis}.
     *
     * <p>A particular analysis might not require widening and should implement this method by
     * calling leastUpperBound.
     *
     * <p><em>Important</em>: This method must fulfill the following contract:
     *
     * <ul>
     *   <li>Does not change {@code this}.
     *   <li>Does not change {@code previous}.
     *   <li>Returns a fresh object which is not aliased yet.
     *   <li>Returns an object of the same (dynamic) type as {@code this}, even if the signature is
     *       more permissive.
     *   <li>Is commutative.
     * </ul>
     *
     * Subclasses should override {@link #upperBound(CFAbstractValue, TypeMirror, boolean)} instead
     * of this method.
     *
     * @param previous must be the previous value
     * @return an upper bound of two values that is wider than the least upper bound of the two
     *     values
     */
    public final V widenUpperBound(@Nullable V previous) {
        return upperBound(previous, true);
    }

    /**
     * Returns the least upper bound of this and {@code other}.
     *
     * @param other an abstract value
     * @param shouldWiden true if the lub should perform widening
     * @return the least upper bound of this and {@code other}
     */
    private V upperBound(@Nullable V other, boolean shouldWiden) {
        if (other == null) {
            return thisAsV();
        }
        TypeMirror thisType = this.getUnderlyingType();
        TypeMirror otherType = other.getUnderlyingType();
        TypeMirror lubTypeMirror;
        // Reference-identity fast path: the LUB of a type with itself is itself.  This avoids
        // TypesUtils.leastUpperBound, which dispatches into javac.  In dataflow merge, both
        // operands frequently share the same underlying TypeMirror (e.g. when joining stores
        // at a control-flow merge for a single variable).
        // identity fast path
        @SuppressWarnings({"interning:not.interned", "TypeEquals"})
        boolean sameTM = (thisType == otherType);
        if (sameTM) {
            lubTypeMirror = thisType;
        } else {
            ProcessingEnvironment processingEnv = analysis.getTypeFactory().getProcessingEnv();
            lubTypeMirror = TypesUtils.leastUpperBound(thisType, otherType, processingEnv);
        }
        return upperBound(other, lubTypeMirror, shouldWiden);
    }

    /**
     * Returns an upper bound of {@code this} and {@code other}. The underlying type of the value
     * returned is {@code upperBoundTypeMirror}. If {@code shouldWiden} is false, this method
     * returns the least upper bound of {@code this} and {@code other}.
     *
     * <p>This is the implementation of {@link #leastUpperBound(CFAbstractValue, TypeMirror)},
     * {@link #leastUpperBound(CFAbstractValue)}, {@link #widenUpperBound(CFAbstractValue)}, and
     * {@link #upperBound(CFAbstractValue, boolean)}. Subclasses may override it.
     *
     * @param other an abstract value
     * @param upperBoundTypeMirror the underlying type of the returned value
     * @param shouldWiden true if the method should perform widening
     * @return an upper bound of this and {@code other}
     */
    protected V upperBound(
            @Nullable V other, TypeMirror upperBoundTypeMirror, boolean shouldWiden) {
        ValueLub valueLub = new ValueLub(shouldWiden);
        AnnotationMirrorSet lub =
                valueLub.combineSets(
                        this.getUnderlyingType(),
                        this.getAnnotations(),
                        other.getUnderlyingType(),
                        other.getAnnotations(),
                        canBeMissingAnnotations(upperBoundTypeMirror));
        return analysis.createAbstractValue(lub, upperBoundTypeMirror);
    }

    /**
     * Computes the least upper bound or, if {@code shouldWiden} is true, an upper bounds of two
     * sets of annotations. The computation accounts for sets that are missing annotations in
     * hierarchies.
     */
    protected class ValueLub extends AnnotationSetCombiner {

        /**
         * If true, this class computes an upper bound; if false, this class computes the least
         * upper bound.
         */
        private final boolean widen;

        /**
         * Creates a {@link ValueLub}.
         *
         * @param shouldWiden if true, this class computes an upper bound
         */
        public ValueLub(boolean shouldWiden) {
            this.widen = shouldWiden;
        }

        @Override
        protected @Nullable AnnotationMirror combineTwoAnnotations(
                AnnotationMirror a,
                TypeMirror aTypeMirror,
                AnnotationMirror b,
                TypeMirror bTypeMirror,
                AnnotationMirror top) {
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            if (widen) {
                return qualHierarchy.widenedUpperBound(a, b);
            } else {
                return qualHierarchy.leastUpperBoundShallow(a, aTypeMirror, b, bTypeMirror);
            }
        }

        @Override
        protected @Nullable AnnotationMirror combineTwoTypeVars(
                AnnotatedTypeVariable aAtv,
                AnnotatedTypeVariable bAtv,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            if (canCombinedSetBeMissingAnnos) {
                // don't add an annotation
                return null;
            } else {
                AnnotationMirror aUB = aAtv.getEffectiveAnnotationInHierarchy(top);
                AnnotationMirror bUB = bAtv.getEffectiveAnnotationInHierarchy(top);
                return combineTwoAnnotations(
                        aUB, aAtv.getUnderlyingType(), bUB, bAtv.getUnderlyingType(), top);
            }
        }

        @Override
        protected @Nullable AnnotationMirror combineAnnotationWithTypeVar(
                AnnotationMirror annotation,
                AnnotatedTypeVariable typeVar,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            TypeMirror typeVarTM = typeVar.getUnderlyingType();
            if (canCombinedSetBeMissingAnnos) {
                // anno is the primary annotation on the use of a type variable. typeVar is a use of
                // the same type variable that does not have a primary annotation. The lub of the
                // two type variables is computed as follows. If anno is a subtype (or equal) to the
                // annotation on the lower bound of typeVar, then typeVar is the lub, so no
                // annotation is added to lubset.
                // If anno is a supertype of the annotation on the lower bound of typeVar, then the
                // lub is typeVar with a primary annotation of lub(anno, upperBound), where
                // upperBound is the annotation on the upper bound of typeVar.
                AnnotationMirrorSet lBSet =
                        AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, typeVar);
                AnnotationMirror lowerBound = qualHierarchy.findAnnotationInHierarchy(lBSet, top);
                if (qualHierarchy.isSubtypeQualifiersOnly(annotation, lowerBound)) {
                    return null;
                } else {
                    return combineTwoAnnotations(
                            annotation,
                            typeVarTM,
                            typeVar.getEffectiveAnnotationInHierarchy(top),
                            typeVarTM,
                            top);
                }
            } else {
                return combineTwoAnnotations(
                        annotation,
                        typeVarTM,
                        typeVar.getEffectiveAnnotationInHierarchy(top),
                        typeVarTM,
                        top);
            }
        }
    }

    /**
     * Returns the value of an expression that is described both by this value and by {@code other},
     * such as an operand of {@code a == b} where the comparison is true. In each hierarchy, its
     * qualifier is the greatest lower bound of the two values' qualifiers. Its underlying type is
     * that of this value: the operands of a comparison need not have a common subtype, for example
     * a {@code byte} compared with a {@code char}.
     *
     * @param other another value that describes the same expression
     * @return the value of an expression that is described by both values, or null if it has
     *     missing annotations
     */
    public @Nullable V refineToEqualValue(V other) {
        TypeMirror thisType = this.getUnderlyingType();
        AnnotationMirrorSet glb =
                new EqualValueGlb()
                        .combineSets(
                                thisType,
                                this.getAnnotations(),
                                other.getUnderlyingType(),
                                other.getAnnotations(),
                                canBeMissingAnnotations(thisType));
        return analysis.createAbstractValue(glb, thisType);
    }

    /**
     * Computes the qualifiers for {@link #refineToEqualValue}. It differs from {@link ValueGlb}
     * when one value is a type variable without a primary annotation in a hierarchy. As the value
     * of an expression, such a type variable stands for the qualifier of its instantiation, which
     * is only known to be below the type variable's upper bound. So the expression's qualifier is
     * below the other value's qualifier and below that upper bound, and this class returns their
     * greatest lower bound. {@link ValueGlb} returns the greatest lower bound with the type
     * variable's lower bound, which is below any instantiation and therefore claims too much.
     */
    private class EqualValueGlb extends ValueGlb {

        /** Creates a new EqualValueGlb. */
        private EqualValueGlb() {}

        @Override
        protected @Nullable AnnotationMirror combineAnnotationWithTypeVar(
                AnnotationMirror annotation,
                AnnotatedTypeVariable typeVar,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            AnnotationMirror upperBound = typeVar.getEffectiveAnnotationInHierarchy(top);
            if (canCombinedSetBeMissingAnnos
                    && isUseOf(typeVar)
                    && qualHierarchy.isSubtypeQualifiersOnly(upperBound, annotation)) {
                // The type variable itself, without a primary annotation, is at least as precise
                // as the annotation, and the result is a use of that type variable.
                return null;
            }
            TypeMirror typeVarTM = typeVar.getUnderlyingType();
            return combineTwoAnnotations(annotation, typeVarTM, upperBound, typeVarTM, top);
        }
    }

    /**
     * Returns true if the underlying type of this value is a use of the given type variable, or a
     * wildcard whose extends bound is.
     *
     * @param typeVar a type variable
     * @return true if the underlying type of this value is a use of {@code typeVar}
     */
    private boolean isUseOf(AnnotatedTypeVariable typeVar) {
        TypeMirror type = underlyingType;
        if (type.getKind() == TypeKind.WILDCARD) {
            type = ((WildcardType) type).getExtendsBound();
        }
        return type != null
                && type.getKind() == TypeKind.TYPEVAR
                && ((TypeVariable) type)
                        .asElement()
                        .equals(typeVar.getUnderlyingType().asElement());
    }

    /**
     * Compute the greatest lower bound of two values.
     *
     * <p><em>Important</em>: This method must fulfill the following contract:
     *
     * <ul>
     *   <li>Does not change {@code this}.
     *   <li>Does not change {@code other}.
     *   <li>Returns a fresh object which is not aliased yet.
     *   <li>Returns an object of the same (dynamic) type as {@code this}, even if the signature is
     *       more permissive.
     *   <li>Is commutative.
     * </ul>
     *
     * @param other another value
     * @return the greatest lower bound of two values
     */
    public V greatestLowerBound(@Nullable V other) {
        if (other == null) {
            return thisAsV();
        }
        TypeMirror thisType = this.getUnderlyingType();
        TypeMirror otherType = other.getUnderlyingType();
        TypeMirror glbTypeMirror;
        // Reference-identity fast path: the GLB of a type with itself is itself.  This avoids
        // TypesUtils.greatestLowerBound, which dispatches into javac.  Common at refinement
        // sites where the same expression is intersected with a more specific qualifier.
        // identity fast path
        @SuppressWarnings({"interning:not.interned", "TypeEquals"})
        boolean sameTM = (thisType == otherType);
        if (sameTM) {
            glbTypeMirror = thisType;
        } else {
            ProcessingEnvironment processingEnv = analysis.getTypeFactory().getProcessingEnv();
            glbTypeMirror = TypesUtils.greatestLowerBound(thisType, otherType, processingEnv);
        }

        ValueGlb valueGlb = new ValueGlb();
        AnnotationMirrorSet glb =
                valueGlb.combineSets(
                        thisType,
                        this.getAnnotations(),
                        otherType,
                        other.getAnnotations(),
                        canBeMissingAnnotations(glbTypeMirror));
        return analysis.createAbstractValue(glb, glbTypeMirror);
    }

    /**
     * Computes the GLB of two sets of annotations. The computation accounts for sets that are
     * missing annotations in hierarchies.
     */
    protected class ValueGlb extends AnnotationSetCombiner {

        @Override
        protected @Nullable AnnotationMirror combineTwoAnnotations(
                AnnotationMirror a,
                TypeMirror aTypeMirror,
                AnnotationMirror b,
                TypeMirror bTypeMirror,
                AnnotationMirror top) {
            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            return qualHierarchy.greatestLowerBoundShallow(a, aTypeMirror, b, bTypeMirror);
        }

        @Override
        protected @Nullable AnnotationMirror combineTwoTypeVars(
                AnnotatedTypeVariable aAtv,
                AnnotatedTypeVariable bAtv,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            if (canCombinedSetBeMissingAnnos) {
                // don't add an annotation
                return null;
            } else {
                AnnotationMirror aUB = aAtv.getEffectiveAnnotationInHierarchy(top);
                AnnotationMirror bUB = bAtv.getEffectiveAnnotationInHierarchy(top);
                TypeMirror aTM = aAtv.getUnderlyingType();
                TypeMirror bTM = bAtv.getUnderlyingType();
                return combineTwoAnnotations(aUB, aTM, bUB, bTM, top);
            }
        }

        @Override
        protected @Nullable AnnotationMirror combineAnnotationWithTypeVar(
                AnnotationMirror annotation,
                AnnotatedTypeVariable typeVar,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos) {
            TypeMirror typeVarTM = typeVar.getUnderlyingType();
            if (canCombinedSetBeMissingAnnos) {
                // anno is the primary annotation on the use of a type variable. typeVar is a use of
                // the same type variable that does not have a primary annotation. The glb of the
                // two type variables is computed as follows. If anno is a supertype (or equal) to
                // the annotation on the upper bound of typeVar, then typeVar is the glb, so no
                // annotation is added to glbset.
                // If anno is a subtype of the annotation on the upper bound of typeVar, then the
                // glb is typeVar with a primary annotation of glb(anno, lowerBound), where
                // lowerBound is the annotation on the lower bound of typeVar.
                AnnotationMirror upperBound = typeVar.getEffectiveAnnotationInHierarchy(top);
                QualifierHierarchy qualHierarchy =
                        analysis.getTypeFactory().getQualifierHierarchy();
                if (qualHierarchy.isSubtypeQualifiersOnly(upperBound, annotation)) {
                    return null;
                } else {
                    AnnotationMirrorSet lBSet =
                            AnnotatedTypes.findEffectiveLowerBoundAnnotations(
                                    qualHierarchy, typeVar);
                    AnnotationMirror lowerBound =
                            qualHierarchy.findAnnotationInHierarchy(lBSet, top);
                    return combineTwoAnnotations(annotation, typeVarTM, lowerBound, typeVarTM, top);
                }
            } else {
                return combineTwoAnnotations(
                        annotation,
                        typeVarTM,
                        typeVar.getEffectiveAnnotationInHierarchy(top),
                        typeVarTM,
                        top);
            }
        }
    }

    /**
     * Combines two sets of AnnotationMirrors by hierarchy.
     *
     * <p>Subclasses must define how to combine sets by implementing the following methods:
     *
     * <ol>
     *   <li>{@link #combineTwoAnnotations}
     *   <li>{@link #combineAnnotationWithTypeVar}
     *   <li>{@link #combineTwoTypeVars}
     * </ol>
     *
     * If a set is missing an annotation in a hierarchy, and if the combined set can be missing an
     * annotation, then there must be a TypeVariable for the set that can be used to find
     * annotations on its bounds.
     */
    protected abstract class AnnotationSetCombiner {

        /**
         * Combines the two sets.
         *
         * @param aTypeMirror the type mirror associated with {@code aSet}
         * @param aSet a set of annotation mirrors
         * @param bTypeMirror the type mirror associated with {@code bSet}
         * @param bSet a set of annotation mirrors
         * @param canCombinedSetBeMissingAnnos true if the combined set can be missing annotations
         * @return the combined sets
         */
        protected AnnotationMirrorSet combineSets(
                TypeMirror aTypeMirror,
                AnnotationMirrorSet aSet,
                TypeMirror bTypeMirror,
                AnnotationMirrorSet bSet,
                boolean canCombinedSetBeMissingAnnos) {
            if (aTypeMirror == null) {
                throw new NullPointerException("combineSets: aTypeMirror==null");
            }
            if (bTypeMirror == null) {
                throw new NullPointerException("combineSets: bTypeMirror==null");
            }

            // aAtv and bAtv are only consulted on hierarchies where one or both sets are
            // missing an annotation. Defer computation to the branches that actually need each
            // value.
            AnnotatedTypeVariable aAtv = null;
            boolean aAtvComputed = false;
            AnnotatedTypeVariable bAtv = null;
            boolean bAtvComputed = false;

            QualifierHierarchy qualHierarchy = analysis.getTypeFactory().getQualifierHierarchy();
            AnnotationMirrorSet tops = qualHierarchy.getTopAnnotations();
            AnnotationMirrorSet combinedSets = new AnnotationMirrorSet();
            for (AnnotationMirror top : tops) {
                AnnotationMirror a = qualHierarchy.findAnnotationInHierarchy(aSet, top);
                AnnotationMirror b = qualHierarchy.findAnnotationInHierarchy(bSet, top);
                AnnotationMirror result;
                if (a != null && b != null) {
                    result = combineTwoAnnotations(a, aTypeMirror, b, bTypeMirror, top);
                } else if (a != null) {
                    if (!bAtvComputed) {
                        bAtv = getEffectiveTypeVar(bTypeMirror);
                        bAtvComputed = true;
                    }
                    result =
                            combineAnnotationWithTypeVar(
                                    a, bAtv, top, canCombinedSetBeMissingAnnos);
                } else if (b != null) {
                    if (!aAtvComputed) {
                        aAtv = getEffectiveTypeVar(aTypeMirror);
                        aAtvComputed = true;
                    }
                    result =
                            combineAnnotationWithTypeVar(
                                    b, aAtv, top, canCombinedSetBeMissingAnnos);
                } else {
                    if (!aAtvComputed) {
                        aAtv = getEffectiveTypeVar(aTypeMirror);
                        aAtvComputed = true;
                    }
                    if (!bAtvComputed) {
                        bAtv = getEffectiveTypeVar(bTypeMirror);
                        bAtvComputed = true;
                    }
                    result = combineTwoTypeVars(aAtv, bAtv, top, canCombinedSetBeMissingAnnos);
                }
                if (result != null) {
                    combinedSets.add(result);
                }
            }
            return combinedSets;
        }

        /**
         * Returns the result of combining the two annotations. This method is called when an
         * annotation exists in both sets for the hierarchy whose top is {@code top}.
         *
         * @param a an annotation in the hierarchy
         * @param aTypeMirror the type that is annotated by {@code a}
         * @param b an annotation in the hierarchy
         * @param bTypeMirror the type that is annotated by {@code b}
         * @param top the top annotation in the hierarchy
         * @return the result of combining the two annotations or null if no combination exists
         */
        protected abstract @Nullable AnnotationMirror combineTwoAnnotations(
                AnnotationMirror a,
                TypeMirror aTypeMirror,
                AnnotationMirror b,
                TypeMirror bTypeMirror,
                AnnotationMirror top);

        /**
         * Returns the primary annotation that result from of combining the two {@link
         * AnnotatedTypeVariable}. If the result has no primary annotation, {@code null} is
         * returned. This method is called when no annotation exists in either sets for the
         * hierarchy whose top is {@code top}.
         *
         * @param aAtv a type variable that does not have a primary annotation in {@code top}
         *     hierarchy
         * @param bAtv a type variable that does not have a primary annotation in {@code top}
         *     hierarchy
         * @param top the top annotation in the hierarchy
         * @param canCombinedSetBeMissingAnnos true if the combined set can be missing annotations
         * @return the result of combining the two type variables, which may be null
         */
        protected abstract @Nullable AnnotationMirror combineTwoTypeVars(
                AnnotatedTypeVariable aAtv,
                AnnotatedTypeVariable bAtv,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos);

        /**
         * Returns the result of combining {@code annotation} with {@code typeVar}.
         *
         * <p>This is called when an annotation exists for the hierarchy in one set, but not the
         * other.
         *
         * @param annotation an annotation
         * @param typeVar a type variable that does not have a primary annotation in the hierarchy
         * @param top the top annotation of the hierarchy
         * @param canCombinedSetBeMissingAnnos true if the combined set can be missing annotations
         * @return the result of combining {@code annotation} with {@code typeVar}
         */
        protected abstract @Nullable AnnotationMirror combineAnnotationWithTypeVar(
                AnnotationMirror annotation,
                AnnotatedTypeVariable typeVar,
                AnnotationMirror top,
                boolean canCombinedSetBeMissingAnnos);
    }

    /**
     * Returns the AnnotatedTypeVariable associated with the given TypeMirror or null.
     *
     * <p>If {@code typeMirror} is a type variable, then the {@link AnnotatedTypeVariable} of its
     * declaration is returned. If {@code typeMirror} is a wildcard whose extends bounds is a type
     * variable, then the {@link AnnotatedTypeVariable} for its declaration is returned. Otherwise,
     * {@code null} is returned. The result is {@linkplain AnnotatedTypeMirror#freeze() frozen}.
     *
     * @param typeMirror a type mirror
     * @return the AnnotatedTypeVariable associated with the given TypeMirror or null
     */
    private @Nullable AnnotatedTypeVariable getEffectiveTypeVar(@Nullable TypeMirror typeMirror) {
        if (typeMirror == null) {
            return null;
        } else if (typeMirror.getKind() == TypeKind.WILDCARD) {
            return getEffectiveTypeVar(((WildcardType) typeMirror).getExtendsBound());

        } else if (typeMirror.getKind() == TypeKind.TYPEVAR) {
            TypeVariable typevar = ((TypeVariable) typeMirror);
            AnnotatedTypeMirror atm =
                    analysis.getTypeFactory().getFrozenAnnotatedType(typevar.asElement());
            return (AnnotatedTypeVariable) atm;
        } else {
            return null;
        }
    }
}
