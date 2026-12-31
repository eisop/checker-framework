package org.checkerframework.framework.util.typeinference8.constraint;

import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.util.typeinference8.bound.BoundSet;
import org.checkerframework.framework.util.typeinference8.types.AbstractType;
import org.checkerframework.framework.util.typeinference8.types.InferenceFactory;
import org.checkerframework.framework.util.typeinference8.types.InferenceType;
import org.checkerframework.framework.util.typeinference8.types.InvocationType;
import org.checkerframework.framework.util.typeinference8.types.ProperType;
import org.checkerframework.framework.util.typeinference8.types.Variable;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * &lt;Expression &rarr; T&gt; An expression is compatible in a loose invocation context with type T
 */
public class Expression extends TypeConstraint {

    /** Expression that is compatible in a loose invocation context with {@link #T}. */
    private final ExpressionTree expression;

    /**
     * True if {@link #expression} is a result expression of a lambda body, false if it is an
     * argument of an invocation.
     */
    private final boolean isLambdaResult;

    /**
     * Creates an expression constraint.
     *
     * @param parent the constraint whose reduction created this constraint
     * @param expressionTree the expression for the constraint
     * @param t the type that the expression is compatible in a loose invocation context
     * @param isLambdaResult true if the expression is a result expression of a lambda body
     */
    private Expression(
            Constraint parent,
            ExpressionTree expressionTree,
            AbstractType t,
            boolean isLambdaResult) {
        super(parent, t);
        assert expressionTree != null;
        this.expression = expressionTree;
        this.isLambdaResult = isLambdaResult;
    }

    /**
     * Creates an expression constraint.
     *
     * @param source a string describing where this constraint came from
     * @param expressionTree the expression for the constraint
     * @param t the type that the expression is compatible in a loose invocation context
     */
    public Expression(String source, ExpressionTree expressionTree, AbstractType t) {
        super(source, t);
        this.expression = expressionTree;
        this.isLambdaResult = false;
        assert expression != null;
    }

    @Override
    public Kind getKind() {
        return Kind.EXPRESSION;
    }

    @Override
    public Set<Variable> getInputVariables() {
        return getInputVariablesForExpression(expression, getT());
    }

    @Override
    public Set<Variable> getOutputVariables() {
        Set<Variable> output = new LinkedHashSet<>(getT().getInferenceVariables());
        Set<Variable> input = getInputVariables();
        output.removeAll(input);
        return output;
    }

    @Override
    public ReductionResult reduce(Java8InferenceContext context) {
        // See JLS 18.2.1
        if (getT().isProper()) {
            return reduceProperType(context);
        } else if (!InferenceFactory.isPolyExpression(expression)) {
            AbstractType s;
            if (!context.isLambdaParam(expression)) {
                s = new ProperType(expression, context);
            } else {
                AnnotatedTypeMirror atm = context.typeFactory.getAnnotatedType(expression);
                s = getT().create(atm, atm.getUnderlyingType(), false);
            }
            if (!isLambdaResult) {
                s = s.capturedTypeVarUpperBound(context);
            }
            return new Typing(this, s, T, TypeConstraint.Kind.TYPE_COMPATIBILITY);
        }
        ReductionResult results = reduceResultExpressions();
        if (results != null) {
            return results;
        }
        switch (expression.getKind()) {
            case NEW_CLASS:
            case METHOD_INVOCATION:
                return reduceMethodInvocation(context);
            case LAMBDA_EXPRESSION:
                return reduceLambda(context);
            case MEMBER_REFERENCE:
                return reduceMethodRef(context);
            default:
                throw new BugInCF(
                        "Unexpected expression kind: %s, Expression: %s",
                        expression.getKind(), expression);
        }
    }

