package org.checkerframework.framework.util.typeinference8.util;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.typeinference8.bound.BoundSet;
import org.checkerframework.framework.util.typeinference8.types.AbstractQualifier;
import org.checkerframework.framework.util.typeinference8.types.AbstractType;
import org.checkerframework.framework.util.typeinference8.types.CaptureVariable;
import org.checkerframework.framework.util.typeinference8.types.Dependencies;
import org.checkerframework.framework.util.typeinference8.types.InferenceFactory;
import org.checkerframework.framework.util.typeinference8.types.ProperType;
import org.checkerframework.framework.util.typeinference8.types.QualifierVar;
import org.checkerframework.framework.util.typeinference8.types.UseOfVariable;
import org.checkerframework.framework.util.typeinference8.types.Variable;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds;
import org.checkerframework.framework.util.typeinference8.types.VariableBounds.BoundKind;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Types;

/**
 * Resolution finds an instantiation for each variable in a given set of variables. It does this
 * using all the bounds on a variable. Because a bound on a variable by be another unresolved
 * variable, the order in which the variables must be computed before resolution. If the set of
 * variables contains any captured variables, then a different resolution algorthim is used. If a
 * set of variables does not contain a captured variable, but the resolution fails, then the
 * resolution algorithm for captured variables is used.
 *
 * <p>Resolution is discussed in <a
 * href="https://docs.oracle.com/javase/specs/jls/se11/html/jls-18.html#jls-18.4">JLS Section
 * 18.4</a>.
 *
 * <p>Entry point is two static methods, {@link #resolveSmallestSet(Set, BoundSet)} and {@link
 * #resolve(Variable, BoundSet, Java8InferenceContext)}, which create {@link Resolution} objects
 * that actually preform the resolution.
 */
public class Resolution {

    /**
     * Instantiates a set of variables, {@code as}.
     *
     * @param as the set of variables to resolve
     * @param boundSet the bound set that includes {@code as}
     * @param context Java8InferenceContext
     * @return bound set where {@code as} have instantiations
     */
    public static BoundSet resolve(
            Collection<Variable> as, BoundSet boundSet, Java8InferenceContext context) {

        // Remove any variables that already have instantiations
        Set<Variable> resolvedVars = boundSet.getInstantiatedVariables();
        as.removeAll(resolvedVars);
        if (as.isEmpty()) {
            return boundSet;
        }
        // Calculate the dependencies between variables. (A variable depends on another if it is
        // included in one of its bounds.)
        Dependencies dependencies = boundSet.getDependencies();
        LinkedHashSet<Variable> unresolvedVars = new LinkedHashSet<>(as);
        for (Variable var : as) {
            unresolvedVars.addAll(dependencies.dependsOn(var));
        }

        // Remove any variables that already have instantiations
        unresolvedVars.removeAll(resolvedVars);
        if (unresolvedVars.isEmpty()) {
            return boundSet;
        }

        // Resolve the variables
        Resolution resolution = new Resolution(context, dependencies);
        boundSet = resolution.resolve(boundSet, unresolvedVars);
        assert !boundSet.containsFalse();
        return boundSet;
    }

    /**
     * Instantiates the variable {@code a}.
     *
     * @param a the variable to resolve
     * @param boundSet the bound set that includes {@code a}
     * @param context Java8InferenceContext
     * @return bound set where {@code a} is instantiated
     */
    public static BoundSet resolve(Variable a, BoundSet boundSet, Java8InferenceContext context) {
        if (a.getBounds().hasInstantiation()) {
            return boundSet;
        }
        Dependencies dependencies = boundSet.getDependencies();

        LinkedHashSet<Variable> unresolvedVars = new LinkedHashSet<>();
        unresolvedVars.add(a);
        Resolution resolution = new Resolution(context, dependencies);
        boundSet = resolution.resolveSmallestSet(unresolvedVars, boundSet);
        assert !boundSet.containsFalse();
        return boundSet;
    }

    /** The context. */
    private final Java8InferenceContext context;

    /** The set of dependencies between the variables. */
    private final Dependencies dependencies;

    /**
     * Creates a resolution.
     *
     * @param context the context
     * @param dependencies the dependencies
     */
    private Resolution(Java8InferenceContext context, Dependencies dependencies) {
        this.context = context;
        this.dependencies = dependencies;
    }

