package org.checkerframework.framework.util.typeinference8.types;

import org.checkerframework.checker.interning.qual.FindDistinct;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.util.typeinference8.constraint.Constraint;
import org.checkerframework.framework.util.typeinference8.constraint.Constraint.Kind;
import org.checkerframework.framework.util.typeinference8.constraint.ConstraintSet;
import org.checkerframework.framework.util.typeinference8.constraint.QualifierTyping;
import org.checkerframework.framework.util.typeinference8.constraint.TypeConstraint;
import org.checkerframework.framework.util.typeinference8.constraint.Typing;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Resolution;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ElementKind;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/** Data structure to stores the bounds of a variable. */
public class VariableBounds {

    /** Kind of bound. */
    public enum BoundKind {
        /** {@code other type <: this } */
        LOWER,
        /** {@code this <: other type } */
        UPPER,
        /** {@code this = other type } */
        EQUAL;
    }

    /** The variable whose bounds this class represents. */
    private final Variable variable;

    /** The context. */
    private final Java8InferenceContext context;

    /** The type to which this variable is instantiated. */
    private ProperType instantiation = null;

    /**
     * Whether every bound in {@link #bounds} is a proper type. When true, {@link
     * #applyInstantiationsToBounds} can skip re-scanning the bounds: {@link
     * ProperType#applyInstantiations} is the identity, so a fully-proper bound set cannot change.
     * Maintained at the only places {@link #bounds} is mutated ({@link #addBound}, {@link
     * #restore}, and the rebuild in {@link #applyInstantiationsToBounds}); the constructor leaves
     * it vacuously true for the empty bound set.
     */
    private boolean allBoundsProper = true;

    // Incorporation worklist: the BoundSet incorporation fixed point re-scans only the variables
    // whose bounds can have changed -- a variable is re-scanned only after a variable it depends on
    // is instantiated -- instead of scanning every variable every round. This is a finer-grained
    // version of allBoundsProper that also skips constraints.applyInstantiations() for an unchanged
    // variable. The worklist is an optimization only: incorporateToFixedPoint confirms each fixed
    // point with a full un-gated rescan that self-corrects any variable the worklist wrongly
    // skipped, so the result is always identical to scanning every variable every round.

    /**
     * Whether this variable might have changed under {@code applyInstantiations} since its last
     * clean scan -- true initially, set true whenever a bound is added to it or a variable it
     * depends on is (re-)instantiated, cleared after a scan.
     */
    private boolean dirty = true;

    /**
     * Over-approximate, append-only reverse-dependency edges: the variables whose bounds mention
     * this variable, recorded in {@link #addBound}. When this variable is instantiated, every
     * dependent's bounds may change, so each is marked {@link #dirty}. Over-approximation is safe
     * by construction: a stale edge causes only a harmless extra re-scan; a *missing* edge would
     * let the worklist skip needed work, which the self-correcting full rescan in {@link
     * org.checkerframework.framework.util.typeinference8.bound.BoundSet#incorporateToFixedPoint}
     * catches and applies.
     */
    private final Set<Variable> dependents = new LinkedHashSet<>();

    /**
     * Bounds on this variable. Stored as a map from kind of bound (upper, lower, equal) to a set of
     * {@link AbstractType}s.
     */
    public final EnumMap<BoundKind, Set<AbstractType>> bounds = new EnumMap<>(BoundKind.class);

    /**
     * The number of declared bounds of the type parameter. They are the first upper bounds in
     * {@link #bounds}: {@link Variable#initialBounds} adds them before any other bound, and
     * everything that replaces the bounds keeps their order. Two of them never become equal,
     * because the bounds of a type parameter are different classes or interfaces. Used only in
     * error messages.
     */
    private int numDeclaredBounds = 0;

    /**
     * Qualifier bounds on this variable. Stored as a map from kind of bound (upper, lower, equal)
     * to a set of {@link AnnotationMirror}s. A qualifier bound is a bound on the primary annotation
     * of this variable.
     */
    public final EnumMap<BoundKind, Set<AbstractQualifier>> qualifierBounds =
            new EnumMap<>(BoundKind.class);

    /** Constraints implied by complementary pairs of bounds found during incorporation. */
    public final ConstraintSet constraints = new ConstraintSet();

    /** True if this variable has a throws bounds. */
    public boolean hasThrowsBound = false;

    /** Saved bounds used in the event the first attempt at resolution fails. */
    public EnumMap<BoundKind, LinkedHashSet<AbstractType>> savedBounds = null;

    /** Saved qualifier bounds used in the event the first attempt at resolution fails. */
    public EnumMap<BoundKind, LinkedHashSet<AbstractQualifier>> savedQualifierBounds = null;

    /**
     * The constraints in {@link #constraints} when the bounds were saved, used in the event the
     * first attempt at resolution fails.
     */
    private @Nullable Set<Constraint> savedConstraints = null;

    /**
     * Creates bounds for {@code variable}.
     *
     * @param variable a variable
     * @param context the context
     */
    public VariableBounds(Variable variable, Java8InferenceContext context) {
        this.variable = variable;
        this.context = context;
        bounds.put(BoundKind.EQUAL, new LinkedHashSet<>());
        bounds.put(BoundKind.UPPER, new LinkedHashSet<>());
        bounds.put(BoundKind.LOWER, new LinkedHashSet<>());

        qualifierBounds.put(BoundKind.EQUAL, new LinkedHashSet<>());
        qualifierBounds.put(BoundKind.UPPER, new LinkedHashSet<>());
        qualifierBounds.put(BoundKind.LOWER, new LinkedHashSet<>());
    }

