package org.checkerframework.framework.util.typeinference8.constraint;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.util.typeinference8.types.AbstractType;
import org.checkerframework.framework.util.typeinference8.types.InferenceType;
import org.checkerframework.framework.util.typeinference8.types.ProperType;
import org.checkerframework.framework.util.typeinference8.types.UseOfVariable;
import org.checkerframework.framework.util.typeinference8.types.Variable;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds.BoundKind;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TypesUtils;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import javax.lang.model.type.TypeKind;

/**
 * Represents a constraint between two {@link AbstractType}. One of:
 *
 * <ul>
 *   <li>{@link Kind#TYPE_COMPATIBILITY} {@code < S -> T >}: A type S is compatible in a loose
 *       invocation context with type T
 *   <li>{@link Kind#SUBTYPE} {@code < S <: T >}: A reference type S is a subtype of a reference
 *       type T
 *   <li>{@link Kind#CONTAINED} {@code < S <= T >}: A type argument S is contained by a type
 *       argument T.
 *   <li>{@link Kind#TYPE_EQUALITY} {@code < S = T >}: A type S is the same as a type T, or a type
 *       argument S is the same as type argument T.
 * </ul>
 */
public class Typing extends TypeConstraint {

    /** One of the abstract types in this constraint. {@link #T} is the other. */
    private AbstractType S;

    /**
     * Kind of constraint. One of: {@link Kind#TYPE_COMPATIBILITY}, {@link Kind#SUBTYPE}, {@link
     * Kind#CONTAINED}, or {@link Kind#TYPE_EQUALITY}
     */
    private final Kind kind;

    /** True if this constraint is for a covariant type argument. */
    private boolean isCovarTypeArg;

    /**
     * True if this is a subtyping constraint whose left-hand side {@link #S} is not captured when
     * the constraint is reduced. Only the type of an expression is captured; as in javac's {@code
     * Types.isSubtypeNoCapture}, a type argument, the bound of a wildcard, an array component type,
     * an enclosing type, and the upper bound of a type variable are not.
     */
    private final boolean noCapture;

    /**
     * Creates a typing constraint.
     *
     * @param parent the constraint whose reduction created this constraint
     * @param S left-hand side type
     * @param t right-hand side type
     * @param kind the kind of constraint
     */
    public Typing(Constraint parent, AbstractType S, AbstractType t, Kind kind) {
        this(parent, S, t, kind, false);
    }

    /**
     * Creates a typing constraint.
     *
     * @param source a string describing where this constraint came from
     * @param S left-hand side type
     * @param t right-hand side type
     * @param kind the kind of constraint
     */
    public Typing(String source, AbstractType S, AbstractType t, Kind kind) {
        this((Constraint) null, S, t, kind);
        this.source = source;
    }

    /**
     * Creates a typing constraint.
     *
     * @param parent the constraint whose reduction created this constraint
     * @param S left-hand side type
     * @param t right-hand side type
     * @param kind the kind of constraint
     * @param covarTypeArg true if the constraint is for a covariant type argument
     */
    public Typing(
            Constraint parent, AbstractType S, AbstractType t, Kind kind, boolean covarTypeArg) {
        this(parent, S, t, kind, covarTypeArg, false);
    }

    /**
     * Creates a typing constraint.
     *
     * @param parent the constraint whose reduction created this constraint
     * @param S left-hand side type
     * @param t right-hand side type
     * @param kind the kind of constraint
     * @param covarTypeArg true if the constraint is for a covariant type argument
     * @param noCapture true if this is a subtyping constraint whose left-hand side is not captured
     */
    private Typing(
            Constraint parent,
            AbstractType S,
            AbstractType t,
            Kind kind,
            boolean covarTypeArg,
            boolean noCapture) {
        super(parent, t);
        assert S != null;
        switch (kind) {
            case TYPE_COMPATIBILITY:
            case SUBTYPE:
            case CONTAINED:
            case TYPE_EQUALITY:
                break;
            default:
                throw new BugInCF("Unexpected kind: " + kind);
        }
        this.S = S;
        this.kind = kind;
        this.isCovarTypeArg = covarTypeArg;
        this.noCapture = noCapture;
    }