    /**
     * If {@code expression} is a parenthesized, conditional, or switch expression, returns the
     * constraints that each of its result expressions is compatible with {@code T} (JLS 18.2.1).
     *
     * @return the constraints for the result expressions of {@code expression}, or null if it is
     *     not a parenthesized, conditional, or switch expression
     */
    private @Nullable ReductionResult reduceResultExpressions() {
        if (expression instanceof ParenthesizedTree) {
            return new Expression(this, TreeUtils.withoutParens(expression), T, isLambdaResult);
        }
        if (expression instanceof ConditionalExpressionTree
                || TreeUtils.isSwitchExpression(expression)) {
            ConstraintSet set = new ConstraintSet();
            for (ExpressionTree result : TreeUtils.getResultExpressions(expression)) {
                set.add(new Expression(this, result, T, isLambdaResult));
            }
            return set;
        }
        return null;
    }

    /**
     * JLS 18.2.1: "If T is a proper type, the constraint reduces to true if the expression is
     * compatible in a loose invocation context with T (5.3), and false otherwise."
     *
     * <p>For a parenthesized, conditional, or switch expression, the result expressions are reduced
     * against {@code T}. A method or constructor invocation that {@code
     * InvocationTypeInference#createAdditionalArgConstraints} already made part of this problem is
     * reduced against {@code T}: {@code T} became proper only because the input variables of the
     * constraint of the whole argument were resolved first. Everything else reduces to true.
     *
     * @param context the context
     * @return the result of reducing a proper type
     */
    private ReductionResult reduceProperType(Java8InferenceContext context) {
        ReductionResult results = reduceResultExpressions();
        if (results != null) {
            return results;
        }
        if ((expression instanceof MethodInvocationTree || expression instanceof NewClassTree)
                && context.maps.containsKey(expression)) {
            return reduceMethodInvocation(context);
        }
        // Assume the constraint reduces to TRUE, if it did not the code wouldn't compile with
        // javac.

        // TODO: This should return false in some cases.
        // com.sun.tools.javac.code.Types.isConvertible(com.sun.tools.javac.code.Type,
        // com.sun.tools.javac.code.Type)
        return new ConstraintSet();
    }

    /**
     * Text from JLS 18.2.1: If the expression is a class instance creation expression or a method
     * invocation expression, the constraint reduces to the bound set B3 which would be used to
     * determine the expression's invocation type when targeting T, as defined in 18.5.2. (For a
     * class instance creation expression, the corresponding "method" used for inference is defined
     * in 15.9.3).
     *
     * <p>This bound set may contain new inference variables, as well as dependencies between these
     * new variables and the inference variables in T.
     *
     * @param context the context
     * @return the result of reducing this constraint
     */
    private BoundSet reduceMethodInvocation(Java8InferenceContext context) {
        ExpressionTree expressionTree = expression;
        List<? extends ExpressionTree> args;
        if (expressionTree instanceof NewClassTree) {
            NewClassTree newClassTree = (NewClassTree) expressionTree;
            args = newClassTree.getArguments();
        } else {
            MethodInvocationTree methodInvocationTree = (MethodInvocationTree) expressionTree;
            args = methodInvocationTree.getArguments();
        }

        InvocationType methodType =
                context.inferenceTypeFactory.getTypeOfMethodAdaptedToUse(expressionTree);
        Theta map =
                context.inferenceTypeFactory.createThetaForInvocation(
                        expressionTree, methodType, context);
        BoundSet b2 = context.inference.createB2(methodType, args, map);
        return context.inference.createB3(b2, expressionTree, methodType, T, map);
    }