    /** Save the current bounds in case the first attempt at resolution fails. */
    public void save() {
        savedConstraints = constraints.identitySnapshot();
        savedBounds = new EnumMap<>(BoundKind.class);
        savedBounds.put(BoundKind.EQUAL, new LinkedHashSet<>(bounds.get(BoundKind.EQUAL)));
        savedBounds.put(BoundKind.UPPER, new LinkedHashSet<>(bounds.get(BoundKind.UPPER)));
        savedBounds.put(BoundKind.LOWER, new LinkedHashSet<>(bounds.get(BoundKind.LOWER)));

        savedQualifierBounds = new EnumMap<>(BoundKind.class);
        savedQualifierBounds.put(
                BoundKind.EQUAL, new LinkedHashSet<>(qualifierBounds.get(BoundKind.EQUAL)));
        savedQualifierBounds.put(
                BoundKind.UPPER, new LinkedHashSet<>(qualifierBounds.get(BoundKind.UPPER)));
        savedQualifierBounds.put(
                BoundKind.LOWER, new LinkedHashSet<>(qualifierBounds.get(BoundKind.LOWER)));
    }

    /**
     * Restore the bounds to the state previously saved. This method is called if the first attempt
     * at resolution fails.
     */
    public void restore() {
        assert savedBounds != null;
        assert savedConstraints != null;
        // Drop the constraints that incorporating the failed attempt added and left unreduced:
        // they apply its instantiations, which no longer hold. This is not a full restore: a saved
        // constraint that the failed attempt removed is not added back, and a saved constraint that
        // is still here is the same instance, which the attempt may have changed by applying its
        // instantiations.
        constraints.retainOnly(savedConstraints);
        instantiation = null;
        bounds.clear();
        bounds.put(BoundKind.EQUAL, new LinkedHashSet<>(savedBounds.get(BoundKind.EQUAL)));
        bounds.put(BoundKind.UPPER, new LinkedHashSet<>(savedBounds.get(BoundKind.UPPER)));
        bounds.put(BoundKind.LOWER, new LinkedHashSet<>(savedBounds.get(BoundKind.LOWER)));
        allBoundsProper = computeAllBoundsProper();
        // Rollback changed this variable's bounds and un-instantiated it; force a re-scan of it and
        // of everything that depended on its previous instantiation.
        dirty = true;
        markDependentsDirty();
        qualifierBounds.clear();
        qualifierBounds.put(
                BoundKind.EQUAL, new LinkedHashSet<>(savedQualifierBounds.get(BoundKind.EQUAL)));
        qualifierBounds.put(
                BoundKind.UPPER, new LinkedHashSet<>(savedQualifierBounds.get(BoundKind.UPPER)));
        qualifierBounds.put(
                BoundKind.LOWER, new LinkedHashSet<>(savedQualifierBounds.get(BoundKind.LOWER)));
        // After the qualifier bounds are restored: they can determine the qualifiers.
        for (AbstractType t : bounds.get(BoundKind.EQUAL)) {
            if (t.isProper()) {
                setInstantiation((ProperType) t);
            }
        }
    }

    /**
     * Returns true if this has a throws bound.
     *
     * @return true if this has a throws bound
     */
    public boolean hasThrowsBound() {
        return hasThrowsBound;
    }

    /**
     * Set has throws bound.
     *
     * @param b has thrown bound
     */
    public void setHasThrowsBound(boolean b) {
        hasThrowsBound = b;
    }

    /**
     * Adds {@code otherType} as bound against this variable.
     *
     * @param parent the constraint whose reduction created this bound
     * @param kind the kind of bound
     * @param otherType the bound type
     * @return if a new bound was added
     */
    public boolean addBound(Constraint parent, BoundKind kind, AbstractType otherType) {
        if (otherType.isUseOfVariable() && ((UseOfVariable) otherType).getVariable() == variable) {
            return false;
        }
        if (kind == BoundKind.EQUAL && otherType.isProper()) {
            setInstantiation(((ProperType) otherType).boxType());
        }
        if (bounds.get(kind).add(otherType)) {
            // This variable's own bounds just changed, so it must be (re-)scanned.
            dirty = true;
            if (!otherType.isProper()) {
                allBoundsProper = false;
                // Record reverse edges: when any variable beta mentioned in this new bound is
                // instantiated, this variable's bounds may change and must be re-scanned.
                for (Variable beta : otherType.getInferenceVariables()) {
                    beta.getBounds().dependents.add(variable);
                }
            }
            addConstraintsFromComplementaryBounds(parent, kind, otherType);
            if (!otherType.ignoreAnnotations) {
                Set<AbstractQualifier> aQuals = otherType.getQualifiers();
                if (otherType.isUseOfVariable()) {
                    // The primary annotations of a use of another variable bound this variable
                    // whatever the other variable is instantiated to. Record them: this variable
                    // may be resolved before the use becomes a proper type.
                    addQualifierBound(kind, aQuals);
                } else {
                    addConstraintsFromComplementaryQualifierBounds(kind, aQuals);
                }
            }
            return true;
        }
        return false;
    }

    /**
     * Adds a declared bound of the type parameter as an upper bound of this variable. All declared
     * bounds must be added before any other upper bound.
     *
     * @param declaredBound a declared bound of the type parameter
     */
    /*package-private*/ void addDeclaredBound(AbstractType declaredBound) {
        assert bounds.get(BoundKind.UPPER).size() == numDeclaredBounds
                : "Declared bound added after another upper bound: " + declaredBound;
        if (addBound(null, BoundKind.UPPER, declaredBound)) {
            numDeclaredBounds++;
        }
    }