    /**
     * Returns the subtyping constraint {@code S <: T}, produced by reducing this constraint, whose
     * left-hand side is not captured.
     *
     * @param S left-hand side type
     * @param T right-hand side type
     * @return the subtyping constraint {@code S <: T}
     */
    private Typing subtypeNoCapture(AbstractType S, AbstractType T) {
        return new Typing(this, S, T, Kind.SUBTYPE, false, true);
    }

    /**
     * Returns the subtyping constraint {@code S <: T}, produced by reducing this subtyping
     * constraint, whose left-hand side is captured if and only if this constraint's is.
     *
     * @param S left-hand side type
     * @param T right-hand side type
     * @return the subtyping constraint {@code S <: T}
     */
    private Typing subtypeSameCapture(AbstractType S, AbstractType T) {
        return new Typing(this, S, T, Kind.SUBTYPE, false, noCapture);
    }

    /**
     * Returns one of the abstract types in this constraint.
     *
     * @return one of the abstract types in this constraint
     */
    public AbstractType getS() {
        return S;
    }

    @Override
    public Kind getKind() {
        return kind;
    }

    @Override
    public Set<Variable> getInputVariables() {
        return Collections.emptySet();
    }

    @Override
    public Set<Variable> getOutputVariables() {
        return Collections.emptySet();
    }

    @Override
    public Set<Variable> getInferenceVariables() {
        // addAllLazily does not mutate its first argument.
        Set<Variable> vars = Collections.emptySet();
        vars = addAllLazily(vars, T.getInferenceVariables());
        vars = addAllLazily(vars, S.getInferenceVariables());
        return vars;
    }

    @Override
    public void applyInstantiations() {
        super.applyInstantiations();
        S = S.applyInstantiations();
    }