    /**
     * Reduce this constraint.
     *
     * @param context the context
     * @return the result of reducing this constraint
     */
    // https://docs.oracle.com/javase/specs/jls/se8/html/jls-18.html#jls-18.2.1-300
    private ReductionResult reduceMethodRef(Java8InferenceContext context) {
        MemberReferenceTree memRef = (MemberReferenceTree) expression;
        if (TreeUtils.isExactMethodReference(memRef)) {
            InvocationType typeOfPoAppMethod =
                    context.inferenceTypeFactory.compileTimeDeclarationType(memRef, T);

            ConstraintSet constraintSet = new ConstraintSet();
            List<AbstractType> ps = T.getFunctionTypeParameterTypes();
            List<AbstractType> fs = typeOfPoAppMethod.getParameterTypes(null);

            for (int i = 0; i < ps.size(); i++) {
                constraintSet.add(
                        new Typing(
                                this,
                                ps.get(i).capturedTypeVarUpperBound(context),
                                fs.get(i),
                                TypeConstraint.Kind.SUBTYPE));
            }
            ProperType arrayReceiverBound = typeOfPoAppMethod.getUnboundArrayReceiverBound();
            if (arrayReceiverBound != null) {
                // fs.get(0) is the array type before ::, without qualifiers. Its primary
                // qualifiers also bound the array that the method is invoked on.
                constraintSet.add(
                        new Typing(
                                this, ps.get(0), arrayReceiverBound, TypeConstraint.Kind.SUBTYPE));
            }
            AbstractType r = T.getFunctionTypeReturnType();
            if (r != null) {
                AbstractType rPrime = typeOfPoAppMethod.getReturnType(null).capture(context);
                boolean isArrayClone = typeOfPoAppMethod.isUnboundArrayClone();
                if (isArrayClone) {
                    // The clone of an array has the type of the array that clone is invoked on, as
                    // for the lambda a -> a.clone(): the first parameter type of the function
                    // type. R' is the array type before ::, with the qualifiers as written.
                    constraintSet.add(
                            new Typing(this, ps.get(0), r, TypeConstraint.Kind.TYPE_COMPATIBILITY));
                }
                if (!isArrayClone
                        || !isFirstParameterOfInferredFunctionType(
                                memRef, rPrime.getJavaType(), context)) {
                    // For an array clone, R' is only needed for its Java type, if the first
                    // parameter type is a proper subtype of it: Integer[] for Number[]::clone.
                    constraintSet.add(
                            new Typing(this, rPrime, r, TypeConstraint.Kind.TYPE_COMPATIBILITY));
                }
            }
            return constraintSet;
        }
        // else the method reference is inexact.

        // Compile-time declaration of the member reference expression
        InvocationType compileTimeDecl =
                context.inferenceTypeFactory.compileTimeDeclarationType(memRef, T);
        if (compileTimeDecl.isVoid()) {
            return ConstraintSet.TRUE;
        }
        // https://docs.oracle.com/javase/specs/jls/se8/html/jls-18.html#jls-18.2.1-300-D-B-A
        // "If the function type's result is void, the constraint reduces to true."
        // getFunctionTypeReturnType() signals a void result by returning null.
        AbstractType r = T.getFunctionTypeReturnType();
        if (r == null) {
            return ConstraintSet.TRUE;
        }

        // https://docs.oracle.com/javase/specs/jls/se8/html/jls-18.html#jls-18.2.1-300-D-B-BC
        // Otherwise, if the method reference expression elides TypeArguments, and the
        // compile-time declaration is a generic method, and
        // the return type of the compile-time declaration mentions at least one of the method's
        // type parameters, the constraint reduces to the bound set B3 which would be used to
        // determine the method reference's invocation type when targeting the return type of the
        // function type, as defined in 18.5.2. B3 may contain new inference variables, as well as
        // dependencies between these new variables and the inference variables in T.
        boolean thetaWasCached = context.maps.containsKey(memRef);
        Theta map =
                context.inferenceTypeFactory.createThetaForMethodReference(
                        memRef, compileTimeDecl, context);
        AbstractType compileTimeReturn = compileTimeDecl.getReturnType(map);
        BoundSet b2;
        if (TreeUtils.needsTypeArgInference(memRef)) {
            b2 =
                    context.inference.createB2MethodRef(
                            compileTimeDecl, T.getFunctionTypeParameterTypes(), map);
            if (b2.isUncheckedConversion() && isMemberOfRawTypeToSearch(memRef)) {
                // As javac does (Types#memberType), use the erasure of the member: its return type
                // is the erasure of the declared return type, whatever the other parameter types
                // of the function type are. The bounds in b2 come from those parameter types and
                // do not apply.
                compileTimeReturn = compileTimeDecl.getReturnType(null).getErased();
                b2 = new BoundSet(context);
            } else if (b2.isUncheckedConversion()) {
                // Unchecked conversion was necessary for the compile-time declaration to be
                // applicable. As for an unchecked invocation, javac resolves the type arguments
                // without the target type and checks the erasure of the instantiated return type
                // against the return type of the function type. The method reference is resolved
                // in its own context, so the enclosing invocation needs unchecked conversion only
                // if that check does.
                b2.setUncheckedConversion(false);
                return context.inference.createB3ForUncheckedInvocation(
                        b2, memRef, compileTimeReturn, r);
            } else if (!compileTimeReturn.isProper()) {
                return context.inference.createB3(b2, memRef, compileTimeDecl, r, map);
            }
        } else {
            b2 = new BoundSet(context);
        }
        if (!thetaWasCached) {
            // The variables in map are not part of this inference problem, but every cached map
            // is resolved with it (see BoundSet#getDependencies). Nothing constrains them here, so
            // they would be resolved to their bounds: for Merged::name with a raw Merged<X>, X
            // would be Object instead of the type argument of the function type's parameter.
            // Remove the map so the method reference is inferred on its own, against its
            // instantiated target type.
            context.maps.remove(memRef);
        }

        // https://docs.oracle.com/javase/specs/jls/se8/html/jls-18.html#jls-18.2.1-300-D-B-C
        // Otherwise, let R be the return type of the function type, and let R' be the result
        // of applying capture conversion (5.1.10) to the return type of the invocation type
        // (15.12.2.6) of the compile-time declaration. If R' is void, the constraint reduces
        // to false; otherwise, the constraint reduces to <R' -> R>.
        return ReductionResultPair.of(
                new ConstraintSet(
                        new Typing(
                                this,
                                compileTimeReturn.capture(context),
                                r,
                                TypeConstraint.Kind.TYPE_COMPATIBILITY)),
                b2);
    }

