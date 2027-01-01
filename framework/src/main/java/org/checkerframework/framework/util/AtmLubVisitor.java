package org.checkerframework.framework.util;

import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedIntersectionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedUnionType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.visitor.AbstractAtmComboVisitor;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Types;

/**
 * Helper class to compute the least upper bound of two AnnotatedTypeMirrors.
 *
 * <p>This class should only be used by {@link AnnotatedTypes#leastUpperBound(AnnotatedTypeFactory,
 * AnnotatedTypeMirror, AnnotatedTypeMirror)}.
 */
class AtmLubVisitor extends AbstractAtmComboVisitor<Void, AnnotatedTypeMirror> {

    /** The type factory. */
    private final AnnotatedTypeFactory atypeFactory;

    /** The qualifier hierarchy. */
    private final QualifierHierarchy qualHierarchy;

    /**
     * Identity-based set of {@link AnnotatedTypeVariable} and {@link AnnotatedWildcardType} that
     * have been visited. Call {@link #visited(AnnotatedTypeMirror)} to check if the type has been
     * visited. Reference equality is used rather than {@link #equals(Object)} because the visitor
     * may visit two types that are structurally equal but not actually the same. For example, the
     * wildcards in {@code Pair<?,?>} may be equal, but they both should be visited.
     *
     * <p>This set is re-instantiated in {@link #visit} instead of cleared to avoid the O(N) cost of
     * IdentityHashMap.clear().
     */
    private Set<AnnotatedTypeMirror> visited = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Construct an AtmLubVisitor.
     *
     * @param atypeFactory the type factory to use
     */
    AtmLubVisitor(AnnotatedTypeFactory atypeFactory) {
        this.atypeFactory = atypeFactory;
        this.qualHierarchy = atypeFactory.getQualifierHierarchy();
    }

    /**
     * Returns an ATM that is the least upper bound of type1 and type2 and whose Java type is
     * lubJavaType. lubJavaType must be a super type or convertible to the Java types of type1 and
     * type2.
     */
    AnnotatedTypeMirror lub(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, TypeMirror lubJavaType) {
        AnnotatedTypeMirror lub = AnnotatedTypeMirror.createType(lubJavaType, atypeFactory, false);

        if (type1.getKind() == TypeKind.NULL) {
            return lubWithNull((AnnotatedNullType) type1, type2, lub);
        }
        if (type2.getKind() == TypeKind.NULL) {
            return lubWithNull((AnnotatedNullType) type2, type1, lub);
        }

        AnnotatedTypeMirror type1AsLub = AnnotatedTypes.asSuper(atypeFactory, type1, lub);
        AnnotatedTypeMirror type2AsLub = AnnotatedTypes.asSuper(atypeFactory, type2, lub);

        visit(type1AsLub, type2AsLub, lub);
        visited = Collections.newSetFromMap(new IdentityHashMap<>());
        return lub;
    }