    @Override
    public ReductionResult reduce(Java8InferenceContext context) {

        switch (getKind()) {
            case TYPE_COMPATIBILITY:
                return reduceCompatible();
            case SUBTYPE:
                return reduceSubtyping(context);
            case CONTAINED:
                return reduceContained();
            case TYPE_EQUALITY:
                return reduceEquality();
            default:
                throw new BugInCF("Unexpected kind: " + getKind());
        }
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a subtyping constraint. See
     * JLS 18.2.3.
     *
     * @param context the context
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceSubtyping(Java8InferenceContext context) {
        if (S.isProper() && T.isProper()) {
            ReductionResult isSubtype = ((ProperType) S).isSubType((ProperType) T);
            if (isSubtype == ConstraintSet.TRUE) {
                return ConstraintSet.TRUE;
            } else if (((ProperType) S).isSubTypeUnchecked((ProperType) T) == ConstraintSet.TRUE) {
                return ReductionResult.UNCHECKED_CONVERSION;
            }
            return isSubtype;
        } else if (S.getTypeKind() == TypeKind.NULL) {
            if (T.isUseOfVariable()) {
                UseOfVariable tUseOf = (UseOfVariable) T;
                tUseOf.addQualifierBound(BoundKind.LOWER, S.getQualifiers());
            }
            return ConstraintSet.TRUE;
        } else if (T.getTypeKind() == TypeKind.NULL) {
            return ConstraintSet.FALSE;
        }

        if (S.isUseOfVariable() || T.isUseOfVariable()) {
            if (S.isUseOfVariable()) {
                // Per JLS 18.2.3, alpha <: T reduces to exactly that bound, even if T is a type
                // variable with a lower bound, such as the capture of "? super Integer". Do not
                // use T's lower bound as the upper bound of alpha instead: that over-constrains
                // alpha, which may be T itself.
                ((UseOfVariable) S).addBound(this, VariableBounds.BoundKind.UPPER, T);
            }
            if (T.isUseOfVariable()) {
                // Per JLS 18.2.3, S <: alpha reduces to exactly that bound, even if S is a capture
                // variable.  Do not add S's upper bound as a lower bound of alpha as well: that
                // over-constrains alpha.
                ((UseOfVariable) T).addBound(this, VariableBounds.BoundKind.LOWER, S);
            }
            return ConstraintSet.TRUE;
        }

        switch (T.getTypeKind()) {
            case DECLARED:
                return reduceSubtypeClass(context);
            case ARRAY:
                return reduceSubtypeArray();
            case WILDCARD:
            case TYPEVAR:
                return reduceSubtypeTypeVariable();
            case INTERSECTION:
                return reduceSubtypingIntersection();
            default:
                return ConstraintSet.FALSE;
        }
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a subtyping constraint where
     * {@code T} is a class type. See JLS 18.2.3.
     *
     * @param context the context
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceSubtypeClass(Java8InferenceContext context) {
        if (T.isParameterizedType()) {
            // let A1, ..., An be the type arguments of T. Among the supertypes of S, a
            // corresponding class or interface type is identified, with type arguments B1, ...,
            // Bn. If no such type exists, the constraint reduces to false. Otherwise, the
            // constraint reduces to the following new constraints:
            // for all i (1 <= i <= n), <Bi <= Ai>.

            AbstractType sAsSuper = S.asSuper(T.getJavaType());
            if (sAsSuper == null) {
                if (S.getTypeKind() == TypeKind.TYPEVAR) {
                    // javac's asSuper follows a type variable's chain of upper bounds; it ends in
                    // an inference variable here, as for a capture of "? extends alpha". Reduce
                    // upperBound(S) <: T, as javac's Types.isSubtype does (JLS 4.10.2); a proper
                    // bound still reduces to false.
                    return subtypeNoCapture(S.getTypeVarUpperBound(), T);
                }
                return ConstraintSet.FALSE;
            }
            // Capturing is not in the JLS, but otherwise wildcards appear in the constraints
            // against the type arguments, which causes crashes. Like javac, do not capture S if
            // it is not the type of an expression: for Bar<? extends V> <: Bar<? extends alpha>,
            // capturing would infer a fresh capture variable for alpha where javac infers V.
            // Capture conversion does not change a type variable or an intersection type (JLS
            // 5.1.10), so do not capture its bound, in which javac finds the supertype. The
            // exception is a wildcard whose counterpart is not a wildcard. That would be false,
            // so it does not occur for an argument, but for the declared bound Enum<E> of the type
            // parameter of a raw type such as in Enum::name, which javac does not check.
            if (!noCapture
                    && (S.getTypeKind() == TypeKind.DECLARED
                            || containsWildcardForNonWildcard(sAsSuper, T))) {
                sAsSuper = sAsSuper.capture(context);
            }
            if (sAsSuper.isRaw() || T.isRaw()) {
                return ReductionResult.UNCHECKED_CONVERSION;
            }

            List<AbstractType> Bs = sAsSuper.getTypeArguments();
            Iterator<AbstractType> As = T.getTypeArguments().iterator();
            List<Integer> covariantArgIndexes =
                    context.typeFactory
                            .getTypeHierarchy()
                            .getCovariantArgIndexes((AnnotatedDeclaredType) T.getAnnotatedType());
            ConstraintSet set = new ConstraintSet();
            List<AbstractType> capturedBs = null;
            int index = 0;
            for (AbstractType b : Bs) {
                AbstractType a = As.next();
                if (b.getTypeKind() == TypeKind.WILDCARD
                        && !b.isUpperBoundedWildcard()
                        && a.getTypeKind() == TypeKind.WILDCARD
                        && a.isUpperBoundedWildcard()) {
                    // The upper bound of a wildcard without an extends bound is the bound of its
                    // type parameter, as in javac's Types.containsType.  The upper bound of its
                    // capture is that bound.
                    if (capturedBs == null) {
                        capturedBs = sAsSuper.capture(context).getTypeArguments();
                    }
                    b = capturedBs.get(index).getTypeVarUpperBound();
                }
                boolean convarArg = covariantArgIndexes.contains(index);
                set.add(new Typing(this, b, a, Kind.CONTAINED, convarArg));
                index++;
            }
            // The type arguments of an inner class type include those of its enclosing types.
            // The enclosing types of sAsSuper and T are the same class, so the containment
            // constraints on their type arguments are the same as a subtyping constraint.
            AbstractType tEnclosing = T.getParameterizedEnclosingType();
            if (tEnclosing != null) {
                AbstractType sEnclosing = sAsSuper.getParameterizedEnclosingType();
                if (sEnclosing == null) {
                    // sAsSuper is a raw type such as Outer.Inner, whose enclosing type is raw.
                    return ReductionResult.UNCHECKED_CONVERSION;
                }
                set.add(subtypeNoCapture(sEnclosing, tEnclosing));
            }

            return set;
        } else if (S.getTypeKind() == TypeKind.TYPEVAR
                && TypesUtils.isCapturedTypeVariable(S.getJavaType())) {
            // The supertypes of a captured type variable are those of its upper bound, which here
            // mentions an inference variable, so whether T is among them is not yet known.  See
            // the comment in reduceSubtypeTypeVariable.
            return subtypeNoCapture(S.getTypeVarUpperBound(), T);
        } else {
            // The constraint reduces to true if T is among the supertypes of S, and false
            // otherwise.
            return ((InferenceType) S).isSubType((ProperType) T);
        }
    }

    /**
     * Returns true if a type argument of {@code type1} is a wildcard and the corresponding type
     * argument of {@code type2} is not.
     *
     * @param type1 a type; can be raw
     * @param type2 a type of the same class as {@code type1}; can be raw
     * @return true if a wildcard in {@code type1} corresponds to a type in {@code type2} that is
     *     not a wildcard
     */
    private static boolean containsWildcardForNonWildcard(AbstractType type1, AbstractType type2) {
        if (type1.isRaw() || type2.isRaw()) {
            return false;
        }
        Iterator<AbstractType> args2 = type2.getTypeArguments().iterator();
        for (AbstractType arg1 : type1.getTypeArguments()) {
            if (args2.next().getTypeKind() != TypeKind.WILDCARD
                    && arg1.getTypeKind() == TypeKind.WILDCARD) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a subtyping constraint where
     * {@code T} is an array type. See JLS 18.2.3.
     *
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceSubtypeArray() {
        AbstractType msArrayType = S.getMostSpecificArrayType();
        if (msArrayType == null) {
            return ConstraintSet.FALSE;
        }
        if (msArrayType.isPrimitiveArray() && T.isPrimitiveArray()) {
            return ConstraintSet.TRUE;
        } else {
            return subtypeNoCapture(msArrayType.getComponentType(), T.getComponentType());
        }
    }

    /**
     * Returns the inference variable that the upper bound {@code bound} of a capture variable is or
     * has as a direct component, or null if there is none. The result is {@code bound} itself, as
     * for the capture of {@code ? extends alpha}, or a bound of an intersection, as for the capture
     * of {@code ? extends alpha} for a type parameter with a bound. Inference variables nested in a
     * bound, as in {@code Comparable<alpha>}, are not found: a subtype of {@code Comparable<alpha>}
     * need not be a subtype of {@code alpha}.
     *
     * <p>For an intersection, the bound of the wildcard comes first (JLS 5.1.10), and that is the
     * one returned. Another inference variable among the bounds can only come from the bound of the
     * type parameter, of which the bound of the wildcard is a subtype.
     *
     * @param bound the upper bound of a capture variable
     * @return the inference variable that {@code bound} is or has as a direct component, or null
     */
    private static @Nullable UseOfVariable inferenceVariableBound(AbstractType bound) {
        if (bound.isUseOfVariable()) {
            return (UseOfVariable) bound;
        } else if (bound.getTypeKind() == TypeKind.INTERSECTION) {
            for (AbstractType intersectionBound : bound.getIntersectionBounds()) {
                if (intersectionBound.isUseOfVariable()) {
                    return (UseOfVariable) intersectionBound;
                }
            }
        }
        return null;
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a subtyping constraint where
     * {@code T} is a type variable. See JLS 18.2.3.
     *
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceSubtypeTypeVariable() {
        if (S.getTypeKind() == TypeKind.INTERSECTION) {
            return ConstraintSet.TRUE;
        }
        boolean isCaptureS =
                S.getTypeKind() == TypeKind.TYPEVAR
                        && TypesUtils.isCapturedTypeVariable(S.getJavaType());
        if (isCaptureS && T.getTypeKind() == TypeKind.TYPEVAR) {
            AbstractType sBound = S.getTypeVarUpperBound();
            UseOfVariable alpha = inferenceVariableBound(sBound);
            if (alpha != null) {
                // S is the capture of "? extends alpha" for an inference variable alpha, possibly
                // with the bound of the type parameter, so it suffices that alpha <: T. Reducing to
                // S <: the lower bound of T instead, as JLS 18.2.3 does, gives the bound
                // alpha <: that lower bound, which is false for alpha = T if T is the capture of
                // "? super X". For a T without a lower bound, the final case below would reduce
                // an intersection bound of S to TRUE and lose alpha <: T. No other bound of S can
                // be a subtype of such a T: a bound of a type parameter that is a class type is
                // not, and one that is a type variable is a supertype of alpha, as javac requires
                // for the wildcard to be within the bound.
                return subtypeNoCapture(alpha, T);
            }
            if (sBound.getTypeKind() == TypeKind.TYPEVAR
                    && TypesUtils.isCapturedTypeVariable(sBound.getJavaType())
                    && !sBound.isProper()) {
                // The upper bound of S is another capture that is not proper, as the capture of
                // "? extends alpha" for "Y extends X" is bounded by the capture for X. S <: T if
                // that capture is a subtype of T, which this case then reduces through its bound.
                return subtypeNoCapture(sBound, T);
            }
        }
        if (T.getTypeKind() == TypeKind.TYPEVAR && T.isLowerBoundTypeVariable()) {
            return subtypeSameCapture(S, T.getTypeVarLowerBound());
        } else if (T.getTypeKind() == TypeKind.WILDCARD && T.isLowerBoundedWildcard()) {
            return subtypeSameCapture(S, T.getWildcardLowerBound());
        } else if (isCaptureS) {
            // JLS 18.2.3 lists only the intersection and lower-bound cases above and otherwise
            // reduces to false, which is wrong for a capture variable: by the definition of
            // capture conversion, a captured type variable is always a subtype of its own upper
            // bound, whichever kind of wildcard -- "? extends X", "? super X", or unbounded -- it
            // was captured from.  It therefore suffices for that upper bound to be a subtype of
            // T.  This is a sound step, not an equivalence: it can turn a true constraint into a
            // false one, never the reverse.
            return subtypeNoCapture(S.getTypeVarUpperBound(), T);
        } else {
            return ConstraintSet.FALSE;
        }
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a subtyping constraint where
     * {@code T} is an intersection type. See JLS 18.2.3.
     *
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceSubtypingIntersection() {
        ConstraintSet constraintSet = new ConstraintSet();
        for (AbstractType bound : T.getIntersectionBounds()) {
            constraintSet.add(subtypeSameCapture(S, bound));
        }
        return constraintSet;
    }

    /**
     * Returns the result of reducing this constraint, assuming it is a containment constraint. See
     * JLS 18.2.3.
     *
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceContained() {
        if (T.getTypeKind() != TypeKind.WILDCARD) {
            if (S.getTypeKind() == TypeKind.WILDCARD) {
                return ConstraintSet.FALSE;
            }
            if (isCovarTypeArg) {
                return subtypeNoCapture(S, T);
            }
            return new Typing(this, S, T, Kind.TYPE_EQUALITY);

        } else if (T.isUnboundWildcard()) {
            return ConstraintSet.TRUE;
        } else if (T.isUpperBoundedWildcard()) {
            AbstractType bound = T.getWildcardUpperBound();
            if (S.getTypeKind() == TypeKind.WILDCARD) {
                // S has an extends bound; see reduceSubtypeClass.
                return subtypeNoCapture(S.getWildcardUpperBound(), bound);
            } else {
                return subtypeNoCapture(S, bound);
            }
        } else { // T is lower bounded wildcard
            AbstractType tPrime = T.getWildcardLowerBound();
            if (S.getTypeKind() != TypeKind.WILDCARD) {
                return subtypeNoCapture(tPrime, S);
            } else if (S.isLowerBoundedWildcard()) {
                return subtypeNoCapture(tPrime, S.getWildcardLowerBound());
            } else {
                return ConstraintSet.FALSE;
            }
        }
    }

    /**
     * Returns the result of reducing this constraint, assume it is a type compatibility constraint.
     * See JLS 18.2.2
     *
     * @return the result of reducing the constraint
     */
    private ReductionResult reduceCompatible() {
        if (T.isProper() && S.isProper()) {
            // the constraint reduces to true if S is compatible in a loose invocation context
            // with T (5.3), and false otherwise.
            ReductionResult r = ((ProperType) S).isSubTypeUnchecked((ProperType) T);
            if (ConstraintSet.TRUE == r) {
                return ConstraintSet.TRUE;
            }
            return ((ProperType) S).isAssignable((ProperType) T);
        } else if (S.isProper() && S.getTypeKind().isPrimitive()) {
            return new Typing(this, ((ProperType) S).boxType(), T, Kind.TYPE_COMPATIBILITY);
        } else if (T.isProper() && T.getTypeKind().isPrimitive()) {
            return new Typing(this, S, ((ProperType) T).boxType(), Kind.TYPE_EQUALITY);
        } else if (T.isParameterizedType() && !S.isUseOfVariable()) {
            // Otherwise, if T is a parameterized type of the form G<T1, ..., Tn>,
            // and there exists no type of the form G<...> that is a supertype of S,
            // but the raw type G is a supertype of S, then the constraint reduces to true.
            AbstractType superS = S.asSuper(T.getJavaType());
            if (superS != null && superS.isRaw()) {
                return ReductionResult.UNCHECKED_CONVERSION;
            }
        } else if (T.getTypeKind() == TypeKind.ARRAY
                && T.getComponentType().isParameterizedType()) {
            AbstractType superS = S.asSuper(T.getJavaType());
            if (superS != null && superS.getComponentType().isRaw()) {
                return ReductionResult.UNCHECKED_CONVERSION;
            }
        }

        return new Typing(this, S, T, Kind.SUBTYPE);
    }

    /**
     * Returns the result of reducing this constraint, assume it is an equality constraint. See JLS
     * 18.2.4
     *
     * @return the result of reducing the constraint
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    private ReductionResult reduceEquality() {
        if (S.isProper()) {
            if (T.isProper()) {
                // If S and T are proper types, the constraint reduces to true if S is the same
                // as T (4.3.4), and false otherwise.
                return ConstraintSet.TRUE;
            }
            ProperType sProper = (ProperType) S;
            if (sProper.getTypeKind() == TypeKind.NULL || sProper.getTypeKind().isPrimitive()) {
                // if S or T is the null type, the constraint reduces to false.
                return ConstraintSet.FALSE;
            }
        } else if (T.isProper()) {
            ProperType tProper = (ProperType) T;
            if (tProper.getTypeKind() == TypeKind.NULL || tProper.getTypeKind().isPrimitive()) {
                // if S or T is the null type, the constraint reduces to false.
                return ConstraintSet.FALSE;
            }
        }

        if (S.isUseOfVariable() || T.isUseOfVariable()) {
            if (S.isUseOfVariable()) {
                ((UseOfVariable) S).addBound(this, VariableBounds.BoundKind.EQUAL, T);
            }
            if (T.isUseOfVariable()) {
                ((UseOfVariable) T).addBound(this, VariableBounds.BoundKind.EQUAL, S);
            }
            return ConstraintSet.TRUE;
        }

        List<AbstractType> sTypeArgs = S.getTypeArguments();
        List<AbstractType> tTypeArgs = T.getTypeArguments();
        if (sTypeArgs != null && tTypeArgs != null && sTypeArgs.size() == tTypeArgs.size()) {
            // Assume if both have type arguments, then S and T are class or interface types with
            // the same erasure
            ConstraintSet constraintSet = new ConstraintSet();
            for (int i = 0; i < tTypeArgs.size(); i++) {
                if (tTypeArgs.get(i) != sTypeArgs.get(i)) {
                    constraintSet.add(
                            new Typing(
                                    this, tTypeArgs.get(i), sTypeArgs.get(i), Kind.TYPE_EQUALITY));
                }
            }
            // The type arguments of an inner class type include those of its enclosing types.
            AbstractType sEnclosing = S.getParameterizedEnclosingType();
            AbstractType tEnclosing = T.getParameterizedEnclosingType();
            if (sEnclosing != null && tEnclosing != null) {
                constraintSet.add(new Typing(this, sEnclosing, tEnclosing, Kind.TYPE_EQUALITY));
            }
            return constraintSet;
        }

        AbstractType sComponentType = S.getComponentType();
        AbstractType tComponentType = T.getComponentType();
        if (sComponentType != null && tComponentType != null) {
            return new Typing(this, sComponentType, tComponentType, Kind.TYPE_EQUALITY);
        }

        if (T.getTypeKind() == TypeKind.WILDCARD && S.getTypeKind() == TypeKind.WILDCARD) {
            if (T.isUnboundWildcard() && S.isUnboundWildcard()) {
                return ConstraintSet.TRUE;
            } else if (!S.isLowerBoundedWildcard() && !T.isLowerBoundedWildcard()) {
                return new Typing(
                        this,
                        S.getWildcardUpperBound(),
                        T.getWildcardUpperBound(),
                        Kind.TYPE_EQUALITY);
            } else if (T.isLowerBoundedWildcard() && S.isLowerBoundedWildcard()) {
                return new Typing(
                        this,
                        T.getWildcardLowerBound(),
                        S.getWildcardLowerBound(),
                        Kind.TYPE_EQUALITY);
            }
        }
        return ConstraintSet.FALSE;
    }

    @Override
    public String toString() {
        switch (kind) {
            case TYPE_COMPATIBILITY:
                return S + " -> " + T;
            case SUBTYPE:
                return S + " <: " + T;
            case CONTAINED:
                return S + " <= " + T;
            case TYPE_EQUALITY:
                return S + " = " + T;
            default:
                assert false;
                return super.toString();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }

        Typing typing = (Typing) o;

        return S.equals(typing.S) && kind == typing.kind && noCapture == typing.noCapture;
    }

    /** Cached hash code to prevent repeated recomputation of complex deep-hashes. */
    private int cachedHashCode = 0;

    @Override
    public int hashCode() {
        if (cachedHashCode == 0) {
            int result = super.hashCode();
            result = 31 * result + S.hashCode();
            result = 31 * result + kind.hashCode();
            result = 31 * result + Boolean.hashCode(noCapture);
            cachedHashCode = result == 0 ? 1 : result;
        }
        return cachedHashCode;
    }
}