    /**
     * Returns true if {@code type} is the first parameter type of the function type of the target
     * type that javac inferred for {@code memRef}.
     *
     * @param memRef a method reference whose function type has a parameter
     * @param type a Java type
     * @param context the context
     * @return true if {@code type} is the first parameter type of the function type that javac
     *     inferred for {@code memRef}
     */
    private static boolean isFirstParameterOfInferredFunctionType(
            MemberReferenceTree memRef, TypeMirror type, Java8InferenceContext context) {
        Type functionType = context.types.findDescriptorType((Type) TreeUtils.typeOf(memRef));
        return context.types.isSameType(functionType.getParameterTypes().head, (Type) type);
    }

    /**
     * Returns true if the type to search of {@code memRef} is raw (JLS 15.13.1) and the
     * compile-time declaration is a non-static member of a generic class, whose type javac erases
     * (Types#memberType). A member of a class that is not generic, such as {@code getClass}, is not
     * erased.
     *
     * @param memRef a method reference
     * @return true if the type of the compile-time declaration of {@code memRef} is erased
     */
    private static boolean isMemberOfRawTypeToSearch(MemberReferenceTree memRef) {
        if (!TreeUtils.isLikeDiamondMemberReference(memRef)) {
            return false;
        }
        Symbol member = (Symbol) TreeUtils.elementFromUse(memRef);
        return !member.isStatic() && member.owner.type.isParameterized();
    }