    /**
     * Resolve all the variables in {@code unresolvedVars}.
     *
     * @param boundSet current bound set
     * @param unresolvedVars a set of unresolved variables that includes all dependencies
     * @return the bounds set with the resolved bounds
     */
    private BoundSet resolve(BoundSet boundSet, Set<Variable> unresolvedVars) {
        Set<Variable> resolvedSet = boundSet.getInstantiatedVariables();
        boolean resolveIndependentTogether = true;

        while (!unresolvedVars.isEmpty()) {
            assert !boundSet.containsFalse();

            Set<Variable> smallestDependencySet =
                    getSmallestDependencySet(resolvedSet, unresolvedVars);

            // Resolve the variables that depend on no other unresolved variable in one attempt.
            // Resolving them one at a time gives the same instantiations, but saves the bounds of
            // every variable and incorporates into every bound once per variable, which is
            // quadratic for an invocation with many poly expression arguments.
            if (resolveIndependentTogether && smallestDependencySet.size() == 1) {
                Set<Variable> independent = getIndependentVariables(resolvedSet, unresolvedVars);
                if (independent.size() > 1 && !boundSet.containsCapture(independent)) {
                    BoundSet copy = new BoundSet(boundSet);
                    // Save the current bounds in case the attempt at resolution fails.
                    copy.saveBounds();
                    context.recordIncorporationWork(independent.size());
                    BoundSet resolved = tryResolveWithoutCapture(independent, boundSet);
                    if (resolved != null) {
                        boundSet = resolved;
                        resolvedSet = boundSet.getInstantiatedVariables();
                        unresolvedVars.removeAll(resolvedSet);
                        continue;
                    }
                    // Undo the attempt and resolve the variables one smallest set at a time, so
                    // that only the variable that fails is resolved with capture.
                    boundSet = copy;
                    boundSet.restore();
                    resolveIndependentTogether = false;
                }
            }

            // Resolve the smallest unresolved dependency set.
            boundSet = resolveSmallestSet(smallestDependencySet, boundSet);

            resolvedSet = boundSet.getInstantiatedVariables();
            unresolvedVars.removeAll(resolvedSet);
        }
        return boundSet;
    }

    /**
     * Returns the unresolved variables that depend on no other unresolved variable, in the order of
     * {@code unresolvedVars}. Each of them is on its own a smallest set of unresolved dependencies,
     * so they can be resolved in any order, or all at once.
     *
     * @param resolvedSet variables that have been resolved
     * @param unresolvedVars variables that have not been resolved
     * @return the unresolved variables that depend on no other unresolved variable
     */
    private Set<Variable> getIndependentVariables(
            Set<Variable> resolvedSet, Set<Variable> unresolvedVars) {
        Set<Variable> independent = new LinkedHashSet<>();
        for (Variable alpha : unresolvedVars) {
            if (alpha.isCaptureVariable()) {
                continue;
            }
            boolean isIndependent = true;
            for (Variable beta : dependencies.dependsOn(alpha)) {
                if (beta != alpha && !resolvedSet.contains(beta)) {
                    isIndependent = false;
                    break;
                }
            }
            if (isIndependent) {
                independent.add(alpha);
            }
        }
        return independent;
    }

    /**
     * Returns the smallest set of unresolved variables that includes any variable on which a
     * variable in the set depends.
     *
     * @param resolvedSet variables that have been resolved, as a Set for fast contains
     * @param unresolvedVars variables that have not been resolved
     * @return the smallest set of unresolved variable
     */
    private Set<Variable> getSmallestDependencySet(
            Set<Variable> resolvedSet, Set<Variable> unresolvedVars) {
        Set<Variable> smallestDependencySet = null;
        // This loop is looking for the smallest set of dependencies that have not been resolved.
        for (Variable alpha : unresolvedVars) {
            Set<Variable> alphasDependencySet = dependencies.get(alpha);
            alphasDependencySet.removeAll(resolvedSet);

            if (smallestDependencySet == null
                    || alphasDependencySet.size() < smallestDependencySet.size()) {
                smallestDependencySet = alphasDependencySet;
            }

            if (smallestDependencySet.size() == 1) {
                // If the size is 1, then alpha has the smallest possible set of unresolved
                // dependencies.
                // (A variable is always dependent on itself.) So, stop looking for smaller ones.
                break;
            }
        }
        return smallestDependencySet;
    }