    /**
     * Adds the constraint that {@code boundType}, an equal or lower bound of this variable, is a
     * subtype of each upper bound of this variable.
     *
     * @param parent the constraint whose reduction created the bound {@code boundType}
     * @param boundType the type of an equal or lower bound
     */
    private void addUpperBoundConstraints(Constraint parent, @FindDistinct AbstractType boundType) {
        int index = 0;
        for (AbstractType upperBound : bounds.get(BoundKind.UPPER)) {
            if (boundType != upperBound) {
                Typing constraint = new Typing(parent, boundType, upperBound, Kind.SUBTYPE);
                if (index < numDeclaredBounds) {
                    constraint.declaredBoundOf = variable;
                }
                constraints.add(constraint);
            }
            index++;
        }
    }

    /**
     * Adds {@code qualifiers} as a qualifier bound against this variable.
     *
     * @param kind the kind of bound
     * @param qualifiers the qualifiers
     */
    public void addQualifierBound(BoundKind kind, Set<? extends AbstractQualifier> qualifiers) {
        // Pre-filter qualifiers to avoid triggering expensive complementary constraints
        // when the qualifier bounds are already present. This avoids redundant recursive work.
        Set<AbstractQualifier> newQualifiers = new LinkedHashSet<>();
        Set<AbstractQualifier> existing = qualifierBounds.get(kind);
        for (AbstractQualifier q : qualifiers) {
            if (!existing.contains(q)) {
                newQualifiers.add(q);
            }
        }
        if (newQualifiers.isEmpty()) {
            return;
        }
        addConstraintsFromComplementaryQualifierBounds(kind, newQualifiers);
        addConstraintsFromComplementaryBounds(kind, newQualifiers);
        existing.addAll(newQualifiers);
    }

    /**
     * Add constraints created via incorporation of the bound. See JLS 18.3.1.
     *
     * @param kind the kind of bound
     * @param qualifiers the qualifiers
     */
    public void addConstraintsFromComplementaryQualifierBounds(
            BoundKind kind, Set<? extends AbstractQualifier> qualifiers) {
        Set<AbstractQualifier> equalBounds = qualifierBounds.get(BoundKind.EQUAL);
        switch (kind) {
            case EQUAL:
                addQualifierConstraint(qualifiers, equalBounds, Kind.QUALIFIER_EQUALITY);
                addQualifierConstraint(
                        qualifierBounds.get(BoundKind.LOWER), qualifiers, Kind.QUALIFIER_SUBTYPE);
                addQualifierConstraint(
                        qualifiers, qualifierBounds.get(BoundKind.UPPER), Kind.QUALIFIER_SUBTYPE);
                break;
            case LOWER:
                addQualifierConstraint(qualifiers, equalBounds, Kind.QUALIFIER_SUBTYPE);
                addQualifierConstraint(
                        qualifiers, qualifierBounds.get(BoundKind.UPPER), Kind.QUALIFIER_SUBTYPE);
                break;
            default: // UPPER
                addQualifierConstraint(equalBounds, qualifiers, Kind.QUALIFIER_SUBTYPE);
                addQualifierConstraint(
                        qualifierBounds.get(BoundKind.LOWER), qualifiers, Kind.QUALIFIER_SUBTYPE);
                break;
        }
    }

    /**
     * Adds the constraint that each {@link QualifierVar} in {@code qualifiers} is a supertype of
     * the qualifier in {@code lowerBounds} in the same hierarchy.
     *
     * @param lowerBounds the primary qualifiers of a subtype of a use of this variable
     * @param qualifiers the primary qualifiers of that use
     */
    /*package-private*/ void addQualifierVarLowerBounds(
            Set<AbstractQualifier> lowerBounds, Set<AbstractQualifier> qualifiers) {
        Set<AbstractQualifier> qualifierVars = new LinkedHashSet<>(qualifiers);
        qualifierVars.removeIf(q -> !(q instanceof QualifierVar));
        addQualifierConstraint(lowerBounds, qualifierVars, Kind.QUALIFIER_SUBTYPE);
    }