    /**
     * Reduce this constraint.
     *
     * @param context the context
     * @return the result of reducing this constraint
     */
    // See https://docs.oracle.com/javase/specs/jls/se8/html/jls-18.html#jls-18.2.1-200
    private ReductionResultPair reduceLambda(Java8InferenceContext context) {
        LambdaExpressionTree lambda = (LambdaExpressionTree) expression;
        Pair<AbstractType, BoundSet> pair = getGroundTargetType(T, lambda, context);
        AbstractType tPrime = pair.first;
        BoundSet boundSet = pair.second == null ? new BoundSet(context) : pair.second;

        ConstraintSet constraintSet = new ConstraintSet();

        if (!TreeUtils.isImplicitlyTypedLambda(lambda)) {
            // Explicitly typed lambda: G1, ..., Gn are the parameter types of the function type of
            // the ground target type T', not of T.  T' and T are related by the constraint
            // T' <: T below.
            List<? extends VariableTree> parameters = lambda.getParameters();
            List<AbstractType> gs = tPrime.getFunctionTypeParameterTypes();
            assert parameters.size() == gs.size();

            for (int i = 0; i < gs.size(); i++) {
                VariableTree parameter = parameters.get(i);
                AbstractType fi = new ProperType(parameter, context);
                AbstractType gi = gs.get(i);
                constraintSet.add(new Typing(this, fi, gi, TypeConstraint.Kind.TYPE_EQUALITY));
            }
            @SuppressWarnings("interning:not.interned") // checking for exact object.
            boolean tPrimeNotSameAsT = tPrime != T;
            if (tPrimeNotSameAsT) {
                constraintSet.add(new Typing(this, tPrime, T, TypeConstraint.Kind.SUBTYPE));
            }
        } else {
            context.addLambdaParms(lambda.getParameters());
        }

        AbstractType R = tPrime.getFunctionTypeReturnType();
        if (R != null) {
            for (ExpressionTree e : TreeUtils.getReturnedExpressions(lambda)) {
                if (R.isProper()) {
                    if (!context.env
                            .getTypeUtils()
                            .isAssignable(TreeUtils.typeOf(e), R.getJavaType())) {
                        boundSet.addFalse();
                        return ReductionResultPair.of(constraintSet, boundSet);
                    }
                } else {
                    constraintSet.add(new Expression(this, e, R, true));
                }
            }
        }
        return ReductionResultPair.of(constraintSet, boundSet);
    }

    /**
     * This method sets up functional interface parameterization inference for {@code lambda} as
     * defined in JLS 18.5.3.
     *
     * <p>Computes the ground target type of {@code t}. Returned as the first in the pair. This
     * process might create additional bounds, if so the second in the returned pair will be
     * non-null.
     *
     * @param t the target type of {@code lambda}
     * @param lambda a lambda to infer functional interface parameterization
     * @param context the context
     * @return the ground target type
     */
    private Pair<AbstractType, BoundSet> getGroundTargetType(
            AbstractType t, LambdaExpressionTree lambda, Java8InferenceContext context) {
        if (!t.isWildcardParameterizedType()) {
            return Pair.of(t, null);
        }
        // 15.27.3:
        // If T is a wildcard-parameterized functional interface type and the lambda expression is
        // explicitly typed, then the ground target type is inferred as described in 18.5.3.
        if (TreeUtils.isExplicitlyTypeLambda(lambda)) {
            return explicitlyTypedLambdaWithWildcard(t, lambda, context);
        } else {
            // If T is a wildcard-parameterized functional interface type and the lambda expression
            // is implicitly typed, then the ground target type is the non-wildcard parameterization
            // (9.9) of T.
            // https://docs.oracle.com/javase/specs/jls/se8/html/jls-9.html#jls-9.9-200-C
            return Pair.of(nonWildcardParameterization(t, context), null);
        }
    }

    /**
     * Returns the non-wildcard parameterization of {@code t} as defined in JLS 9.9.
     *
     * @param t a type
     * @param context the context
     * @return the non-wildcard parameterization of {@code t}
     */
    private AbstractType nonWildcardParameterization(
            AbstractType t, Java8InferenceContext context) {
        List<AbstractType> As = t.getTypeArguments();
        Iterator<ProperType> Bs = t.getTypeParameterBounds().iterator();
        List<AbstractType> Ts = new ArrayList<>();
        for (AbstractType Ai : As) {
            ProperType bi = Bs.next();
            if (Ai.getTypeKind() != TypeKind.WILDCARD) {
                Ts.add(Ai);
            } else if (Ai.isUnboundWildcard()) {
                Ts.add(bi);
            } else if (Ai.isUpperBoundedWildcard()) {
                AbstractType Ui = Ai.getWildcardUpperBound();
                AbstractType glb = context.inferenceTypeFactory.glb(Ui, bi);
                Ts.add(glb);
            } else {
                // Lower bounded wildcard
                Ts.add(Ai.getWildcardLowerBound());
            }
        }
        return t.replaceTypeArgs(Ts);
    }