    /**
     * Resolves {@code as}
     *
     * @param as the smallest set of unresolved variables that includes all any variable on which a
     *     variable in the set depends
     * @param boundSet current bounds set
     * @return current bound set
     */
    private BoundSet resolveSmallestSet(Set<Variable> as, BoundSet boundSet) {
        assert !boundSet.containsFalse();
        // Charge this attempt against the inference problem's budget. resolveSmallestSet is JLS
        // 18.4 resolution, a distinct phase from the bound-incorporation fixed point (JLS 18.3)
        // that recordIncorporationWork's other call site
        // (VariableBounds#doApplyInstantiationsToBounds)
        // tracks; resolution has its own cost (the BoundSet copy/save/restore below, plus
        // resolveWithoutCapture/resolveWithCapture) that is not otherwise charged, so a bound set
        // with many mutually dependent variables (e.g. deeply mutually F-bounded type parameters)
        // could otherwise resolve the same, or a growing, smallest-dependency set repeatedly with
        // no work ever counted against the budget.
        context.recordIncorporationWork(as.size());

        if (boundSet.containsCapture(as)) {
            BoundSet copy = new BoundSet(boundSet);
            // Save the current bounds in case the first attempt at resolution fails.
            copy.saveBounds();
            BoundSet resolvedBounds = tryResolveWithoutCapture(as, boundSet);
            if (resolvedBounds == null) {
                boundSet = copy;
                boundSet.restore();
                return resolveWithCapture(as, boundSet, context);
            }
            as.removeAll(boundSet.getInstantiatedVariables());
            // Then resolve the capture variables
            return resolveWithCapture(as, resolvedBounds, context);
        } else {
            BoundSet copy = new BoundSet(boundSet);
            // Save the current bounds in case the first attempt at resolution fails.
            copy.saveBounds();
            BoundSet resolvedBounds = tryResolveWithoutCapture(as, boundSet);
            if (resolvedBounds != null) {
                return resolvedBounds;
            }
            boundSet = copy;
            // If resolveWithoutCapture fails, then undo all resolved variables from the failed
            // attempt.
            boundSet.restore();
            return resolveWithCapture(as, boundSet, context);
        }
    }

    /**
     * Resolves {@code as} without capture, as {@link #resolveWithoutCapture(Set, BoundSet)} does.
     * If that fails, the bounds of the variables are left in an intermediate state, and the caller
     * must restore the bounds it saved before the attempt.
     *
     * @param as variables to resolve
     * @param boundSet the bound set to use
     * @return the resolved bound set, or null if resolution without capture failed
     */
    private @Nullable BoundSet tryResolveWithoutCapture(Set<Variable> as, BoundSet boundSet) {
        try {
            BoundSet resolvedBounds = resolveWithoutCapture(as, boundSet);
            if (!resolvedBounds.containsFalse()) {
                return resolvedBounds;
            }
        } catch (FalseBoundException ex) {
            // Resolution without capture failed.
        }
        return null;
    }

    /**
     * Apply the instantiated variables to the bounds of the variables in {@code variables}. This
     * may result in an instantiation being found of a variable in {@code variables}. All
     * instantiated variables are removed from {@code variables}.
     *
     * @param variables a list of variables; side-effected by this method
     */
    private static void applyAndRemoveInstantiations(List<Variable> variables) {
        boolean changed;
        do {
            changed = false;
            for (Variable v : variables) {
                if (v.getBounds().hasInstantiation()) {
                    continue;
                }
                v.getBounds().applyInstantiationsToBounds();
                if (v.getBounds().hasInstantiation()) {
                    // If v now has an instantiation, then loop through all the variables again to
                    // apply it to all the bounds of the other variables.
                    changed = true;
                }
            }
        } while (changed);
        variables.removeIf(v -> v.getBounds().hasInstantiation());
    }