    /**
     * Add a {@link QualifierTyping} constraint for a qualifier in {@code setT} and the qualifier in
     * {@code setS} in the same hierarchy.
     *
     * @param setT a set of abstract qualifiers on the left side of the constraint
     * @param setS a set of abstract qualifiers on the right side of the constraint
     * @param kind the kind of constraint
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    private void addQualifierConstraint(
            Set<? extends AbstractQualifier> setT,
            Set<? extends AbstractQualifier> setS,
            Kind kind) {
        for (AbstractQualifier t : setT) {
            for (AbstractQualifier s : setS) {
                if (s != t && s.sameHierarchy(t)) {
                    constraints.add(new QualifierTyping(t, s, kind, variable));
                }
            }
        }
    }

    /**
     * Add constraints created via incorporation of the bound. See JLS 18.3.1.
     *
     * @param parent the constraint whose reduction created this bound
     * @param kind the kind of bound
     * @param boundType the type of the bound
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    public void addConstraintsFromComplementaryBounds(
            Constraint parent, BoundKind kind, AbstractType boundType) {
        if (parent instanceof TypeConstraint) {
            ((TypeConstraint) parent).source = "complementary bound";
        }
        switch (kind) {
            case EQUAL:
                for (AbstractType t : bounds.get(BoundKind.EQUAL)) {
                    if (boundType != t) {
                        constraints.add(new Typing(parent, boundType, t, Kind.TYPE_EQUALITY));
                    }
                }
                for (AbstractType t : bounds.get(BoundKind.LOWER)) {
                    if (boundType != t) {
                        constraints.add(new Typing(parent, t, boundType, Kind.SUBTYPE));
                    }
                }
                addUpperBoundConstraints(parent, boundType);
                break;
            case LOWER:
                for (AbstractType t : bounds.get(BoundKind.EQUAL)) {
                    if (boundType != t) {
                        constraints.add(new Typing(parent, boundType, t, Kind.SUBTYPE));
                    }
                }
                addUpperBoundConstraints(parent, boundType);
                break;
            case UPPER:
                for (AbstractType t : bounds.get(BoundKind.EQUAL)) {
                    if (boundType != t) {
                        constraints.add(new Typing(parent, t, boundType, Kind.SUBTYPE));
                    }
                }
                for (AbstractType t : bounds.get(BoundKind.LOWER)) {
                    if (boundType != t) {
                        constraints.add(new Typing(parent, t, boundType, Kind.SUBTYPE));
                    }
                }
                break;
        }

        if (kind == BoundKind.UPPER) {
            // When a bound set contains a pair of bounds var <: S and var <: T, and there exists
            // a supertype of S of the form G<S1, ..., Sn> and
            // a supertype of T of the form G<T1,..., Tn> (for some generic class or interface, G),
            // then for all i (1 <= i <= n), if Si and Ti are types (not wildcards),
            // the constraint formula <Si = Ti> is implied.
            if (boundType.isInferenceType() || boundType.isProper()) {
                for (AbstractType t : bounds.get(BoundKind.UPPER)) {
                    if (boundType != t && (t.isProper() || t.isInferenceType())) {
                        constraints.addAll(getConstraintsFromParameterized(boundType, t));
                    }
                }
            }
        }
        if (boundType.isUseOfVariable() && !boundType.ignoreAnnotations) {
            UseOfVariable boundVar = (UseOfVariable) boundType;
            switch (kind) {
                case EQUAL:
                    boundVar.addQualifierBound(
                            BoundKind.EQUAL, qualifierBounds.get(BoundKind.EQUAL));
                    boundVar.addQualifierBound(
                            BoundKind.LOWER, qualifierBounds.get(BoundKind.LOWER));
                    boundVar.addQualifierBound(
                            BoundKind.UPPER, qualifierBounds.get(BoundKind.UPPER));
                    break;
                case LOWER:
                    boundVar.addQualifierBound(
                            BoundKind.UPPER, qualifierBounds.get(BoundKind.EQUAL));
                    boundVar.addQualifierBound(
                            BoundKind.LOWER, qualifierBounds.get(BoundKind.LOWER));
                    break;
                case UPPER:
                    boundVar.addQualifierBound(
                            BoundKind.LOWER, qualifierBounds.get(BoundKind.EQUAL));
                    boundVar.addQualifierBound(
                            BoundKind.UPPER, qualifierBounds.get(BoundKind.UPPER));
                    break;
            }
        }
    }

    /**
     * Adds constraints from complementary bounds.
     *
     * @param kind kind of bound
     * @param s qualifiers
     */
    public void addConstraintsFromComplementaryBounds(
            BoundKind kind, Set<? extends AbstractQualifier> s) {
        // Copy bound to equal variables
        for (AbstractType t : bounds.get(BoundKind.EQUAL)) {
            copyQualifierBound(t, kind, s);
        }

        if (kind == BoundKind.EQUAL || kind == BoundKind.UPPER) {
            for (AbstractType t : bounds.get(BoundKind.LOWER)) {
                copyQualifierBound(t, BoundKind.UPPER, s);
            }
        }

        if (kind == BoundKind.EQUAL || kind == BoundKind.LOWER) {
            for (AbstractType t : bounds.get(BoundKind.UPPER)) {
                copyQualifierBound(t, BoundKind.LOWER, s);
            }
        }
    }

    /**
     * If {@code type} is a use of a variable, adds {@code qualifiers} as a qualifier bound of that
     * variable, unless {@link UseOfVariable#hasPrimaryAnno}: the primary annotation of the use
     * replaces the qualifier of the variable, so a bound of such a use says nothing about the
     * variable.
     *
     * @param type a type
     * @param kind the kind of bound
     * @param qualifiers the qualifiers
     */
    private static void copyQualifierBound(
            AbstractType type, BoundKind kind, Set<? extends AbstractQualifier> qualifiers) {
        if (type.isUseOfVariable() && !((UseOfVariable) type).hasPrimaryAnno()) {
            ((UseOfVariable) type)
                    .getVariable()
                    .getBounds()
                    .qualifierBounds
                    .get(kind)
                    .addAll(qualifiers);
        }
    }