    /**
     * Infers the type of {@code lambda} which may create a bounds set that needs to be resolved as
     * part of a larger inference problem. See 18.5.3: Functional Interface Parameterization
     * Inference
     *
     * @param t the target type of the lambda
     * @param lambda a lambda expression
     * @param context the context
     * @return a pair of the type of the lambda and the bound set that needs to be resolved
     */
    private Pair<AbstractType, BoundSet> explicitlyTypedLambdaWithWildcard(
            AbstractType t, LambdaExpressionTree lambda, Java8InferenceContext context) {
        // Where a lambda expression with explicit parameter types P1, ..., Pn targets a functional
        // interface type F<A1, ..., Am> with at least one wildcard type argument, then a
        // parameterization of F may be derived as the ground target type of the lambda expression
        // as follows.
        List<ProperType> ps = new ArrayList<>();
        for (VariableTree paramTree : lambda.getParameters()) {
            ps.add(new ProperType(paramTree, context));
        }

        // Let Q1, ..., Qk be the parameter types of the function type of the type F<alpha1, ...,
        // alpham>, where alpha1, ..., alpham are fresh inference variables.
        // The map's keys are the type parameters of F, so F<alpha1, ..., alpham> is created from
        // the declared type of F, not from t, which does not mention them.
        Theta map = context.inferenceTypeFactory.createThetaForLambda(lambda, t);
        List<Variable> alphas = new ArrayList<>(map.values());
        AnnotatedDeclaredType declaredF =
                context.typeFactory.getAnnotatedType(TypesUtils.getTypeElement(t.getJavaType()));
        AbstractType tprime =
                InferenceType.create(declaredF, declaredF.getUnderlyingType(), map, context);

        List<AbstractType> qs = tprime.getFunctionTypeParameterTypes();
        assert qs.size() == ps.size();

        // A set of constraint formulas is formed with, for all i (1 <= i <= n), <Pi = Qi>.
        ConstraintSet constraintSet = new ConstraintSet();
        for (int i = 0; i < ps.size(); i++) {
            ProperType pi = ps.get(i);
            AbstractType qi = qs.get(i);
            constraintSet.add(new Typing(this, pi, qi, TypeConstraint.Kind.TYPE_EQUALITY));
        }
        // This constraint formula set is reduced to form the bound set B.
        BoundSet b = constraintSet.reduce(context);
        assert !b.containsFalse()
                : "Bound set contains false during Functional Interface Parameterization Inference";

        // A new parameterization of the functional interface type, F<A'1, ..., A'm>, is constructed
        // as follows, for 1 <= i <= m:
        List<AbstractType> APrimes = new ArrayList<>();
        Iterator<Variable> alphaIter = alphas.iterator();
        boolean hasWildcard = false;
        for (AbstractType Ai : t.getTypeArguments()) {
            Variable alphaI = alphaIter.next();
            // If B contains an instantiation (18.1.3) for alphai, T, then A'i = T.
            AbstractType AiPrime = alphaI.getBounds().getInstantiation();
            if (AiPrime == null) {
                AiPrime = Ai;
            }
            APrimes.add(AiPrime);
            if (AiPrime.getTypeKind() == TypeKind.WILDCARD) {
                hasWildcard = true;
            }
        }

        // The inferred parameterization is either F<A'1, ..., A'm>, if all the type arguments
        // are types, or the non-wildcard parameterization (9.9) of F<A'1, ..., A'm>, if one or more
        // type arguments are still wildcards.

        AbstractType target = t.replaceTypeArgs(APrimes);
        if (hasWildcard) {
            return Pair.of(nonWildcardParameterization(target, context), b);
        }
        return Pair.of(target, b);
    }

    @Override
    public String toString() {
        return expression + " -> " + T;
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

        Expression that = (Expression) o;

        return expression.equals(that.expression);
    }

    /** Cached hash code to prevent repeated recomputation of complex deep-hashes. */
    private int cachedHashCode = 0;

    @Override
    public int hashCode() {
        if (cachedHashCode == 0) {
            int result = super.hashCode();
            result = 31 * result + expression.hashCode();
            cachedHashCode = result == 0 ? 1 : result;
        }
        return cachedHashCode;
    }
}