    /**
     * Resolves all variables in {@code as} by instantiating each to the greatest lower bound of its
     * proper upper bounds. This may fail and resolveWithCapture will need to be used instead.
     *
     * <p>Resolves all non-captured variables in {@code as} by:
     *
     * <ul>
     *   <li>Resolving all variables with proper lower bounds by instantiating them to the least
     *       upper bound of their proper lower bounds. The instantiations are applies to the bounds
     *       of all variables in {@code as}. Then this step is repeated until no new instantiations
     *       are found.
     *   <li>Resolving all remaining variables using the greatest lower bound of their proper upper
     *       bounds.
     * </ul>
     *
     * Then all bounds are reduced and incorporated into {@code boundSet}.
     *
     * <p>Any of these steps may fail in which case the resulting bound set will contain false and
     * {@link #resolveWithCapture(Set, BoundSet, Java8InferenceContext)} should be used instead.
     *
     * @param as variables to resolve
     * @param boundSet the bound set to use
     * @return the resolved bound st
     */
    private BoundSet resolveWithoutCapture(Set<Variable> as, BoundSet boundSet) {
        BoundSet resolvedBoundSet = new BoundSet(context);
        List<Variable> varsToResolve = new ArrayList<>(as);
        varsToResolve.removeIf(Variable::isCaptureVariable);
        applyAndRemoveInstantiations(varsToResolve);

        // Resolve variables with proper lower bounds first.
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Variable ai : varsToResolve) {
                Set<ProperType> lowerBounds = ai.getBounds().findProperLowerBounds();
                if (!lowerBounds.isEmpty()) {
                    resolveWithLowerBounds(ai, lowerBounds);
                    changed = true;
                }
            }
            applyAndRemoveInstantiations(varsToResolve);
        }

        // Resolve with upper bounds.
        for (Variable ai : varsToResolve) {
            Set<ProperType> upperBounds = ai.getBounds().findProperUpperBounds();
            if (!upperBounds.isEmpty()) {
                // Object is always an upper bound so this branch is always executed.
                resolveWithUpperBounds(ai, upperBounds);
            }
        }
        applyAndRemoveInstantiations(varsToResolve);

        if (!varsToResolve.isEmpty()) {
            resolvedBoundSet.addFalse();
        }
        boundSet.incorporateToFixedPoint(resolvedBoundSet);
        return boundSet;
    }

    /**
     * Resolves {@code ai} by instantiating it to the greatest lower bound of its proper upper
     * bounds.
     *
     * @param ai a variable to resolve
     * @param upperBounds {@code ai}'s set of proper upper bounds
     */
    private void resolveWithUpperBounds(Variable ai, Set<ProperType> upperBounds) {
        ProperType ti = null;
        // JLS 18.4: if ai appears in a throws bound and each proper upper bound is a supertype of
        // RuntimeException, then ti is RuntimeException.
        boolean useRuntimeEx = ai.getBounds().hasThrowsBound();
        for (ProperType liProperType : upperBounds) {
            TypeMirror li = liProperType.getJavaType();
            if (useRuntimeEx && !context.env.getTypeUtils().isSubtype(context.runtimeEx, li)) {
                useRuntimeEx = false;
            }
            if (ti == null) {
                ti = liProperType;
            } else {
                ti = (ProperType) context.inferenceTypeFactory.glb(ti, liProperType);
            }
        }
        if (useRuntimeEx) {
            ti = context.inferenceTypeFactory.getRuntimeException();
        }
        ai.getBounds().addBound(null, BoundKind.EQUAL, withEqualQualifiers(ai, ti));
    }

    /**
     * Resolve {@code ai} by instantiating it to the least upper bound of its proper lower bounds.
     *
     * @param ai a variable to resolve
     * @param lowerBounds {@code ai}'s set of proper lower bounds
     */
    private void resolveWithLowerBounds(Variable ai, Set<ProperType> lowerBounds) {
        ProperType lubProperType =
                context.inferenceTypeFactory.lub(
                        lowerBounds, largestLowerBoundWithinUpperBounds(ai, lowerBounds));
        Set<AbstractQualifier> qualifierLowerBounds =
                ai.getBounds().qualifierBounds.get(BoundKind.LOWER);
        if (!qualifierLowerBounds.isEmpty()) {
            QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
            Set<AnnotationMirror> lubAnnos = AbstractQualifier.lub(qualifierLowerBounds, context);
            lubProperType = boundQualifiers(qh, lubProperType, lubAnnos, BoundKind.LOWER);
        }
        ai.getBounds().addBound(null, BoundKind.EQUAL, withEqualQualifiers(ai, lubProperType));
    }

    /**
     * Returns {@code type} with the qualifiers that {@code ai} must have, such as {@code @Nullable}
     * for a bound {@code ai = @Nullable beta}. The other bounds of {@code ai} do not determine
     * them: in {@code type}, the qualifiers that come from a bound on such a {@code beta} are
     * ignored.
     *
     * @param ai a variable to resolve
     * @param type the type to instantiate {@code ai} to
     * @return {@code type} with the qualifier bounds of {@code ai} for equality
     */
    private ProperType withEqualQualifiers(Variable ai, ProperType type) {
        Set<AbstractQualifier> equalBounds =
                new LinkedHashSet<>(ai.getBounds().qualifierBounds.get(BoundKind.EQUAL));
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
     * Returns the Java type of the proper lower bound of {@code ai} that is a supertype of all the
     * others, if javac's least upper bound of the lower bounds is not a subtype of a proper upper
     * bound of {@code ai} and that lower bound is a subtype of all of them; otherwise, returns
     * null. For example, for the capture {@code CAP} of {@code ? super Integer}, javac's least
     * upper bound of {@code CAP} and {@code Integer} is {@code Object}, which is not a subtype of
     * an upper bound {@code CAP}, but {@code CAP} is an upper bound of both, as javac infers for
     * {@code unary(cs::id, 1)} with {@code <A> A unary(UnaryOperator<A> f, A a)} and a {@code
     * Cell<? super Integer> cs}.
     *
     * @param ai a variable to resolve
     * @param lowerBounds {@code ai}'s set of proper lower bounds
     * @return the largest of {@code lowerBounds} if it, but not javac's least upper bound, is
     *     within the proper upper bounds of {@code ai}; otherwise null
     */
    private @Nullable TypeMirror largestLowerBoundWithinUpperBounds(
            Variable ai, Set<ProperType> lowerBounds) {
        if (lowerBounds.size() < 2) {
            return null;
        }
        Types types = context.env.getTypeUtils();
        // A candidate for the largest lower bound: a later lower bound can be a supertype of
        // earlier ones that are not comparable, as CAP of Integer and Double, so check all of them
        // against the candidate afterwards.
        Iterator<ProperType> iter = lowerBounds.iterator();
        TypeMirror largest = iter.next().getJavaType();
        while (iter.hasNext()) {
            TypeMirror tm = iter.next().getJavaType();
            if (types.isSubtype(largest, tm)) {
                largest = tm;
            }
        }
        for (ProperType lowerBound : lowerBounds) {
            if (!types.isSubtype(lowerBound.getJavaType(), largest)) {
                return null;
            }
        }
        TypeMirror lub = null;
        for (ProperType lowerBound : lowerBounds) {
            TypeMirror tm = lowerBound.getJavaType();
            lub = lub == null ? tm : InferenceFactory.lub(context.env, lub, tm);
        }
        boolean lubWithin = true;
        for (ProperType upperBound : ai.getBounds().findProperUpperBounds()) {
            TypeMirror upper = upperBound.getJavaType();
            if (!types.isSubtype(largest, upper)) {
                return null;
            }
            lubWithin &= types.isSubtype(lub, upper);
        }
        return lubWithin ? null : largest;
    }

    /**
     * Returns the greatest lower bound of {@code upperBounds}, the upper bounds of an inference
     * variable (JLS 18.4: glb(U1 θ, ..., Uk θ)), or null if there are none.
     *
     * <p>The bounds that are another inference variable are added last. If one of them has no glb
     * with the bounds so far, because both are classes (such as {@code Number} and {@code
     * Enum<E>}), javac's glb is an error type that cannot be used as a bound, so that bound is
     * skipped: the bounds of the fresh type variable of the other inference variable still hold it.
     * javac's glb is also an error type if the bounds so far are a captured type variable with a
     * lower bound, such as the capture of {@code ? super Integer}, and the other inference variable
     * is bounded by it: javac compares a type with the lower bound of such a captured type
     * variable. The other inference variable is a subtype of the bounds so far, so it is their glb.
     *
     * <p>A bound that is or mentions an inference variable that is not in {@code as} is skipped,
     * too: θ does not substitute it, so the bound of the fresh type variable would contain the type
     * parameter that the inference variable stands for. Only a capture variable has such a bound,
     * because it does not depend on the variables in its bounds; they depend on it (JLS 18.4). Any
     * other variable is resolved after or together with the variables in its bounds.
     *
     * @param upperBounds the upper bounds of an inference variable
     * @param as the variables that are resolved together with that inference variable
     * @param context the context
     * @return the greatest lower bound of {@code upperBounds}, or null if there are none
     */
    private static @Nullable AbstractType glbOfUpperBounds(
            Set<AbstractType> upperBounds, Set<Variable> as, Java8InferenceContext context) {
        Set<AbstractType> notVariables = new LinkedHashSet<>();
        List<AbstractType> variables = new ArrayList<>();
        for (AbstractType bound : upperBounds) {
            if (!bound.isUseOfVariable()) {
                if (as.containsAll(bound.getInferenceVariables())) {
                    notVariables.add(bound);
                }
            } else if (as.contains(((UseOfVariable) bound).getVariable())) {
                variables.add(bound);
            }
        }
        AbstractType glb = context.inferenceTypeFactory.glb(notVariables);
        for (AbstractType variable : variables) {
            if (glb == null) {
                glb = variable;
            } else if (TypesUtils.greatestLowerBound(
                                    glb.getJavaType(), variable.getJavaType(), context.env)
                            .getKind()
                    != TypeKind.ERROR) {
                glb = context.inferenceTypeFactory.glb(glb, variable);
            } else if (isCapturedTypeVariableWithLowerBound(glb.getJavaType())
                    && hasUpperBound(
                            ((UseOfVariable) variable).getVariable(),
                            glb,
                            as,
                            context,
                            new HashSet<>())) {
                glb = variable;
            }
        }
        return glb;
    }

    /**
     * Returns the upper bounds of {@code ai}, with the upper bound of the wildcard that it captures
     * if it is a capture variable: the fresh type variable of a capture variable has the upper
     * bound of the wildcard that it captures, as a captured type variable does (JLS 5.1.10).
     *
     * @param ai a variable
     * @param as the variables that are resolved together with {@code ai}
     * @return the upper bounds of {@code ai}
     */
    private static Set<AbstractType> upperBoundsWithWildcard(Variable ai, Set<Variable> as) {
        Set<AbstractType> upperBounds = ai.getBounds().upperBounds();
        AbstractType wildcard =
                ai.isCaptureVariable() ? ((CaptureVariable) ai).getCapturedWildcard() : null;
        if (wildcard != null && wildcard.isUpperBoundedWildcard()) {
            AbstractType wildcardBound = wildcard.getWildcardUpperBound().applyInstantiations();
            if (as.containsAll(wildcardBound.getInferenceVariables())) {
                upperBounds.add(wildcardBound);
            }
        }
        return upperBounds;
    }

    /**
     * Returns the proper lower bounds of {@code ai}, with the lower bound of the wildcard that it
     * captures if it is a capture variable and that bound is a proper type once the instantiations
     * are applied: the fresh type variable of a capture variable has the lower bound of the
     * wildcard that it captures, as a captured type variable does (JLS 5.1.10).
     *
     * <p>A lower bound that contains a captured type variable is omitted. The type variable can be
     * a fresh one from the resolution of an F-bounded type parameter, which differs from the one in
     * the type of the invocation, so the two types would not be recognized as equal.
     *
     * @param ai a variable
     * @return the proper lower bounds of {@code ai}
     */
    private static Set<ProperType> lowerBoundsWithWildcard(Variable ai) {
        Set<ProperType> lowerBounds = ai.getBounds().findProperLowerBounds();
        AbstractType wildcard =
                ai.isCaptureVariable() ? ((CaptureVariable) ai).getCapturedWildcard() : null;
        if (wildcard != null && wildcard.isLowerBoundedWildcard()) {
            AbstractType wildcardBound = wildcard.getWildcardLowerBound().applyInstantiations();
            if (wildcardBound.isProper()
                    && !wildcardBound.getAnnotatedType().containsCapturedTypes()) {
                lowerBounds.add((ProperType) wildcardBound);
            }
        }
        return lowerBounds;
    }

    /**
     * Returns true if {@code type} is a captured type variable with a lower bound, such as the
     * capture of {@code ? super Integer}.
     *
     * @param type a type
     * @return true if {@code type} is a captured type variable with a lower bound
     */
    private static boolean isCapturedTypeVariableWithLowerBound(TypeMirror type) {
        return TypesUtils.isCapturedTypeVariable(type)
                && ((TypeVariable) type).getLowerBound().getKind() != TypeKind.NULL;
    }

    /**
     * Returns true if the Java type of {@code bound} is the Java type of one of the proper upper
     * bounds of {@code variable}, directly or through the upper bounds of variables in {@code as}.
     *
     * @param variable a variable
     * @param bound a type
     * @param as the variables that are resolved together with {@code variable}
     * @param context the context
     * @param visited the variables whose upper bounds were looked at already
     * @return true if the Java type of {@code bound} is that of an upper bound of {@code variable}
     */
    private static boolean hasUpperBound(
            Variable variable,
            AbstractType bound,
            Set<Variable> as,
            Java8InferenceContext context,
            Set<Variable> visited) {
        if (!bound.isProper() || !visited.add(variable)) {
            return false;
        }
        for (AbstractType upperBound : upperBoundsWithWildcard(variable, as)) {
            if (upperBound.isProper()) {
                if (context.modelTypes.isSameType(upperBound.getJavaType(), bound.getJavaType())) {
                    return true;
                }
            } else if (upperBound.isUseOfVariable()) {
                Variable boundVariable = ((UseOfVariable) upperBound).getVariable();
                if (as.contains(boundVariable)
                        && hasUpperBound(boundVariable, bound, as, context, visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Instantiates the variables in {@code as} by creating fresh type variables using the bounds of
     * the variables.
     *
     * <p>Two kinds of variables do not get a fresh type variable: a capture variable whose type
     * argument is not a wildcard, which is equal to that type argument, and a variable for which no
     * bound requires a fresh type variable. The latter are resolved after the other variables.
     *
     * @param as a set of variables to resolve
     * @param boundSet the bounds set to use
     * @param context the contest
     * @return the resolved bound set
     */
    private static BoundSet resolveWithCapture(
            Set<Variable> as, BoundSet boundSet, Java8InferenceContext context) {
        assert !boundSet.containsFalse();
        boundSet.removeCaptures(as);
        BoundSet resolvedBoundSet = new BoundSet(context);
        List<Variable> asList = new ArrayList<>();
        List<TypeVariable> typeVar = new ArrayList<>();
        List<AbstractType> typeArg = new ArrayList<>();

        // The variables that get a fresh type variable.
        Set<Variable> candidates = new LinkedHashSet<>();
        // The variables that an upper bound of a fresh type variable can mention, because they are
        // replaced by their instantiation or fresh type variable.
        Set<Variable> substituted = new LinkedHashSet<>(as);
        for (Variable ai : as) {
            if (ai.isCaptureVariable() && ((CaptureVariable) ai).getCapturedWildcard() == null) {
                // ai is on the left-hand side of a capture bound, but its type argument Ai is not
                // a wildcard, so ai = Ai.  It is instantiated once the variables in Ai are; a
                // fresh type variable of its own would contradict that bound.
                substituted.remove(ai);
                continue;
            }
            ai.getBounds().applyInstantiationsToBounds();
            if (ai.getBounds().hasInstantiation()) {
                // If ai is equal to a variable that was resolved previously,
                // ai would now have an instantiation.
                continue;
            }
            candidates.add(ai);
        }
        // The variables that are not capture variables and have no upper bound that mentions a
        // variable in as, unless a type argument of an upper bound of another variable mentions
        // them.  Nothing requires a fresh type variable for them: they are resolved, as in the
        // first attempt, after the other variables have their fresh type variables, which are
        // then proper lower bounds.  A fresh type variable for such a variable would have no
        // lower bound.
        Set<Variable> deferred = new LinkedHashSet<>();
        for (Variable ai : candidates) {
            if (ai.isCaptureVariable()) {
                continue;
            }
            boolean mentionsAs = false;
            for (AbstractType bound : ai.getBounds().upperBounds()) {
                if (!bound.isProper() && !Collections.disjoint(bound.getInferenceVariables(), as)) {
                    mentionsAs = true;
                    break;
                }
            }
            if (!mentionsAs) {
                deferred.add(ai);
            }
        }
        for (Variable ai : candidates) {
            if (deferred.isEmpty()) {
                break;
            }
            if (!deferred.contains(ai)) {
                for (AbstractType bound : ai.getBounds().upperBounds()) {
                    if (!bound.isProper() && !bound.isUseOfVariable()) {
                        deferred.removeAll(bound.getInferenceVariables());
                    }
                }
            }
        }
        if (deferred.size() == candidates.size()) {
            // No variable needs a fresh type variable for its bounds, so all of them get one.
            deferred.clear();
        }

        for (Variable ai : candidates) {
            if (deferred.contains(ai)) {
                continue;
            }
            asList.add(ai);
            Set<ProperType> lowerBounds = lowerBoundsWithWildcard(ai);
            ProperType lowerBound = context.inferenceTypeFactory.lub(lowerBounds);

            QualifierHierarchy qh = context.typeFactory.getQualifierHierarchy();
            // The fresh type variable of a capture variable without a proper lower bound, as for
            // a `? extends` wildcard, has the lower bound of the captured type variable, whatever
            // the lower bounds of the type parameters that it is inferred for; the type argument
            // check compares it with those.
            Set<? extends AnnotationMirror> lowerBoundAnnos =
                    lowerBound == null && ai.isCaptureVariable()
                            ? ((CaptureVariable) ai).getCapturedLowerBoundAnnotations()
                            : null;
            if (lowerBoundAnnos == null) {
                Set<AbstractQualifier> qualifierLowerBounds =
                        ai.getBounds().qualifierBounds.get(BoundKind.LOWER);
                if (!qualifierLowerBounds.isEmpty()) {
                    lowerBoundAnnos = AbstractQualifier.lub(qualifierLowerBounds, context);
                    if (lowerBound != null) {
                        lowerBound =
                                boundQualifiers(qh, lowerBound, lowerBoundAnnos, BoundKind.LOWER);
                    }
                } else {
                    lowerBoundAnnos = Collections.emptySet();
                }
            }

            Set<AbstractType> upperBounds = upperBoundsWithWildcard(ai, substituted);
            // The bound ai <: beta for a deferred beta becomes a lower bound of beta.
            upperBounds.removeIf(bound ->
                    bound.isUseOfVariable()
                            && deferred.contains(((UseOfVariable) bound).getVariable()));
            AbstractType upperBound = glbOfUpperBounds(upperBounds, substituted, context);
            Set<? extends AnnotationMirror> upperBoundAnnos;
            Set<AbstractQualifier> qualifierUpperBounds =
                    ai.getBounds().qualifierBounds.get(BoundKind.UPPER);
            if (!qualifierUpperBounds.isEmpty()) {
                upperBoundAnnos = AbstractQualifier.glb(qualifierUpperBounds, context);
                if (upperBound != null) {
                    upperBound = boundQualifiers(qh, upperBound, upperBoundAnnos, BoundKind.UPPER);
                }
            } else {
                upperBoundAnnos = Collections.emptySet();
            }

            typeVar.add(ai.getJavaType());
            AbstractType freshTypeVar =
                    context.inferenceTypeFactory.createFreshTypeVariable(
                            lowerBound, lowerBoundAnnos, upperBound, upperBoundAnnos);
            typeArg.add(freshTypeVar);
        }

        List<AbstractType> subsTypeArg =
                context.inferenceTypeFactory.getSubsTypeArgs(typeVar, typeArg, asList);

        // Create the new bounds.
        for (int i = 0; i < asList.size(); i++) {
            Variable ai = asList.get(i);
            ai.getBounds().addBound(null, VariableBounds.BoundKind.EQUAL, subsTypeArg.get(i));
        }

        boundSet.incorporateToFixedPoint(resolvedBoundSet);
        deferred.removeAll(boundSet.getInstantiatedVariables());
        if (!deferred.isEmpty()) {
            return new Resolution(context, boundSet.getDependencies())
                    .resolveSmallestSet(deferred, boundSet);
        }
        return boundSet;
    }

    /**
     * Returns the nearest type to {@code type} that has {@code quals} as lower bounds, if {@code
     * kind} is {@link BoundKind#LOWER}, or as upper bounds, if it is {@link BoundKind#UPPER}: the
     * least type above {@code type} whose qualifiers are at least {@code quals}, or the greatest
     * type below it whose qualifiers are at most {@code quals}. That is {@code type} itself if its
     * qualifiers already satisfy {@code quals}. Otherwise it is built on a copy of {@code type}:
     * for a declared type, the copy's primary qualifiers are the least upper (greatest lower) bound
     * with {@code quals}; for a use of a type variable, the copy is requalified, in each hierarchy
     * whose qualifier does not satisfy {@code quals}, to the least upper bound of the required
     * qualifier and the use's upper bound (the greatest lower bound with its lower bound), which is
     * the nearest requalified use that keeps the use a subtype (supertype) of the result.
     *
     * <p>A type variable use may be the {@code T} in the capture of {@code ? super T}, whose
     * primary annotations are absent or present in only some hierarchies, so this reads its
     * effective annotations. Nothing is written to {@code type} or its bounds: a qualifier written
     * onto a bound of a type variable would give a type that no source can express, and {@code
     * type} may be an argument's own type, which {@link InferenceFactory#lub(Set)} returns as is
     * when it is the only lower bound.
     *
     * @param qualHierarchy the qualifier hierarchy
     * @param type the least upper bound of an inference variable's lower bounds, or the greatest
     *     lower bound of its upper bounds
     * @param quals qualifiers that the result must have as lower or upper bounds, at most one per
     *     hierarchy
     * @param kind {@link BoundKind#LOWER} if {@code quals} are lower bounds, {@link
     *     BoundKind#UPPER} if they are upper bounds
     * @param <T> the kind of type
     * @return {@code type}, or a copy of it with adjusted qualifiers
     */
    @SuppressWarnings({
        "unchecked", // create() returns the receiver's own class
        // The cast type has the qualifiers of the operand, which T need not accept.
        "interning:return.type.incompatible",
        "rlccalledmethods:return.type.incompatible",
        "signature:return.type.incompatible"
    })
    private static <T extends AbstractType> T boundQualifiers(
            QualifierHierarchy qualHierarchy,
            T type,
            Set<? extends AnnotationMirror> quals,
            BoundKind kind) {
        boolean lower = kind == BoundKind.LOWER;
        AnnotatedTypeMirror atm = type.getAnnotatedType();
        AnnotatedTypeMirror adjusted = null;
        if (atm.getKind() != TypeKind.TYPEVAR) {
            AnnotationMirrorSet current = atm.getAnnotations();
            Set<? extends AnnotationMirror> merged =
                    lower
                            ? qualHierarchy.leastUpperBoundsQualifiersOnly(quals, current)
                            : qualHierarchy.greatestLowerBoundsQualifiersOnly(quals, current);
            if (!AnnotationUtils.areSame(merged, current)) {
                adjusted = atm.deepCopy();
                adjusted.replaceAnnotations(merged);
            }
        } else {
            AnnotatedTypeVariable typeVariable = (AnnotatedTypeVariable) atm;
            // The qualifiers of the use that quals must be below (above), and, if they are not,
            // the qualifiers of the use that the requalification must stay above (below).
            AnnotationMirrorSet effectiveLower =
                    AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, typeVariable);
            AnnotationMirrorSet effectiveUpper =
                    AnnotatedTypes.findEffectiveAnnotations(qualHierarchy, typeVariable);
            AnnotationMirrorSet satisfying = lower ? effectiveLower : effectiveUpper;
            AnnotationMirrorSet limiting = lower ? effectiveUpper : effectiveLower;
            for (AnnotationMirror qual : quals) {
                AnnotationMirror have =
                        qualHierarchy.findAnnotationInSameHierarchy(satisfying, qual);
                AnnotationMirror limit =
                        qualHierarchy.findAnnotationInSameHierarchy(limiting, qual);
                if (have == null || limit == null) {
                    throw new BugInCF(
                            "No annotation in the hierarchy of %s on %s", qual, typeVariable);
                }
                boolean satisfied =
                        lower
                                ? qualHierarchy.isSubtypeQualifiersOnly(qual, have)
                                : qualHierarchy.isSubtypeQualifiersOnly(have, qual);
                if (satisfied) {
                    continue;
                }
                AnnotationMirror requalified =
                        lower
                                ? qualHierarchy.leastUpperBoundQualifiersOnly(qual, limit)
                                : qualHierarchy.greatestLowerBoundQualifiersOnly(qual, limit);
                if (requalified == null) {
                    throw new BugInCF(
                            "No annotation in the hierarchy of %s on %s", qual, typeVariable);
                }
                if (adjusted == null) {
                    adjusted = typeVariable.deepCopy();
                }
                adjusted.replaceAnnotation(requalified);
            }
        }
        if (adjusted == null) {
            return type;
        }
        return (T) type.create(adjusted, type.getJavaType(), type.ignoreAnnotations);
    }
}