    /**
     * Lub a type with the nulltype.
     *
     * @param nullType an annotated null type
     * @param otherType the other type to lub
     * @param lub a type mirror that will be copied, side-effected, and returned
     * @return the lub
     */
    private AnnotatedTypeMirror lubWithNull(
            AnnotatedNullType nullType, AnnotatedTypeMirror otherType, AnnotatedTypeMirror lub) {
        TypeMirror nullTM = nullType.getUnderlyingType();
        AnnotatedTypeMirror otherAsLub;
        if (otherType.getKind() == TypeKind.NULL) {
            otherAsLub = otherType.deepCopy();
        } else {
            otherAsLub = AnnotatedTypes.asSuper(atypeFactory, otherType, lub);
        }
        TypeMirror otherTM = otherAsLub.getUnderlyingType();

        lub = otherAsLub.deepCopy();

        if (otherAsLub.getKind() == TypeKind.INTERSECTION) {
            // A type variable among the bounds is not simply annotated with the lub, see below.
            AnnotatedIntersectionType lubIntersection = (AnnotatedIntersectionType) lub;
            List<AnnotatedTypeMirror> bounds = new ArrayList<>();
            for (AnnotatedTypeMirror bound : lubIntersection.getBounds()) {
                bounds.add(
                        bound.getKind() == TypeKind.TYPEVAR
                                ? lubWithNull(nullType, bound, bound.deepCopy())
                                : bound);
            }
            lubIntersection.setBounds(bounds);
            lubIntersection.restrictBounds(lubOfPrimaryAnnotations(nullType, otherAsLub));
            return lub;
        }

        if (otherAsLub.getKind() != TypeKind.TYPEVAR && otherAsLub.getKind() != TypeKind.WILDCARD) {
            for (AnnotationMirror nullAnno : nullType.getAnnotations()) {
                AnnotationMirror otherAnno = otherAsLub.getAnnotationInHierarchy(nullAnno);
                AnnotationMirror lubAnno =
                        qualHierarchy.leastUpperBoundShallow(nullAnno, nullTM, otherAnno, otherTM);
                lub.replaceAnnotation(lubAnno);
            }
            return lub;
        }

        // LUB(@N null, T), where T's upper bound is @U and T's lower bound is @L
        // if @L <: @U <: @N then LUB(@N null, T) = @N T
        // if @L <: @N <:@U && @N != @L  then LUB(@N null, T) = @U T
        // if @N <: @L <: @U             then LUB(@N null, T) =    T
        AnnotationMirrorSet lowerBounds =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, otherAsLub);
        for (AnnotationMirror lowerBound : lowerBounds) {
            AnnotationMirror nullAnno = nullType.getAnnotationInHierarchy(lowerBound);
            AnnotationMirror upperBound = otherAsLub.getEffectiveAnnotationInHierarchy(lowerBound);
            if (qualHierarchy.isSubtypeShallow(upperBound, otherTM, nullAnno, nullTM)) {
                // @L <: @U <: @N
                lub.replaceAnnotation(nullAnno);
            } else if (qualHierarchy.isSubtypeShallow(lowerBound, otherTM, nullAnno, nullTM)
                    && !qualHierarchy.isSubtypeShallow(nullAnno, nullTM, lowerBound, otherTM)) {
                // @L <: @N <:@U && @N != @L
                lub.replaceAnnotation(upperBound);
            } // else @N <: @L <: @U
        }
        return lub;
    }

    /**
     * Replaces the primary annotations of lub with the lub of the primary annotations of type1 and
     * type2.
     */
    private void lubPrimaryAnnotations(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, AnnotatedTypeMirror lub) {
        lub.replaceAnnotations(lubOfPrimaryAnnotations(type1, type2));
    }

    /**
     * Returns the lub of the primary annotations of type1 and type2.
     *
     * @param type1 the first type
     * @param type2 the second type
     * @return the lub of the primary annotations, or those of the other type if one has none
     */
    private Set<? extends AnnotationMirror> lubOfPrimaryAnnotations(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
        if (type1.getAnnotations().isEmpty()) {
            return type2.getAnnotations();
        } else if (type2.getAnnotations().isEmpty()) {
            return type1.getAnnotations();
        }
        return qualHierarchy.leastUpperBoundsShallow(
                type1.getAnnotations(),
                type1.getUnderlyingType(),
                type2.getAnnotations(),
                type2.getUnderlyingType());
    }

    /**
     * Casts lub to the type of type, or issues an error if type and lub are not the same kind.
     *
     * @param <T> the type to cast to
     * @param type a values of the type to cast to
     * @param lub the value to cast to {@code T}
     * @return {@code lub}, casted to {@code T}
     */
    @SuppressWarnings({
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    private <T extends AnnotatedTypeMirror> T castLub(T type, AnnotatedTypeMirror lub) {
        if (type.getKind() != lub.getKind()) {
            throw new BugInCF(
                    "AtmLubVisitor: unexpected type. Found: %s Required %s",
                    lub.getKind(), type.getKind());
        }
        @SuppressWarnings("unchecked")
        T castedLub = (T) lub;
        return castedLub;
    }

    @Override
    public Void visitNull_Null(
            AnnotatedNullType type1, AnnotatedNullType type2, AnnotatedTypeMirror lub) {
        // Called to issue warning
        castLub(type1, lub);
        lubPrimaryAnnotations(type1, type2, lub);
        return null;
    }

    @Override
    public Void visitArray_Array(
            AnnotatedArrayType type1, AnnotatedArrayType type2, AnnotatedTypeMirror lub) {
        AnnotatedArrayType lubArray = castLub(type1, lub);
        lubPrimaryAnnotations(type1, type2, lubArray);

        visit(type1.getComponentType(), type2.getComponentType(), lubArray.getComponentType());
        return null;
    }

    @Override
    public Void visitDeclared_Declared(
            AnnotatedDeclaredType type1, AnnotatedDeclaredType type2, AnnotatedTypeMirror lub) {
        AnnotatedDeclaredType castedLub = castLub(type1, lub);

        lubPrimaryAnnotations(type1, type2, lub);

        // castedLub is non-null and is `lub` cast to AnnotatedDeclaredType.
        AnnotatedDeclaredType enclosingLub = castedLub.getEnclosingType();
        AnnotatedDeclaredType enclosing1 = type1.getEnclosingType();
        AnnotatedDeclaredType enclosing2 = type2.getEnclosingType();
        if (enclosingLub != null && enclosing1 != null && enclosing2 != null) {
            visitDeclared_Declared(enclosing1, enclosing2, enclosingLub);
        }

        List<AnnotatedTypeMirror> type1Args = type1.getTypeArguments();
        List<AnnotatedTypeMirror> type2Args = type2.getTypeArguments();
        List<AnnotatedTypeMirror> lubArgs = castedLub.getTypeArguments();
        int n = type1Args.size();
        for (int i = 0; i < n; ++i) {
            lubTypeArgument(type1Args.get(i), type2Args.get(i), lubArgs.get(i));
        }
        return null;
    }

    /**
     * Returns true if {@code typeArg} is a subtype of the erasure of {@code lub}, the relationship
     * that {@link AnnotatedTypes#asSuper} requires to view {@code typeArg} as {@code lub}. A
     * wildcard stands for its extends bound, which asSuper visits. Two wildcards need no check,
     * since asSuper allows the extends bound of a wildcard to be a supertype of the bound of the
     * type parameter. A type variable {@code typeArg} is not erased, so that all of its bounds
     * count: for {@code T extends I & J}, {@code T} is a subtype of {@code J}, but its erasure
     * {@code I} is not.
     *
     * @param typeArg a type argument of an operand of the lub
     * @param lub the corresponding type argument of the lub
     * @return true if {@code typeArg} is a subtype of the erasure of {@code lub}
     */
    private boolean isSubtypeOfErasedLub(AnnotatedTypeMirror typeArg, AnnotatedTypeMirror lub) {
        if (typeArg.getKind() == TypeKind.WILDCARD && lub.getKind() == TypeKind.WILDCARD) {
            return true;
        }
        Types types = atypeFactory.getProcessingEnv().getTypeUtils();
        return types.isSubtype(upperBound(typeArg), types.erasure(upperBound(lub)));
    }

    /**
     * Returns the Java type of the extends bound of {@code type} if it is a wildcard, and otherwise
     * the Java type of {@code type}.
     *
     * @param type a type argument
     * @return the Java type of the extends bound of {@code type} if it is a wildcard, and otherwise
     *     the Java type of {@code type}
     */
    private static TypeMirror upperBound(AnnotatedTypeMirror type) {
        return type.getKind() == TypeKind.WILDCARD
                ? ((AnnotatedWildcardType) type).getExtendsBound().getUnderlyingType()
                : type.getUnderlyingType();
    }

    /**
     * Annotate the least upper bound of two type arguments.
     *
     * @param type1 the first type argument
     * @param type2 the second type argument
     * @param lub the least upper bound
     */
    private void lubTypeArgument(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, AnnotatedTypeMirror lub) {
        if ((type1.getKind() == TypeKind.WILDCARD
                        && ((AnnotatedWildcardType) type1).isTypeArgOfRawType())
                || (type2.getKind() == TypeKind.WILDCARD
                        && ((AnnotatedWildcardType) type2).isTypeArgOfRawType())) {
            // The asSuper calls below don't seem to retain if a type variable was uninferred.
            // There is a similar check in the wildcards branch below, not sure when that is
            // actually hit.
            // TODO: see whether anything else should be done. See typetools issue 6438 and eisop
            // issue 703.
            if (lub.getKind() == TypeKind.WILDCARD) {
                ((AnnotatedWildcardType) lub).setTypeArgOfRawType();
            }
            return;
        }

        if (!isSubtypeOfErasedLub(type1, lub)
                || !isSubtypeOfErasedLub(type2, lub)
                || isOtherThanTypeVariableLub(type1, lub)
                || isOtherThanTypeVariableLub(type2, lub)) {
            // javac computed the lub for operands that it considers members of a raw type, but
            // the Checker Framework knows type arguments that are not subtypes of javac's lub.
            lubEffectiveAnnotations(type1, type2, lub);
            return;
        }

        // In lub(), asSuper is called on type1 and type2, but asSuper does not recur into type
        // arguments, so call asSuper on the type arguments so that they have the same underlying
        // type.
        AnnotatedTypeMirror type1AsLub = AnnotatedTypes.asSuper(atypeFactory, type1, lub);
        AnnotatedTypeMirror type2AsLub = AnnotatedTypes.asSuper(atypeFactory, type2, lub);

        // If the type argument is a wildcard or captured type argument, then the lub computation is
        // slightly different.  The primary annotation on the lower bound is the glb of lower bounds
        // of the type types.  This is because the lub of Gen<@A ? extends @A Object> and Gen<@B ?
        // extends @A Object> is Gen<@B ? extends @A Object>.  If visit(type1AsLub, type2AsLub, lub)
        // was called instead of the below code, then the lub would be Gen<@A ? extends @A Object>.
        // (Note the lub of Gen<@A ? super @A Object> and Gen<@A ? super @B Object> does not exist,
        // but Gen<@A ? super @B Object> is returned.)
        if (lub.getKind() == TypeKind.WILDCARD) {
            if (visited(lub)) {
                return;
            }
            AnnotatedWildcardType type1Wildcard = (AnnotatedWildcardType) type1AsLub;
            AnnotatedWildcardType type2Wildcard = (AnnotatedWildcardType) type2AsLub;
            AnnotatedWildcardType lubWildcard = (AnnotatedWildcardType) lub;
            if (type1Wildcard.isTypeArgOfRawType() || type2Wildcard.isTypeArgOfRawType()) {
                lubWildcard.setTypeArgOfRawType();
            }
            lubWildcard(
                    type1Wildcard.getSuperBound(),
                    type1Wildcard.getExtendsBound(),
                    type2Wildcard.getSuperBound(),
                    type2Wildcard.getExtendsBound(),
                    lubWildcard.getSuperBound(),
                    lubWildcard.getExtendsBound());
        } else if (lub.getKind() == TypeKind.TYPEVAR
                && TypesUtils.isCapturedTypeVariable((TypeVariable) lub.getUnderlyingType())
                && !isSameTypeVariable(type1AsLub, type2AsLub)) {
            // Two uses of the same captured type variable are not treated as the wildcard it was
            // captured from: their lub is computed as for any other type variable, so that the lub
            // of Box<CAP> and Box<@Nullable CAP> is Box<@Nullable CAP>.
            if (visited(lub)) {
                return;
            }
            AnnotatedTypeVariable type1typevar = (AnnotatedTypeVariable) type1AsLub;
            AnnotatedTypeVariable type2typevar = (AnnotatedTypeVariable) type2AsLub;
            AnnotatedTypeVariable lubTypevar = (AnnotatedTypeVariable) lub;
            lubWildcard(
                    type1typevar.getLowerBound(),
                    type1typevar.getUpperBound(),
                    type2typevar.getLowerBound(),
                    type2typevar.getUpperBound(),
                    lubTypevar.getLowerBound(),
                    lubTypevar.getUpperBound());
        } else {
            // Don't add to visit history because that will happen in visitTypevar_Typevar or
            // visitWildcard_Wildcard if needed.
            visit(type1AsLub, type2AsLub, lub);
        }
    }

    /**
     * Gives {@code lub} the lub of the effective annotations of {@code type1} and {@code type2} in
     * each hierarchy, as {@link AnnotatedTypes#asSuper} does for a type argument of a raw type.
     * This is for a lub whose structure does not correspond to that of the two types.
     *
     * @param type1 a type
     * @param type2 a type
     * @param lub the lub of {@code type1} and {@code type2}; side-effected
     */
    private void lubEffectiveAnnotations(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, AnnotatedTypeMirror lub) {
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            lub.replaceAnnotation(
                    qualHierarchy.leastUpperBoundShallow(
                            type1.getEffectiveAnnotationInHierarchy(top),
                            type1.getUnderlyingType(),
                            type2.getEffectiveAnnotationInHierarchy(top),
                            type2.getUnderlyingType()));
        }
    }

    /**
     * Returns true if {@code lub} is a type variable that is not a captured type variable, and
     * {@code typeArg} cannot be viewed as it: a type that is not a type variable or wildcard, or
     * another type variable if {@code lub} has an intersection bound. The type argument of a lub is
     * such a type variable only if both type arguments are uses of it, unless javac computed the
     * lub for operands that it considers members of a raw type, as for a type argument {@code X
     * extends Object & Comparable<X>} of the target type and a known type argument {@code String}.
     * Then {@link AnnotatedTypes#asSuper} does not give a type variable with the bounds of {@code
     * lub}.
     *
     * @param typeArg a type argument of an operand of the lub
     * @param lub the corresponding type argument of the lub
     * @return true if {@code lub} is a type variable other than a capture and {@code typeArg}
     *     cannot be viewed as it
     */
    private boolean isOtherThanTypeVariableLub(
            AnnotatedTypeMirror typeArg, AnnotatedTypeMirror lub) {
        if (lub.getKind() != TypeKind.TYPEVAR
                || TypesUtils.isCapturedTypeVariable(lub.getUnderlyingType())) {
            return false;
        }
        switch (typeArg.getKind()) {
            case WILDCARD:
                return false;
            case TYPEVAR:
                // asSuper views another type variable as lub without crashing, unless lub has an
                // intersection bound, whose bounds the view does not have.
                return !isSameTypeVariable(typeArg, lub)
                        && ((AnnotatedTypeVariable) lub).getUpperBound().getKind()
                                == TypeKind.INTERSECTION;
            default:
                return true;
        }
    }

    /**
     * Returns true if the two types are uses of the same type variable.
     *
     * @param type1 a type
     * @param type2 a type
     * @return true if both types are uses of the same type variable
     */
    private boolean isSameTypeVariable(AnnotatedTypeMirror type1, AnnotatedTypeMirror type2) {
        return type1.getKind() == TypeKind.TYPEVAR
                && type2.getKind() == TypeKind.TYPEVAR
                && AnnotatedTypes.haveSameDeclaration(
                        atypeFactory.getProcessingEnv().getTypeUtils(),
                        (AnnotatedTypeVariable) type1,
                        (AnnotatedTypeVariable) type2);
    }

    /**
     * Sets the bounds of {@code lubLowerBound} and {@code lubUpperBound}, the bounds of a wildcard
     * or captured type variable in the lub, from the bounds of the corresponding type arguments of
     * the two types: the upper bound is their lub, and the primary annotations of the lower bound
     * are the glb of those of the two lower bounds.
     *
     * @param type1LowerBound the lower bound of the type argument of the first type
     * @param type1UpperBound the upper bound of the type argument of the first type
     * @param type2LowerBound the lower bound of the type argument of the second type
     * @param type2UpperBound the upper bound of the type argument of the second type
     * @param lubLowerBound the lower bound of the type argument of the lub; side-effected
     * @param lubUpperBound the upper bound of the type argument of the lub; side-effected
     */
    private void lubWildcard(
            AnnotatedTypeMirror type1LowerBound,
            AnnotatedTypeMirror type1UpperBound,
            AnnotatedTypeMirror type2LowerBound,
            AnnotatedTypeMirror type2UpperBound,
            AnnotatedTypeMirror lubLowerBound,
            AnnotatedTypeMirror lubUpperBound) {
        visit(type1UpperBound, type2UpperBound, lubUpperBound);
        visit(type1LowerBound, type2LowerBound, lubLowerBound);

        TypeMirror tm1 = type1LowerBound.getUnderlyingType();
        TypeMirror tm2 = type2LowerBound.getUnderlyingType();
        for (AnnotationMirror top : qualHierarchy.getTopAnnotations()) {
            AnnotationMirror anno1 = type1LowerBound.getAnnotationInHierarchy(top);
            AnnotationMirror anno2 = type2LowerBound.getAnnotationInHierarchy(top);

            if (anno1 != null && anno2 != null) {
                AnnotationMirror glb =
                        qualHierarchy.greatestLowerBoundShallow(anno1, tm1, anno2, tm2);
                lubLowerBound.replaceAnnotation(glb);
            }
        }
    }

    @Override
    public Void visitPrimitive_Primitive(
            AnnotatedPrimitiveType type1, AnnotatedPrimitiveType type2, AnnotatedTypeMirror lub) {
        // Called to issue warning
        castLub(type1, lub);
        lubPrimaryAnnotations(type1, type2, lub);
        return null;
    }

    @Override
    public Void visitTypevar_Typevar(
            AnnotatedTypeVariable type1, AnnotatedTypeVariable type2, AnnotatedTypeMirror lub1) {
        if (visited(lub1)) {
            return null;
        }

        AnnotatedTypeVariable lub = castLub(type1, lub1);
        visit(type1.getUpperBound(), type2.getUpperBound(), lub.getUpperBound());
        visit(type1.getLowerBound(), type2.getLowerBound(), lub.getLowerBound());

        lubPrimaryOnBoundedType(type1, type2, lub);

        return null;
    }

    @Override
    public Void visitWildcard_Wildcard(
            AnnotatedWildcardType type1, AnnotatedWildcardType type2, AnnotatedTypeMirror lub1) {
        if (visited(lub1)) {
            return null;
        }
        AnnotatedWildcardType lub = castLub(type1, lub1);
        visit(type1.getExtendsBound(), type2.getExtendsBound(), lub.getExtendsBound());
        visit(type1.getSuperBound(), type2.getSuperBound(), lub.getSuperBound());
        lubPrimaryOnBoundedType(type1, type2, lub);

        return null;
    }

    /**
     * Sets the primary annotations of {@code lub}, the lub of two type variables or wildcards. In
     * each hierarchy in which one type is below the other, that is the primary annotation of the
     * other type, as {@code @Nullable} for {@code T} and {@code @Nullable T}; if neither is, it is
     * the lub of their effective upper bounds.
     *
     * @param type1 a type variable or wildcard
     * @param type2 a type variable or wildcard
     * @param lub the lub of {@code type1} and {@code type2}; side-effected
     */
    private void lubPrimaryOnBoundedType(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, AnnotatedTypeMirror lub) {
        // For each hierarchy, if type1 is not a subtype of type2 and type2 is not a
        // subtype of type1, then the primary annotation on lub must be the effective upper
        // bound of type1 or type2, whichever is higher.
        AnnotationMirrorSet type1LowerBoundAnnos =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, type1);
        AnnotationMirrorSet type2LowerBoundAnnos =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, type2);

        TypeMirror typeMirror1 = type1.getUnderlyingType();
        TypeMirror typeMirror2 = type2.getUnderlyingType();

        for (AnnotationMirror lower1 : type1LowerBoundAnnos) {
            AnnotationMirror top = qualHierarchy.getTopAnnotation(lower1);

            // Can't just call isSubtype because it will return false if bounds have
            // different annotations on component types
            AnnotationMirror lower2 =
                    qualHierarchy.findAnnotationInHierarchy(type2LowerBoundAnnos, top);
            AnnotationMirror upper1 = type1.getEffectiveAnnotationInHierarchy(lower1);
            AnnotationMirror upper2 = type2.getEffectiveAnnotationInHierarchy(lower1);

            if (qualHierarchy.isSubtypeShallow(upper2, typeMirror2, upper1, typeMirror1)
                    && qualHierarchy.isSubtypeShallow(upper1, typeMirror1, upper2, typeMirror2)
                    && qualHierarchy.isSubtypeShallow(lower1, typeMirror1, lower2, typeMirror2)
                    && qualHierarchy.isSubtypeShallow(lower2, typeMirror2, lower1, typeMirror1)) {
                continue;
            }

            AnnotationMirror lubAnno;
            if (qualHierarchy.isSubtypeShallow(upper2, typeMirror2, lower1, typeMirror1)) {
                // type2 is below type1.
                lubAnno = type1.getAnnotationInHierarchy(top);
            } else if (qualHierarchy.isSubtypeShallow(upper1, typeMirror1, lower2, typeMirror2)) {
                // type1 is below type2.
                lubAnno = type2.getAnnotationInHierarchy(top);
            } else {
                lubAnno =
                        qualHierarchy.leastUpperBoundShallow(
                                upper1, typeMirror1, upper2, typeMirror2);
            }
            if (lubAnno != null) {
                lub.replaceAnnotation(lubAnno);
            }
        }
    }

    @Override
    public Void visitIntersection_Intersection(
            AnnotatedIntersectionType type1,
            AnnotatedIntersectionType type2,
            AnnotatedTypeMirror lub) {
        AnnotatedIntersectionType castedLub = castLub(type1, lub);
        Set<? extends AnnotationMirror> lubAnnos = lubOfPrimaryAnnotations(type1, type2);

        int n = castedLub.getBounds().size();
        if (type1.getBounds().size() != n || type2.getBounds().size() != n) {
            // The bounds do not correspond. This happens when javac computed the lub for operands
            // that it considers members of a raw type: for a type argument ? extends X of the lub,
            // with X extends Comparable<X> & CharSequence, and a known type argument String,
            // AnnotatedTypes#asSuper views String as a use of X whose bound lacks the bounds of X.
            castedLub.restrictBounds(lubAnnos);
            return null;
        }
        for (int i = 0; i < n; i++) {
            AnnotatedTypeMirror lubST = castedLub.getBounds().get(i);
            visit(type1.getBounds().get(i), type2.getBounds().get(i), lubST);
        }
        castedLub.restrictBounds(lubAnnos);

        return null;
    }

    @Override
    public Void visitUnion_Union(
            AnnotatedUnionType type1, AnnotatedUnionType type2, AnnotatedTypeMirror lub) {
        AnnotatedUnionType castedLub = castLub(type1, lub);
        lubPrimaryAnnotations(type1, type2, lub);

        for (int i = 0; i < castedLub.getAlternatives().size(); i++) {
            AnnotatedDeclaredType lubAltern = castedLub.getAlternatives().get(i);
            visit(type1.getAlternatives().get(i), type2.getAlternatives().get(i), lubAltern);
        }
        return null;
    }

    @Override
    public String defaultErrorMessage(
            AnnotatedTypeMirror type1, AnnotatedTypeMirror type2, AnnotatedTypeMirror lub) {
        return super.defaultErrorMessage(type1, type2, lub)
                + String.format("%n  lub: %s %s", lub.getKind(), lub);
    }

    /**
     * Returns true if the {@link AnnotatedTypeMirror} has been visited. If it has not, then it is
     * added to the list of visited AnnotatedTypeMirrors. This prevents infinite recursion on
     * recursive types.
     *
     * @param atm the type that might have been visited
     * @return true if the given type has been visited
     */
    private boolean visited(@FindDistinct AnnotatedTypeMirror atm) {
        // Set is identity-based (newSetFromMap over an IdentityHashMap). `add` returns false if
        // the element is already present, true otherwise; invert to match the existing contract
        // ("was already visited").
        return !visited.add(atm);
    }
}