    /**
     * Returns the constraints between the type arguments to {@code s} and {@code t}.
     *
     * <p>If the there exists a supertype of S of the form {@code G<S1, ..., Sn>} and a supertype of
     * T of the form {@code G<T1,..., Tn>} (for some generic class or interface, G), then for all i
     * ({@code 1 <= i <= n}), if Si and Ti are types (not wildcards), the constraint formula {@code
     * <Si = Ti>} is implied.
     *
     * <p>If G is {@code Enum} and {@code s} (or {@code t}) is an enum type E, {@code
     * SupertypeFinder.createEnumSuperType} gives the type argument of {@code Enum<E>} the primary
     * qualifiers of E, which do not hold for the subtypes of E. So only the Java type is implied,
     * by a subtype constraint against a copy of E whose qualifiers are ignored; an enum type has no
     * other subtype. See eisop#2414.
     *
     * @param s an upper bound
     * @param t another upper bound
     * @return the constraints between the type arguments to {@code s} and {@code t}
     */
    private List<Typing> getConstraintsFromParameterized(AbstractType s, AbstractType t) {
        String source = "Constraint from parameterized bound.";

        Pair<AbstractType, AbstractType> pair =
                context.inferenceTypeFactory.getParameterizedSupers(s, t);

        if (pair == null) {
            return Collections.emptyList();
        }

        List<AbstractType> ss = pair.first.getTypeArguments();
        List<AbstractType> ts = pair.second.getTypeArguments();
        assert ss.size() == ts.size();

        boolean enumSuper = TypesUtils.isDeclaredOfName(pair.first.getJavaType(), "java.lang.Enum");
        boolean sIsEnum = enumSuper && isEnumType(s);
        boolean tIsEnum = enumSuper && isEnumType(t);

        List<Typing> constraints = new ArrayList<>();
        for (int i = 0; i < ss.size(); i++) {
            AbstractType si = ss.get(i);
            AbstractType ti = ts.get(i);
            if (si.getTypeKind() == TypeKind.WILDCARD || ti.getTypeKind() == TypeKind.WILDCARD) {
                continue;
            }
            if (sIsEnum) {
                constraints.add(new Typing(source, ti, ignoreQualifiers(si), Kind.SUBTYPE));
            } else if (tIsEnum) {
                constraints.add(new Typing(source, si, ignoreQualifiers(ti), Kind.SUBTYPE));
            } else {
                constraints.add(new Typing(source, si, ti, Kind.TYPE_EQUALITY));
            }
        }
        return constraints;
    }

    /**
     * Returns true if {@code type} is an enum type.
     *
     * @param type a type
     * @return true if {@code type} is an enum type
     */
    private static boolean isEnumType(AbstractType type) {
        TypeMirror javaType = type.getJavaType();
        return javaType.getKind() == TypeKind.DECLARED
                && ((DeclaredType) javaType).asElement().getKind() == ElementKind.ENUM;
    }

    /**
     * Returns a copy of {@code type} whose qualifiers are ignored: its primary qualifiers are the
     * top qualifiers and it is marked so that constraints against it compare only Java types, as
     * {@link UseOfVariable#addBound} marks the upper bounds of a use with a primary qualifier.
     *
     * @param type a type
     * @return a copy of {@code type} whose qualifiers are ignored
     */
    private AbstractType ignoreQualifiers(AbstractType type) {
        AnnotatedTypeMirror copy = type.getAnnotatedType().deepCopy();
        copy.replaceAnnotations(context.typeFactory.getQualifierHierarchy().getTopAnnotations());
        return type.create(copy, type.getJavaType(), true);
    }

    /**
     * Returns true if this variable only has bounds against proper types.
     *
     * @return true if this variable only has bounds against proper types
     */
    public boolean onlyProperBounds() {
        for (BoundKind k : BoundKind.values()) {
            for (AbstractType bound : bounds.get(k)) {
                if (!bound.isProper()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Returns all lower bounds that are proper types.
     *
     * @return all lower bounds that are proper types
     */
    public Set<ProperType> findProperLowerBounds() {
        LinkedHashSet<ProperType> set = new LinkedHashSet<>();
        for (AbstractType bound : bounds.get(BoundKind.LOWER)) {
            if (bound.isProper()) {
                set.add((ProperType) bound);
            }
        }
        return set;
    }

    /**
     * Returns all upper bounds that proper types.
     *
     * @return all upper bounds that are proper types
     */
    public Set<ProperType> findProperUpperBounds() {
        LinkedHashSet<ProperType> set = new LinkedHashSet<>();
        for (AbstractType bound : bounds.get(BoundKind.UPPER)) {
            if (bound.isProper()) {
                set.add((ProperType) bound);
            }
        }
        return set;
    }

    /**
     * Returns all upper bounds, including those that are another inference variable.
     *
     * @return all upper bounds
     */
    public Set<AbstractType> upperBounds() {
        return new LinkedHashSet<>(bounds.get(BoundKind.UPPER));
    }

    /**
     * Apply instantiations to all bounds and constraints of this variable.
     *
     * @return true if any of the bounds changed
     */
    public boolean applyInstantiationsToBounds() {
        // Incorporation worklist: a clean variable's bounds and constraints cannot have changed
        // since its last scan (no variable it depends on was instantiated in between), so applying
        // instantiations to either is a no-op. The skip also avoids this variable's
        // constraints.applyInstantiations() (called inside the body) by the same dirty flag.
        if (!dirty) {
            return false;
        }
        // Clear the flag before the scan: the scan may mark this variable dirty again, as for
        // E <: Enum<E>, and that mark must survive.
        dirty = false;
        return doApplyInstantiationsToBounds();
    }

    /**
     * The body of {@link #applyInstantiationsToBounds}, ignoring the worklist {@link #dirty} flag.
     * Also called directly by the self-correcting full rescan in {@link
     * org.checkerframework.framework.util.typeinference8.bound.BoundSet#incorporateToFixedPoint} --
     * which re-applies instantiations to every variable regardless of {@link #dirty}, catching and
     * applying any change the worklist wrongly skipped.
     *
     * @return whether any of the bounds changed
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    public boolean doApplyInstantiationsToBounds() {
        if (allBoundsProper) {
            // Every bound is a proper type, so applying instantiations to them is a no-op
            // (ProperType.applyInstantiations() is the identity) and the changed-gated
            // instantiation detection below cannot fire. Skip re-scanning the bounds of this
            // fully-resolved variable -- the dominant cost of the incorporation fixpoint on large
            // problems. Constraints are still applied, so charge for that: this fast path bypasses
            // the recordIncorporationWork call below, so without a charge here a bound set with a
            // large constraint set and many already-proper variables could apply those constraints
            // an unbounded number of times with no work ever counted against the budget.
            context.recordIncorporationWork(constraints.size());
            constraints.applyInstantiations();
            return false;
        }
        boolean changed = false;
        boolean nowAllProper = true;
        for (Set<AbstractType> boundList : bounds.values()) {
            // Charge this work against the inference problem's budget; throws
            // InferenceBudgetExceededError for a pathological (e.g. deeply nested generic)
            // invocation whose fixed-point incorporation would otherwise take many seconds.
            context.recordIncorporationWork(boundList.size());
            // Fast path: if every bound's applyInstantiations returns the same instance, no
            // rebuild is needed.  This is the common case at fixpoint convergence.
            boolean listChanged = false;
            for (AbstractType bound : boundList) {
                if (bound.applyInstantiations() != bound) {
                    listChanged = true;
                    break;
                }
            }
            if (!listChanged) {
                for (AbstractType bound : boundList) {
                    if (!bound.isProper()) {
                        nowAllProper = false;
                        break;
                    }
                }
                continue;
            }

            // Slow path: at least one bound changed instance; rebuild this bound list.
            LinkedHashSet<AbstractType> newBounds = new LinkedHashSet<>(boundList.size());
            for (AbstractType bound : boundList) {
                AbstractType newBound = bound.applyInstantiations();
                if (newBound != bound && !boundList.contains(newBound)) {
                    changed = true;
                }
                if (!newBound.isProper()) {
                    nowAllProper = false;
                }
                newBounds.add(newBound);
            }
            boundList.clear();
            boundList.addAll(newBounds);
        }
        allBoundsProper = nowAllProper;
        constraints.applyInstantiations();

        if (changed && instantiation == null) {
            for (AbstractType bound : bounds.get(BoundKind.EQUAL)) {
                if (bound.isProper()) {
                    setInstantiation(((ProperType) bound).boxType());
                }
            }
        }
        return changed;
    }

    /**
     * Sets the instantiation of this variable to {@code type}, an equal bound of this variable.
     *
     * <p>If the annotations of {@code type} are ignored, its primary qualifiers are placeholders.
     * For example, {@code alpha = @NonNull gamma} and {@code beta = @NonNull gamma} imply {@code
     * alpha = beta} for the Java types only; that bound has the top qualifier. Such a type does not
     * replace an instantiation whose annotations are not ignored, and its qualifiers are adjusted
     * to the other bounds of this variable.
     *
     * @param type a proper type that is an equal bound of this variable
     */
    private void setInstantiation(ProperType type) {
        if (type.ignoreAnnotations) {
            if (instantiation != null && !instantiation.ignoreAnnotations) {
                return;
            }
            type = adjustQualifiers(type);
        }
        instantiation = type;
        markDependentsDirty();
    }

    /**
     * Returns {@code type} with its primary qualifiers lowered to those of the upper bounds of this
     * variable, such as the declared bound of the type parameter, then raised to those of the lower
     * bounds, and then replaced by those that this variable must have; see {@link
     * #withEqualQualifiers}. This is the precedence that resolution gives the bounds, too.
     *
     * @param type a type whose annotations are ignored
     * @return {@code type} with qualifiers that satisfy the bounds of this variable as far as
     *     possible
     */
    private ProperType adjustQualifiers(ProperType type) {
        QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
        for (ProperType bound : findProperUpperBounds()) {
            if (!bound.ignoreAnnotations) {
                type =
                        Resolution.boundQualifiers(
                                qh,
                                type,
                                bound.getAnnotatedType().getEffectiveAnnotations(),
                                BoundKind.UPPER);
            }
        }
        for (ProperType bound : findProperLowerBounds()) {
            if (!bound.ignoreAnnotations) {
                type =
                        Resolution.boundQualifiers(
                                qh,
                                type,
                                bound.getAnnotatedType().getEffectiveAnnotations(),
                                BoundKind.LOWER);
            }
        }
        Set<AbstractQualifier> lowerQualifiers = qualifierBounds.get(BoundKind.LOWER);
        if (!lowerQualifiers.isEmpty()) {
            type =
                    Resolution.boundQualifiers(
                            qh,
                            type,
                            AbstractQualifier.lub(lowerQualifiers, context),
                            BoundKind.LOWER);
        }
        return withEqualQualifiers(type);
    }

    /**
     * Returns {@code type} with the qualifiers that this variable must have, such as
     * {@code @Nullable} for a bound {@code alpha = @Nullable beta} of this variable {@code alpha}.
     * The other bounds of this variable do not determine them: in {@code type}, the qualifiers that
     * come from a bound on such a {@code beta} are ignored.
     *
     * @param type the type to instantiate this variable to
     * @return {@code type} with the qualifier bounds of this variable for equality
     */
    public ProperType withEqualQualifiers(ProperType type) {
        Set<AbstractQualifier> equalBounds =
                new LinkedHashSet<>(qualifierBounds.get(BoundKind.EQUAL));
        // The instantiation of a polymorphic qualifier is not known yet.
        equalBounds.removeIf(q -> q instanceof QualifierVar);
        if (equalBounds.isEmpty()) {
            return type;
        }
        AnnotatedTypeMirror copy = type.getAnnotatedType().deepCopy();
        copy.replaceAnnotations(AbstractQualifier.lub(equalBounds, context));
        return (ProperType) type.create(copy, type.getJavaType(), type.ignoreAnnotations);
    }

    /**
     * Marks every variable that depends on this one (see {@link #dependents}) as {@link #dirty}, so
     * the incorporation worklist re-scans them now that this variable is instantiated.
     */
    private void markDependentsDirty() {
        for (Variable dependent : dependents) {
            dependent.getBounds().dirty = true;
        }
    }

    /**
     * Marks this variable {@link #dirty} so the next incorporation round re-scans it. Used by the
     * self-correcting full rescan in {@link
     * org.checkerframework.framework.util.typeinference8.bound.BoundSet#incorporateToFixedPoint} to
     * re-propagate after it has caught and applied a change the worklist wrongly skipped.
     */
    public void markDirty() {
        dirty = true;
    }

    /**
     * Recomputes from scratch whether every bound in {@link #bounds} is a proper type; used to
     * maintain {@link #allBoundsProper}.
     *
     * @return true if every bound is a proper type
     */
    private boolean computeAllBoundsProper() {
        for (Set<AbstractType> boundList : bounds.values()) {
            for (AbstractType bound : boundList) {
                if (!bound.isProper()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Return all variables mentioned in a bound against this variable.
     *
     * @return all variables mentioned in a bound against this variable
     */
    public Set<Variable> getVariablesMentionedInBounds() {
        Set<Variable> mentioned = new LinkedHashSet<>();
        for (Set<AbstractType> boundList : bounds.values()) {
            for (AbstractType bound : boundList) {
                mentioned.addAll(bound.getInferenceVariables());
            }
        }
        return mentioned;
    }

    /**
     * Returns the instantiation of this variable.
     *
     * @return the instantiation of this variable
     */
    public ProperType getInstantiation() {
        return instantiation;
    }

    /**
     * Returns true if this has an instantiation.
     *
     * @return true if this has an instantiation
     */
    public boolean hasInstantiation() {
        return instantiation != null;
    }

    /**
     * Returns true if any bound mentions a primitive wrapper type.
     *
     * @return true if any bound mentions a primitive wrapper type
     */
    public boolean hasPrimitiveWrapperBound() {
        for (Set<AbstractType> boundList : bounds.values()) {
            for (AbstractType bound : boundList) {
                if (bound.isProper() && TypesUtils.isBoxedPrimitive(bound.getJavaType())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns true if any lower or equal bound is a parameterized type with at least one wildcard
     * as a type argument.
     *
     * @return true if any lower or equal bound is a parameterized type with at least one wildcard
     *     for a type argument
     */
    public boolean hasWildcardParameterizedLowerOrEqualBound() {
        for (AbstractType type : bounds.get(BoundKind.EQUAL)) {
            if (!type.isUseOfVariable() && type.isWildcardParameterizedType()) {
                return true;
            }
        }
        for (AbstractType type : bounds.get(BoundKind.LOWER)) {
            if (!type.isUseOfVariable() && type.isWildcardParameterizedType()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Does this bound set contain two bounds of the forms {@code S1 <: var} and {@code S2 <: var},
     * where S1 and S2 have supertypes that are two different parameterizations of the same generic
     * class or interface?
     *
     * @return true if this bound set contain two bounds of the forms {@code S1 <: var} and {@code
     *     S2 <: var}, where S1 and S2 have supertypes that are two different parameterizations of
     *     the same generic class or interface
     */
    public boolean hasLowerBoundDifferentParam() {
        List<AbstractType> parameteredTypes = new ArrayList<>();
        for (AbstractType type : bounds.get(BoundKind.LOWER)) {
            if (type.isProper() && type.isParameterizedType()) {
                parameteredTypes.add(type);
            }
        }
        for (int i = 0; i < parameteredTypes.size(); i++) {
            AbstractType s1 = parameteredTypes.get(i);
            for (int j = i + 1; j < parameteredTypes.size(); j++) {
                AbstractType s2 = parameteredTypes.get(j);
                Pair<AbstractType, AbstractType> supers =
                        context.inferenceTypeFactory.getParameterizedSupers(s1, s2);
                if (supers == null) {
                    continue;
                }
                List<AbstractType> s1TypeArgs = supers.first.getTypeArguments();
                List<AbstractType> s2TypeArgs = supers.second.getTypeArguments();
                if (!s1TypeArgs.equals(s2TypeArgs)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Returns true if there exists an equal or lower bound against a type, S, such that S is not a
     * subtype of {@code G<...>}, but S is a subtype of the raw type {@code |G<...>|}, where {@code
     * G} a generic class or interface for which the parameter of this method, {@code t}, is a
     * parameterization.
     *
     * @param t a parameterization of a generic class or interface, {@code G}
     * @return true if there exists an equal or lower bound against a type, S, such that S is not a
     *     subtype of {@code G<...>}, but S is a subtype of the raw type {@code |G<...>|}, where
     *     {@code G} a generic class or interface for which the parameter of this method, {@code t},
     *     is a parameterization
     */
    public boolean hasRawTypeLowerOrEqualBound(AbstractType t) {
        for (AbstractType type : bounds.get(BoundKind.LOWER)) {
            if (type.isUseOfVariable()) {
                continue;
            }
            AbstractType superTypeOfS = type.asSuper(t.getJavaType());
            if (superTypeOfS != null && superTypeOfS.isRaw()) {
                return true;
            }
        }

        for (AbstractType type : bounds.get(BoundKind.EQUAL)) {
            if (type.isUseOfVariable()) {
                continue;
            }
            AbstractType superTypeOfS = type.asSuper(t.getJavaType());
            if (superTypeOfS != null && superTypeOfS.isRaw()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the constraints generated when incorporating a capture bound. See JLS 18.3.2.
     *
     * <p>Unlike JLS 18.3.2, an equal or lower bound that is a captured type variable does not make
     * the bound false, and an upper bound that is a captured type variable implies a constraint
     * only for a wildcard {@code ? extends U}, where {@code U} is an inference variable and the
     * type parameter is bounded by {@code Object}; see {@link
     * #isCapturedTypeVariable(AbstractType)}.
     *
     * @param Ai the captured type argument
     * @param Bi the bound of the type variable
     * @return constraints generated when incorporating a capture bound
     */
    public ConstraintSet getWildcardConstraints(AbstractType Ai, AbstractType Bi) {
        // EQUAL-bound check first: if any EQUAL bound is an inference type or a proper type other
        // than a captured type variable, the bound is false and we return null without doing any
        // work.
        for (AbstractType bound : bounds.get(VariableBounds.BoundKind.EQUAL)) {
            if (isCapturedTypeVariable(bound)) {
                continue;
            }
            if (bound.isProper() || bound.isInferenceType()) {
                // var = R implies the bound false
                return null;
            }
        }

        ConstraintSet constraintSet = new ConstraintSet();
        String source = "Constraint from wildcard bound.";

        // Only concerned with bounds against proper types or inference types.
        List<AbstractType> upperBoundsNonVar = new ArrayList<>();
        List<AbstractType> upperBoundsCaptured = new ArrayList<>();
        for (AbstractType bound : bounds.get(VariableBounds.BoundKind.UPPER)) {
            if (isCapturedTypeVariable(bound)) {
                upperBoundsCaptured.add(bound);
                continue;
            }
            if (bound.isProper() || bound.isInferenceType()) {
                upperBoundsNonVar.add(bound);
            }
        }
        List<AbstractType> lowerBoundsNonVar = new ArrayList<>();
        for (AbstractType bound : bounds.get(VariableBounds.BoundKind.LOWER)) {
            if (isCapturedTypeVariable(bound)) {
                continue;
            }
            if (bound.isProper() || bound.isInferenceType()) {
                lowerBoundsNonVar.add(bound);
            }
        }

        if (Ai.isUnboundWildcard()) {
            // R <: var implies the bound false
            if (!lowerBoundsNonVar.isEmpty()) {
                return null;
            }
            // var <: R implies the constraint formula <Bi theta <: R>
        } else if (Ai.isUpperBoundedWildcard()) {
            // R <: var implies the bound false
            if (!lowerBoundsNonVar.isEmpty()) {
                return null;
            }
            AbstractType T = Ai.getWildcardUpperBound();
            if (Bi.isObject()) {
                // If Bi is Object, then var <: R implies the constraint formula <T <: R>
                for (AbstractType r : upperBoundsNonVar) {
                    constraintSet.add(new Typing(source, T, r, TypeConstraint.Kind.SUBTYPE));
                }
                if (T.isUseOfVariable()) {
                    // A captured type variable upper bound instantiates the variable in the
                    // wildcard bound, as for `? extends U`.
                    for (AbstractType r : upperBoundsCaptured) {
                        constraintSet.add(new Typing(source, T, r, TypeConstraint.Kind.SUBTYPE));
                    }
                }
            } else if (T.isObject()) {
                // If T is Object, then var <: R implies the constraint formula <Bi theta <: R>
                for (AbstractType r : upperBoundsNonVar) {
                    constraintSet.add(new Typing(source, Bi, r, TypeConstraint.Kind.SUBTYPE));
                }
            }
            // else no constraint
        } else {
            // Super bounded wildcard
            // var <: R implies the constraint formula <Bi theta <: R>
            for (AbstractType r : upperBoundsNonVar) {
                constraintSet.add(new Typing(source, Bi, r, TypeConstraint.Kind.SUBTYPE));
            }

            // R <: var implies the constraint formula <R <: T>
            AbstractType T = Ai.getWildcardLowerBound();
            for (AbstractType r : lowerBoundsNonVar) {
                constraintSet.add(new Typing(source, r, T, TypeConstraint.Kind.SUBTYPE));
            }
        }
        return constraintSet;
    }

    /**
     * Returns true if {@code bound} is a captured type variable, which {@link
     * #getWildcardConstraints} does not treat as a proper type that makes the bound false, and that
     * as an upper bound implies a constraint only for an inference variable wildcard bound.
     *
     * <p>An invocation in the body of a lambda expression is inferred on its own, against a target
     * type that comes from the inference of the enclosing invocation. That inference included this
     * invocation and resolved the capture variable of its return type to a fresh captured type
     * variable, which is then an equal, lower, or upper bound of the capture variable. This method
     * does not check that the captured type variable comes from this invocation. An equal bound
     * with another captured type variable, or such a lower bound for a wildcard that is not
     * lower-bounded, would make javac reject the code. Skipping such an upper bound for a wildcard
     * whose bound is not an inference variable, or such a lower bound for a wildcard {@code ? super
     * T}, drops a subtype constraint whose Java types javac has checked.
     *
     * @param bound a bound of this capture variable
     * @return true if {@code bound} is a captured type variable
     */
    private static boolean isCapturedTypeVariable(AbstractType bound) {
        return bound.isProper() && TypesUtils.isCapturedTypeVariable(bound.getJavaType());
    }
}
