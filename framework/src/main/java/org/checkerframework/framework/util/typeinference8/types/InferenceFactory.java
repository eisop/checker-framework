package org.checkerframework.framework.util.typeinference8.types;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberReferenceTree.ReferenceMode;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.Tree.Kind;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.Types;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;

import org.checkerframework.checker.interning.qual.Interned;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.GenericAnnotatedTypeFactory;
import org.checkerframework.framework.type.QualifierHierarchy;
import org.checkerframework.framework.type.TypeHierarchy;
import org.checkerframework.framework.type.TypeVariableSubstitutor;
import org.checkerframework.framework.type.poly.QualifierPolymorphism;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.framework.util.typeinference8.constraint.ConstraintSet;
import org.checkerframework.framework.util.typeinference8.constraint.TypeConstraint;
import org.checkerframework.framework.util.typeinference8.constraint.Typing;
import org.checkerframework.framework.util.typeinference8.util.CheckedExceptionsUtil;
import org.checkerframework.framework.util.typeinference8.util.Java8InferenceContext;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Pair;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TreeUtils.MemberReferenceKind;
import org.checkerframework.javacutil.TypeAnnotationUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/** Factory that creates AbstractTypes. */
public class InferenceFactory {

    /** AnnotatedTypeFactory used to get annotated types. */
    private final AnnotatedTypeFactory typeFactory;

    /** Stores information about the current inference problem being solved. */
    private final Java8InferenceContext context;

    /**
     * Creates an inference factory.
     *
     * @param context the context
     */
    public InferenceFactory(Java8InferenceContext context) {
        this.context = context;
        this.typeFactory = context.typeFactory;
    }

    /**
     * Gets the target type for the expression for which type arguments are being inferred.
     *
     * @return target type for the expression for which type arguments are being inferred, or null
     *     if there is none
     */
    public @Nullable ProperType getTargetType() {
        ProperType target = getTargetTypeOfContext();
        if (target == null || !AnnotatedTypes.isTypeArgOfRawType(target.getAnnotatedType())) {
            return target;
        }
        // The expression is assigned to a type argument of a raw type, such as the return type of
        // the function type of a raw Supplier.  A wildcard is not a type that an expression can
        // have, so using it as the target type makes inference fail.
        Tree expression = context.pathToExpression.getLeaf();
        if (expression instanceof MemberReferenceTree) {
            TypeMirror javaType = TreeUtils.typeOf(expression);
            if (javaType.getKind() == TypeKind.DECLARED) {
                // A method reference needs a target type to determine its function type.  Its Java
                // target type is the erasure of the type argument's bound, a raw functional
                // interface type.  Use it, as AnnotatedTypeFactory#getFnInterfaceFromTree does for
                // a lambda or a method reference whose target is a type argument of a raw type.
                AnnotatedTypeMirror rawType =
                        AnnotatedTypeMirror.createType(javaType, typeFactory, false);
                typeFactory.addDefaultAnnotations(rawType);
                rawType.replaceAnnotations(target.getAnnotatedType().getEffectiveAnnotations());
                return new ProperType(rawType, javaType, context);
            }
        }
        // A method invocation's Java target type is the erasure, so it constrains nothing, and the
        // Checker Framework ignores type arguments of raw types in subtyping checks.
        return null;
    }

    /**
     * Gets the type of the assignment context of the expression for which type arguments are being
     * inferred.
     *
     * @return the type of the assignment context of the expression, or null if there is none
     */
    private @Nullable ProperType getTargetTypeOfContext() {
        GenericAnnotatedTypeFactory<?, ?, ?, ?> factory =
                (GenericAnnotatedTypeFactory<?, ?, ?, ?>) context.typeFactory;
        TreePath path = context.pathToExpression;
        Tree context = TreePathUtil.getContextForPolyExpression(path);
        if (context == null) {
            ExpressionTree leaf = (ExpressionTree) path.getLeaf();
            AnnotatedTypeMirror dummy = factory.getDummyAssignedTo(leaf);
            if (dummy == null || dummy.containsCapturedTypes()) {
                return null;
            }
            if (leaf instanceof NewClassTree
                    && TreeUtils.isAnonymousDiamondTree((NewClassTree) leaf)
                    && dummy.getKind() == TypeKind.DECLARED
                    && ElementUtils.isAnonymous(
                            ((DeclaredType) dummy.getUnderlyingType()).asElement())) {
                // A type factory that returns the type of the expression itself, as
                // ValueAnnotatedTypeFactory does, returns the anonymous class for
                // `new C<>(args) {...}`. The type arguments being inferred are those of C, so the
                // target is the anonymous class's supertype C<...>, not the anonymous class, of
                // which C<...> is not a subtype.
                DeclaredType superJavaType =
                        (DeclaredType) TreeUtils.typeOf(((NewClassTree) leaf).getIdentifier());
                AnnotatedDeclaredType superType =
                        (AnnotatedDeclaredType)
                                AnnotatedTypeMirror.createType(superJavaType, factory, false);
                dummy = AnnotatedTypes.asSuper(factory, dummy, superType);
            }
            return new ProperType(dummy, dummy.getUnderlyingType(), this.context);
        }

        switch (context.getKind()) {
            case ASSIGNMENT:
                ExpressionTree variable = ((AssignmentTree) context).getVariable();
                AnnotatedTypeMirror atm = factory.getAnnotatedTypeLhs(variable);
                return new ProperType(atm, TreeUtils.typeOf(variable), this.context);
            case TYPE_CAST:
                Tree cast = ((TypeCastTree) context).getType();
                AnnotatedTypeMirror castType = factory.getAnnotatedTypeFromTypeTree(cast);
                return new ProperType(castType, TreeUtils.typeOf(cast), this.context);
            case VARIABLE:
                VariableTree variableTree = (VariableTree) context;
                AnnotatedTypeMirror variableAtm = assignedToVariable(factory, context);
                return new ProperType(
                        variableAtm, TreeUtils.typeOf(variableTree.getType()), this.context);
            case METHOD_INVOCATION:
                MethodInvocationTree methodInvocation = (MethodInvocationTree) context;

                AnnotatedExecutableType methodType =
                        factory.methodFromUseWithoutTypeArgInference(methodInvocation)
                                .executableType;

                AnnotatedTypeMirror paramType =
                        assignedToExecutable(
                                path,
                                methodInvocation,
                                methodInvocation.getArguments(),
                                methodType);
                return new ProperType(
                        paramType,
                        assignedToExecutable(
                                path,
                                methodInvocation,
                                methodInvocation.getArguments(),
                                this.context),
                        this.context);
            case NEW_CLASS:
                NewClassTree newClassTree = (NewClassTree) context;
                AnnotatedExecutableType constructorType =
                        constructorTypeForInference(factory, newClassTree);
                AnnotatedTypeMirror constATM =
                        assignedToExecutable(
                                path, newClassTree, newClassTree.getArguments(), constructorType);
                return new ProperType(
                        constATM,
                        assignedToExecutable(
                                path, newClassTree, newClassTree.getArguments(), this.context),
                        this.context);
            case NEW_ARRAY:
                NewArrayTree newArrayTree = (NewArrayTree) context;
                ArrayType arrayType = (ArrayType) TreeUtils.typeOf(newArrayTree);
                AnnotatedTypeMirror component = factory.getInitializerTargetType(newArrayTree);
                return new ProperType(component, arrayType.getComponentType(), this.context);
            case LAMBDA_EXPRESSION:
                {
                    LambdaExpressionTree lambdaTree = (LambdaExpressionTree) context;
                    AnnotatedExecutableType fninf = factory.getFunctionTypeFromTree(lambdaTree);
                    AnnotatedTypeMirror res = fninf.getReturnType();
                    if (res.getKind() == TypeKind.VOID) {
                        return null;
                    }
                    return new ProperType(res, res.getUnderlyingType(), this.context);
                }
            case RETURN:
                HashSet<Kind> kinds =
                        new HashSet<>(Arrays.asList(Tree.Kind.LAMBDA_EXPRESSION, Tree.Kind.METHOD));
                Tree enclosing = TreePathUtil.enclosingOfKind(path, kinds);
                if (enclosing instanceof MethodTree) {
                    MethodTree methodTree = (MethodTree) enclosing;
                    AnnotatedTypeMirror res = factory.getMethodReturnType(methodTree);
                    return new ProperType(
                            res, TreeUtils.typeOf(methodTree.getReturnType()), this.context);
                } else {
                    LambdaExpressionTree lambdaTree = (LambdaExpressionTree) enclosing;
                    AnnotatedExecutableType fninf = factory.getFunctionTypeFromTree(lambdaTree);
                    AnnotatedTypeMirror res = fninf.getReturnType();
                    return new ProperType(res, res.getUnderlyingType(), this.context);
                }
            default:
                throw new BugInCF(
                        "Unexpected assignment context.%nKind: %s%nTree: %s",
                        context.getKind(), context);
        }
    }

    /**
     * If the variable's type is a type variable, return getAnnotatedTypeLhsNoTypeVarDefault(tree).
     * Rational:
     *
     * <p>For example:
     *
     * <pre>{@code
     * <S> S bar () {...}
     *
     * <T> T foo(T p) {
     *     T local = bar();
     *     return local;
     *   }
     * }</pre>
     *
     * During type argument inference of {@code bar}, the assignment context is {@code local}. If
     * the local variable default is used, then the type of assignment context type is
     * {@code @Nullable T} and the type argument inferred for {@code bar()} is {@code @Nullable T}.
     * And an incompatible types in return error is issued.
     *
     * <p>If instead, the local variable default is not applied, then the assignment context type is
     * {@code T} (with lower bound {@code @NonNull Void} and upper bound {@code @Nullable Object})
     * and the type argument inferred for {@code bar()} is {@code T}. During dataflow, the type of
     * {@code local} is refined to {@code T} and the return is legal.
     *
     * <p>If the assignment context type was a declared type, for example:
     *
     * <pre>{@code
     * <S> S bar () {...}
     * Object foo() {
     *     Object local = bar();
     *     return local;
     * }
     * }</pre>
     *
     * The local variable default must be used or else the assignment context type is missing an
     * annotation. So, an incompatible types in return error is issued in the above code. We could
     * improve type argument inference in this case and by using the lower bound of {@code S}
     * instead of the local variable default.
     *
     * @param atypeFactory AnnotatedTypeFactory
     * @param assignmentContext VariableTree
     * @return AnnotatedTypeMirror of Assignment context
     */
    public static AnnotatedTypeMirror assignedToVariable(
            AnnotatedTypeFactory atypeFactory, Tree assignmentContext) {
        if (atypeFactory instanceof GenericAnnotatedTypeFactory<?, ?, ?, ?>) {
            final GenericAnnotatedTypeFactory<?, ?, ?, ?> gatf =
                    ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) atypeFactory);
            return gatf.getAnnotatedTypeLhsNoTypeVarDefault(assignmentContext);
        } else {
            return atypeFactory.getAnnotatedType(assignmentContext);
        }
    }

    /**
     * Returns the rhs of the assignment of an argument and its formal parameter.
     *
     * @param path path to the argument
     * @param invocation a method or constructor invocation
     * @param arguments the argument expression tress
     * @param context the context
     * @return the rhs of the assignment of an argument and its formal parameter
     */
    private static TypeMirror assignedToExecutable(
            TreePath path,
            ExpressionTree invocation,
            List<? extends ExpressionTree> arguments,
            Java8InferenceContext context) {
        int treeIndex = -1;
        for (int i = 0; i < arguments.size(); ++i) {
            ExpressionTree argumentTree = arguments.get(i);
            if (isArgument(path, argumentTree)) {
                treeIndex = i;
                break;
            }
        }

        ExecutableType methodType = getTypeOfMethodAdaptedToUse(invocation, context);
        if (treeIndex >= methodType.getParameterTypes().size() - 1
                && TreeUtils.isVarargsCall(invocation)) {
            treeIndex = methodType.getParameterTypes().size() - 1;
            TypeMirror typeMirror = methodType.getParameterTypes().get(treeIndex);
            return ((ArrayType) typeMirror).getComponentType();
        }

        return methodType.getParameterTypes().get(treeIndex);
    }

    /**
     * Returns the rhs of the assignment of an argument and its formal parameter.
     *
     * @param path path to the argument
     * @param invocation a method or constructor invocation
     * @param arguments the argument expression tress
     * @param methodType the type of the method or constructor
     * @return the rhs of the assignment of an argument and its formal parameter
     */
    private static AnnotatedTypeMirror assignedToExecutable(
            TreePath path,
            ExpressionTree invocation,
            List<? extends ExpressionTree> arguments,
            AnnotatedExecutableType methodType) {
        int treeIndex = -1;
        for (int i = 0; i < arguments.size(); ++i) {
            ExpressionTree argumentTree = arguments.get(i);
            if (isArgument(path, argumentTree)) {
                treeIndex = i;
                break;
            }
        }

        if (treeIndex >= methodType.getParameterTypes().size() - 1
                && TreeUtils.isVarargsCall(invocation)) {
            treeIndex = methodType.getParameterTypes().size() - 1;
            AnnotatedTypeMirror typeMirror = methodType.getParameterTypes().get(treeIndex);
            return ((AnnotatedArrayType) typeMirror).getComponentType();
        }

        return methodType.getParameterTypes().get(treeIndex);
    }

    /**
     * Returns true if argumentTree is the tree at the leaf of path. If tree is a conditional
     * expression, isArgument is called recursively on the true and false expressions. If tree is a
     * switch expression isArgument is called recursively on all yielded expressions.
     *
     * @param path tree path might contain {@code argumentTree}
     * @param argumentTree an expression tree that might be in {@code path}
     * @return true if argumentTree is the tree at the leaf of path
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    private static boolean isArgument(TreePath path, ExpressionTree argumentTree) {
        argumentTree = TreeUtils.withoutParens(argumentTree);
        if (argumentTree == path.getLeaf()) {
            return true;
        }
        for (ExpressionTree result : TreeUtils.getResultExpressions(argumentTree)) {
            if (isArgument(path, result)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the type of the receiver of {@code tree} or null if {@code tree} does not have a
     * receiver.
     *
     * @param tree an expression tree
     * @return the type of the receiver of {@code tree} or null if {@code tree} does not have a
     *     receiver
     */
    private static @Nullable DeclaredType getReceiverType(ExpressionTree tree) {
        Tree receiverTree;
        if (tree instanceof NewClassTree) {
            receiverTree = ((NewClassTree) tree).getEnclosingExpression();
            if (receiverTree == null && ((NewClassTree) tree).getClassBody() == null) {
                TypeMirror t = TreeUtils.elementFromUse((NewClassTree) tree).getReceiverType();
                if (t instanceof DeclaredType) {
                    return (DeclaredType) t;
                }
                return null;
            }
        } else {
            receiverTree = TreeUtils.getReceiverTree(tree);
        }

        if (receiverTree == null) {
            return null;
        }
        TypeMirror type = TreeUtils.typeOf(receiverTree);
        if (type.getKind() == TypeKind.TYPEVAR) {
            // The upper bound of a type variable can be another type variable.
            type = TypesUtils.findConcreteUpperBound(type);
        }
        // javac also represents a union type or an intersection type as a DeclaredType. Its
        // supertypes are those of the least upper bound of the alternatives, or the bounds.
        return type instanceof DeclaredType ? (DeclaredType) type : null;
    }

    /**
     * Returns ExecutableType of the method invocation or new class tree adapted to the call site.
     *
     * @param expressionTree a method invocation or new class tree
     * @param context the context
     * @return ExecutableType of the method invocation or new class tree adapted to the call site
     */
    public static ExecutableType getTypeOfMethodAdaptedToUse(
            ExpressionTree expressionTree, Java8InferenceContext context) {
        assert expressionTree instanceof NewClassTree
                || expressionTree instanceof MethodInvocationTree;

        ExecutableElement ele =
                expressionTree instanceof NewClassTree
                                && TreeUtils.isAnonymousDiamondTree((NewClassTree) expressionTree)
                        // See constructorTypeForInference.
                        ? TreeUtils.getSuperConstructor((NewClassTree) expressionTree)
                        : (ExecutableElement) TreeUtils.elementFromUse(expressionTree);
        ExecutableType executableType = null;
        // First adapt to receiver
        if (!ElementUtils.isStatic(ele)) {
            DeclaredType receiverType = getReceiverType(expressionTree);
            if (receiverType == null && expressionTree instanceof MethodInvocationTree) {
                receiverType = context.enclosingType;
            } else if (receiverType != null) {
                receiverType = (DeclaredType) context.types.capture((Type) receiverType);
            }

            while (receiverType != null
                    && context.types.asSuper(
                                    (Type) receiverType, (Symbol) ele.getEnclosingElement())
                            == null) {
                TypeMirror enclosing = receiverType.getEnclosingType();
                if (enclosing == null || enclosing.getKind() != TypeKind.DECLARED) {
                    if (expressionTree instanceof NewClassTree) {
                        // No receiver for the constructor.
                        executableType = (ExecutableType) ele.asType();
                        break;
                    } else {
                        throw new BugInCF("Method not found");
                    }
                }
                receiverType = (DeclaredType) enclosing;
            }
            if (receiverType == null) {
                executableType = (ExecutableType) ele.asType();
            }
            if (executableType == null) {
                javax.lang.model.util.Types types = context.env.getTypeUtils();
                executableType = (ExecutableType) types.asMemberOf(receiverType, ele);
            }
        } else {
            executableType = (ExecutableType) TreeUtils.elementFromUse(expressionTree).asType();
        }

        // Adapt to class type arguments.
        if (expressionTree instanceof NewClassTree && !TreeUtils.isDiamondTree(expressionTree)) {
            NewClassTree newClassTree = (NewClassTree) expressionTree;
            List<? extends Tree> typeArgs = TreeUtils.getTypeArgumentsToNewClassTree(newClassTree);
            if (!typeArgs.isEmpty()) {
                ExecutableElement e = TreeUtils.elementFromUse(newClassTree);
                List<? extends TypeParameterElement> typeParams =
                        ElementUtils.enclosingTypeElement(e).getTypeParameters();
                List<TypeVariable> typeVariables = new ArrayList<>();
                for (TypeParameterElement typeParam : typeParams) {
                    typeVariables.add((TypeVariable) typeParam.asType());
                }
                List<TypeMirror> args = new ArrayList<>();
                for (Tree arg : typeArgs) {
                    args.add(TreeUtils.typeOf(arg));
                }
                executableType =
                        (ExecutableType)
                                TypesUtils.substitute(
                                        executableType, typeVariables, args, context.env);
            } else if (TypesUtils.isRaw(TreeUtils.typeOf(newClassTree))) {
                executableType = (ExecutableType) context.types.erasure((Type) executableType);
            }
        }
        // Adapt to explicit method type arguments.
        List<? extends Tree> typeArgs;
        if (expressionTree instanceof MethodInvocationTree) {
            typeArgs = ((MethodInvocationTree) expressionTree).getTypeArguments();
        } else {
            typeArgs = ((NewClassTree) expressionTree).getTypeArguments();
        }
        if (typeArgs.isEmpty()) {
            return executableType;
        }
        List<? extends TypeParameterElement> typeParams = ele.getTypeParameters();
        List<TypeVariable> typeVariables = new ArrayList<>();
        for (TypeParameterElement typeParam : typeParams) {
            typeVariables.add((TypeVariable) typeParam.asType());
        }

        List<TypeMirror> args = new ArrayList<>();
        for (Tree arg : typeArgs) {
            args.add(TreeUtils.typeOf(arg));
        }

        return (ExecutableType)
                TypesUtils.substitute(executableType, typeVariables, args, context.env);
    }

    /**
     * Returns the least upper bound of {@code tm1} and {@code tm2}.
     *
     * @param processingEnv the processing environment
     * @param tm1 a type
     * @param tm2 a type
     * @return the least upper bound of {@code tm1} and {@code tm2}
     */
    public static TypeMirror lub(
            ProcessingEnvironment processingEnv, TypeMirror tm1, TypeMirror tm2) {
        Type t1 = TypeAnnotationUtils.unannotatedType(tm1);
        Type t2 = TypeAnnotationUtils.unannotatedType(tm2);
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) processingEnv;
        Types types = Types.instance(javacEnv.getContext());

        // A type variable is a subtype of its upper bound, but javac's Types#isSubtype compares
        // with the lower bound of a captured type variable instead.  So for a type variable whose
        // upper bound is a captured type variable with a lower bound, such as the capture of
        // `? super Integer`, Types#lub yields an intersection of the two type variables.
        if (hasUpperBound(t1, t2, types)) {
            return t2;
        }
        if (hasUpperBound(t2, t1, types)) {
            return t1;
        }
        return types.lub(t1, t2);
    }

    /**
     * Returns true if {@code type} is a type variable that has the type variable {@code bound} as
     * its upper bound, directly or through the upper bounds of other type variables.
     *
     * @param type a type
     * @param bound a type
     * @param types the javac types utilities
     * @return true if {@code type} is a type variable that is bounded by the type variable {@code
     *     bound}
     */
    private static boolean hasUpperBound(Type type, Type bound, Types types) {
        if (bound.getKind() != TypeKind.TYPEVAR) {
            return false;
        }
        while (type.getKind() == TypeKind.TYPEVAR) {
            type = type.getUpperBound();
            if (types.isSameType(type, bound)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the greatest lower bound of {@code tm1} and {@code tm2}.
     *
     * @param processingEnv the processing environment
     * @param tm1 a type
     * @param tm2 a type
     * @return the greatest lower bound of {@code tm1} and {@code tm2}
     */
    public static TypeMirror glb(
            ProcessingEnvironment processingEnv, TypeMirror tm1, TypeMirror tm2) {
        Type t1 = TypeAnnotationUtils.unannotatedType(tm1);
        Type t2 = TypeAnnotationUtils.unannotatedType(tm2);
        JavacProcessingEnvironment javacEnv = (JavacProcessingEnvironment) processingEnv;
        Types types = Types.instance(javacEnv.getContext());

        return types.glb(t1, t2);
    }

    /**
     * If a mapping, theta, for {@code invocation} doesn't exist create it by:
     *
     * <p>Creates inference variables for the type parameters to {@code methodType} for a particular
     * {@code invocation}. Initializes the bounds of the variables. Returns a mapping from type
     * variables to newly created variables.
     *
     * <p>Otherwise, returns the previously created mapping.
     *
     * @param invocation method or constructor invocation
     * @param methodType type of generic method
     * @param context Java8InferenceContext
     * @return a mapping of the type variables of {@code methodType} to inference variables
     */
    public Theta createThetaForInvocation(
            ExpressionTree invocation, InvocationType methodType, Java8InferenceContext context) {
        return createThetaForInvocation(
                invocation, methodType.getAnnotatedTypeVariables(), context);
    }

    /**
     * Creates or returns the cached mapping of the type variables of an invocation to inference
     * variables.
     *
     * @param invocation method or constructor invocation
     * @param typeVariables type variables of the invoked method or constructor
     * @param context inference context
     * @return a mapping of the type variables to inference variables
     */
    public Theta createThetaForInvocation(
            ExpressionTree invocation,
            List<? extends AnnotatedTypeVariable> typeVariables,
            Java8InferenceContext context) {
        Theta cached = context.maps.get(invocation);
        if (cached != null) {
            return cached;
        }
        Theta map = new Theta();

        // Create inference variables for the type parameters to methodType

        for (AnnotatedTypeVariable pl : typeVariables) {
            @SuppressWarnings("interning:interned.object.creation")
            Variable al =
                    new @Interned Variable(pl, pl.getUnderlyingType(), invocation, context, map);
            map.put(pl.getUnderlyingType(), al);
        }
        if (TreeUtils.isDiamondTree(invocation)) {
            // If the invocation is a diamondTree, such as new List<>(...), then create variables
            // for the class type parameters, too.
            Element classEle =
                    ElementUtils.enclosingTypeElement(
                            TreeUtils.elementFromUse((NewClassTree) invocation));
            if (ElementUtils.isAnonymous(classEle)) {
                classEle =
                        ((DeclaredType)
                                        TreeUtils.typeOf(
                                                ((NewClassTree) invocation).getIdentifier()))
                                .asElement();
            }
            DeclaredType classTypeMirror = (DeclaredType) classEle.asType();

            AnnotatedDeclaredType classType =
                    (AnnotatedDeclaredType) typeFactory.getAnnotatedType(classEle);

            Iterator<AnnotatedTypeMirror> iter = classType.getTypeArguments().iterator();

            for (TypeMirror typeMirror : classTypeMirror.getTypeArguments()) {
                if (typeMirror.getKind() != TypeKind.TYPEVAR) {
                    throw new BugInCF("Expected type variable, found: %s", typeMirror);
                }
                TypeVariable pl = (TypeVariable) typeMirror;
                AnnotatedTypeVariable atv = (AnnotatedTypeVariable) iter.next();
                @SuppressWarnings("interning:interned.object.creation")
                Variable al = new @Interned Variable(atv, pl, invocation, context, map);
                map.put(pl, al);
            }
        }

        // Initialize variable bounds.
        for (Variable v : map.values()) {
            v.initialBounds(map);
        }
        context.maps.put(invocation, map);
        return map;
    }

    /**
     * If a mapping, theta, for {@code memRef} doesn't exist create it by:
     *
     * <p>Creates inference variables for the type parameters to {@code compileTimeDecl} for a
     * particular method reference. Initializes the bounds of the variables. Returns a mapping from
     * type variables to newly created variables.
     *
     * <p>Otherwise, returns the previously created mapping.
     *
     * @param memRef method reference tree
     * @param compileTimeDecl type of generic method
     * @param context Java8InferenceContext
     * @return a mapping of the type variables of {@code compileTimeDecl} to inference variables
     */
    public Theta createThetaForMethodReference(
            MemberReferenceTree memRef,
            InvocationType compileTimeDecl,
            Java8InferenceContext context) {
        Theta cached = context.maps.get(memRef);
        if (cached != null) {
            return cached;
        }

        Theta map = new Theta();
        TypeMirror preColonTreeType = TreeUtils.typeOf(memRef.getQualifierExpression());
        if (TreeUtils.isDiamondMemberReference(memRef)
                || TreeUtils.isLikeDiamondMemberReference(memRef)) {
            // If memRef is a constructor or method of a generic class whose type arguments are
            // not specified, such as HashSet::new or HashSet::put, then add variables for the type
            // arguments of the class.
            TypeElement classEle = (TypeElement) ((Type) preColonTreeType).asElement();
            AnnotatedDeclaredType classType = typeFactory.getAnnotatedType(classEle);

            // For a member type of a raw type, such as Outer.Inner::m, the type parameters of the
            // enclosing types need variables, too. For a constructor reference, such as
            // Inner::new, the enclosing instance determines the type arguments of the enclosing
            // types, so they are not inferred.
            boolean inferEnclosingTypes = TreeUtils.isLikeDiamondMemberReference(memRef);
            for (AnnotatedDeclaredType type = classType;
                    type != null;
                    type = inferEnclosingTypes ? type.getEnclosingType() : null) {
                for (AnnotatedTypeMirror typeArg : type.getTypeArguments()) {
                    AnnotatedTypeVariable atv = (AnnotatedTypeVariable) typeArg;
                    TypeVariable pl = atv.getUnderlyingType();
                    @SuppressWarnings("interning:interned.object.creation")
                    Variable al = new @Interned Variable(atv, pl, memRef, context, map);
                    map.put(pl, al);
                }
            }
        }

        // Create inference variables for the type parameters to compileTypeDecl
        if (memRef.getTypeArguments() == null && compileTimeDecl.hasTypeVariables()) {
            Iterator<? extends AnnotatedTypeVariable> iter1 =
                    compileTimeDecl.getAnnotatedTypeVariables().iterator();
            for (TypeVariable pl : compileTimeDecl.getTypeVariables()) {
                @SuppressWarnings("interning:interned.object.creation")
                Variable al = new @Interned Variable(iter1.next(), pl, memRef, context, map);
                map.put(pl, al);
            }
        }
        for (Variable v : map.values()) {
            v.initialBounds(map);
        }
        context.maps.put(memRef, map);
        return map;
    }

    /**
     * If a mapping, theta, for {@code lambda} doesn't exist create it by:
     *
     * <p>Creates inference variables for the type parameters to the functional inference of the
     * lambda. Initializes the bounds of the variables. Returns a mapping from type variables to
     * newly created variables.
     *
     * <p>Otherwise, returns the previously created mapping.
     *
     * @param lambda lambda expression tree
     * @param functionalInterface functional interface of the lambda
     * @return a mapping of the type variables of {@code compileTimeDecl} to inference variables
     */
    public Theta createThetaForLambda(
            LambdaExpressionTree lambda, AbstractType functionalInterface) {
        Theta cached = context.maps.get(lambda);
        if (cached != null) {
            return cached;
        }
        TypeElement typeEle =
                (TypeElement) ((DeclaredType) functionalInterface.getJavaType()).asElement();
        AnnotatedDeclaredType classType = typeFactory.getAnnotatedType(typeEle);

        Iterator<AnnotatedTypeMirror> iter = classType.getTypeArguments().iterator();
        Theta map = new Theta();
        for (TypeParameterElement param : typeEle.getTypeParameters()) {
            TypeVariable typeVar = (TypeVariable) param.asType();
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) iter.next();
            @SuppressWarnings("interning:interned.object.creation")
            Variable ai = new @Interned Variable(atv, typeVar, lambda, context, map);
            map.put(typeVar, ai);
        }
        for (Variable v : map.values()) {
            v.initialBounds(map);
        }
        context.maps.put(lambda, map);
        return map;
    }

    /**
     * Creates capture variables for variables introduced by a capture bounds. The new variables
     * correspond to the type parameters of {@code capturedType}.
     *
     * @param tree invocation tree that created the capture bound
     * @param capturedType type that should be captured
     * @param capturedTypeArgs the type arguments of {@code capturedType}
     * @return a mapping of the type variables of {@code capturedType} to capture inference
     *     variables
     */
    public Theta createThetaForCapture(
            ExpressionTree tree, AbstractType capturedType, List<AbstractType> capturedTypeArgs) {
        // Don't save this theta, because there is also a noncapture theta for this tree.
        DeclaredType underlying = (DeclaredType) capturedType.getJavaType();
        TypeElement ele = TypesUtils.getTypeElement(underlying);
        AnnotatedDeclaredType classType = typeFactory.getAnnotatedType(ele);
        Iterator<AnnotatedTypeMirror> iter = classType.getTypeArguments().iterator();
        Iterator<AbstractType> typeArgs = capturedTypeArgs.iterator();
        Theta map = new Theta();
        for (TypeParameterElement pEle : ele.getTypeParameters()) {
            TypeVariable pl = (TypeVariable) pEle.asType();
            AnnotatedTypeVariable atv = (AnnotatedTypeVariable) iter.next();
            AbstractType typeArg = typeArgs.next();
            @SuppressWarnings("interning:interned.object.creation")
            CaptureVariable al =
                    new @Interned CaptureVariable(
                            atv,
                            pl,
                            tree,
                            context,
                            map,
                            typeArg.getTypeKind() == TypeKind.WILDCARD ? typeArg : null);
            map.put(pl, al);
        }
        for (Variable v : map.values()) {
            v.initialBounds(map);
        }
        return map;
    }

    /**
     * Returns the type of the method or constructor invocation adapted to its arguments. This type
     * may include inference variables.
     *
     * <p>For a method invocation, the polymorphic qualifiers of the method are resolved as
     * described in {@link #resolvePolyQualifiers(MethodInvocationTree, AnnotatedExecutableType)}.
     *
     * @param invocation method or constructor invocation
     * @return the type of the method or constructor invocation adapted to its arguments
     */
    public InvocationType getTypeOfMethodAdaptedToUse(ExpressionTree invocation) {
        AnnotatedExecutableType executableType;
        if (invocation instanceof MethodInvocationTree) {
            executableType =
                    typeFactory.methodFromUseWithoutTypeArgInference(
                                    (MethodInvocationTree) invocation)
                            .executableType;
            resolvePolyQualifiers((MethodInvocationTree) invocation, executableType);
        } else {
            executableType = constructorTypeForInference(typeFactory, (NewClassTree) invocation);
        }
        ExecutableType javaType = getTypeOfMethodAdaptedToUse(invocation, context);
        if (javaType.getTypeVariables().isEmpty() && !executableType.getTypeVariables().isEmpty()) {
            // javac considers the receiver raw, so its type of the method is the erasure and has
            // no type parameters, but the annotated type of the receiver is not raw and the
            // annotated method type is generic. This is so for a receiver whose enclosing type
            // is a type variable, as u.new Inner() for <U extends Outer<String>>. Use the Java
            // type that corresponds to the annotated method type, as for an invocation that is
            // not nested in another one.
            javaType = executableType.getUnderlyingType();
        }
        return new InvocationType(executableType, javaType, invocation, context);
    }

    /**
     * Returns a short description of {@code invocation} for the history of a constraint. Unlike
     * {@code invocation.toString()}, it does not print an anonymous class body or a lambda
     * argument, which can be large, and it is built eagerly for every constraint.
     *
     * @param invocation a method or constructor invocation
     * @return a short description of {@code invocation}
     */
    public static String describe(ExpressionTree invocation) {
        if (invocation instanceof MethodInvocationTree) {
            return ((MethodInvocationTree) invocation).getMethodSelect() + "(...)";
        } else if (invocation instanceof NewClassTree) {
            return "new " + ((NewClassTree) invocation).getIdentifier() + "(...)";
        }
        return invocation.toString();
    }

    /**
     * Returns true if {@code expression} is a poly expression (JLS 15.2). Unlike {@link
     * TreeUtils#isPolyExpression(ExpressionTree)}, this is also true for an anonymous class created
     * with a diamond, as in {@code new C<>(args) {...}}, which is a poly expression (JLS 15.9) that
     * javac marks as standalone once it has attributed the anonymous class.
     *
     * @param expression an expression
     * @return true if {@code expression} is a poly expression
     */
    public static boolean isPolyExpression(ExpressionTree expression) {
        ExpressionTree e = TreeUtils.withoutParens(expression);
        if (e instanceof NewClassTree && TreeUtils.isAnonymousDiamondTree((NewClassTree) e)) {
            return true;
        }
        return TreeUtils.isPolyExpression(expression);
    }

    /**
     * Returns the type of the constructor that {@code newClassTree} invokes, before type argument
     * inference. For an anonymous class created with a diamond, {@code new C<>(args) {...}}, this
     * is the type of the super constructor as a member of the generic superclass, because the type
     * arguments of the superclass are inferred as for {@code new C<>(args)} (JLS 15.9.3).
     *
     * @param typeFactory the type factory
     * @param newClassTree a constructor invocation
     * @return the type of the invoked constructor, before type argument inference
     */
    private static AnnotatedExecutableType constructorTypeForInference(
            AnnotatedTypeFactory typeFactory, NewClassTree newClassTree) {
        if (TreeUtils.isAnonymousDiamondTree(newClassTree)) {
            return typeFactory.getAnonymousDiamondSuperConstructor(newClassTree);
        }
        return typeFactory.constructorFromUseWithoutTypeArgInference(newClassTree).executableType;
    }

    /**
     * Resolves the polymorphic qualifiers of {@code methodType}, the type of {@code
     * methodInvocation} before type-argument inference, against the receiver and the arguments of
     * {@code methodInvocation}. The annotated type {@code methodType} is side-effected.
     *
     * <p>This is the same resolution that {@link AnnotatedTypeFactory#methodFromUse} performs when
     * it computes the type of {@code methodInvocation} itself. {@link
     * AnnotatedTypeFactory#methodFromUseWithoutTypeArgInference} does not perform it, so without
     * this method a polymorphic qualifier on the return type of a method invocation nested in the
     * current inference problem (for example, {@code list.stream().map(f)} as an argument or a
     * lambda's returned expression) reaches the solver as if it were a concrete qualifier and
     * becomes part of the inferred type arguments of the enclosing invocation.
     *
     * <p>Resolution is skipped if an argument whose formal parameter type contains a polymorphic
     * qualifier is a poly expression: the type of such an argument depends on the inference problem
     * that is being solved, so it cannot yet be used to instantiate a polymorphic qualifier. The
     * receiver of a method invocation is never a poly expression.
     *
     * <p>Before resolving, this method creates the inference variables of {@code methodInvocation}
     * (see {@link #createThetaForInvocation}), which marks the inference of {@code
     * methodInvocation} as part of the current inference problem. Computing the type of an argument
     * may require the type of {@code methodInvocation} -- for example, a new array argument takes
     * its component qualifiers from its formal parameter type -- and {@link
     * org.checkerframework.framework.util.typeinference8.DefaultTypeArgumentInference} must then
     * not start a separate inference problem for {@code methodInvocation}.
     *
     * @param methodInvocation a method invocation
     * @param methodType the type of {@code methodInvocation} before type-argument inference; its
     *     annotated type is side-effected
     */
    private void resolvePolyQualifiers(
            MethodInvocationTree methodInvocation, AnnotatedExecutableType methodType) {
        if (!(typeFactory instanceof GenericAnnotatedTypeFactory)) {
            return;
        }
        QualifierPolymorphism poly =
                ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) typeFactory).getQualifierPolymorphism();
        if (!poly.hasPolymorphicQualifiers(methodType)) {
            return;
        }
        List<? extends ExpressionTree> args = methodInvocation.getArguments();
        List<AnnotatedTypeMirror> params = methodType.getParameterTypes();
        if (params.isEmpty() && !args.isEmpty()) {
            return;
        }
        boolean isVarargs = TreeUtils.isVarargsCall(methodInvocation);
        for (int i = 0; i < args.size(); i++) {
            // In a variable-arity invocation, the last formal parameter, an array type, is the
            // formal parameter of each trailing argument.  (AnnotatedTypes.adaptParameters is not
            // used because it may compute the type of an argument, which might be a poly
            // expression.)
            AnnotatedTypeMirror param =
                    isVarargs
                            ? params.get(Math.min(i, params.size() - 1))
                            : (i < params.size() ? params.get(i) : null);
            if (param != null
                    && isPolyExpression(args.get(i))
                    && poly.hasPolymorphicQualifiers(param)) {
                return;
            }
        }
        createThetaForInvocation(methodInvocation, methodType.getTypeVariables(), context);
        poly.resolve(methodInvocation, methodType);
    }

    /**
     * Returns the compile-time declaration of the method reference that is the method to which the
     * expression refers. See <a
     * href="https://docs.oracle.com/javase/specs/jls/se11/html/jls-15.html#jls-15.13.1">JLS section
     * 15.13.1</a> for a complete definition.
     *
     * <p>The type of a member reference is a functional interface. The function type of a member
     * reference is the type of the single abstract method declared by the functional interface. The
     * compile-time declaration type is the type of the actual method referenced by the method
     * reference, i.e. the method that is actually being referenced.
     *
     * <p>For example,
     *
     * <pre>{@code
     * static class MyClass {
     *   String field;
     *   public static int compareByField(MyClass a, MyClass b) { ... }
     * }
     * Comparator<MyClass> func = MyClass::compareByField;
     * }</pre>
     *
     * <p>The function type is {@code compare(Comparator<MyClass> this, MyClass o1, MyClass o2)}
     * where as the compile-time declaration type is {@code compareByField(MyClass a, MyClass b)}.
     *
     * @param memRef method reference tree
     * @return the compile-time declaration of the method reference
     */
    public final InvocationType compileTimeDeclarationType(MemberReferenceTree memRef) {
        return compileTimeDeclarationType(memRef, null);
    }

    /**
     * Same as {@link #compileTimeDeclarationType(MemberReferenceTree)}, but the polymorphic
     * qualifiers of the compile-time declaration are resolved against the function type of {@code
     * target}, the target type of the method reference.
     *
     * @param memRef method reference tree
     * @param target the target type of {@code memRef}, or null if it is not known
     * @return the compile-time declaration of the method reference
     */
    public final InvocationType compileTimeDeclarationType(
            MemberReferenceTree memRef, @Nullable AbstractType target) {
        // The tree before :: is an expression or type use.
        final ExpressionTree preColonTree = memRef.getQualifierExpression();
        final MemberReferenceKind memRefKind = MemberReferenceKind.getMemberReferenceKind(memRef);
        AnnotatedTypeMirror enclosingType;

        if (memRef.getMode() == ReferenceMode.NEW
                || memRefKind == MemberReferenceKind.UNBOUND
                || memRefKind == MemberReferenceKind.STATIC) {
            // The tree before :: is a type tree.
            enclosingType = typeFactory.getAnnotatedTypeFromTypeTree(preColonTree);
            if (TreeUtils.isDiamondMemberReference(memRef)
                    || TreeUtils.isLikeDiamondMemberReference(memRef)) {
                // For a raw type, as in HashMap::new or Outer.Inner::m, the type arguments are
                // inferred, so use the declared type.
                TypeElement typeEle = TypesUtils.getTypeElement(enclosingType.getUnderlyingType());
                enclosingType = typeFactory.getAnnotatedType(typeEle);
            }
        } else { // memRefKind == MemberReferenceKind.BOUND
            // The tree before :: is an expression.
            enclosingType = typeFactory.getAnnotatedType(preColonTree);
        }

        // The ::method element, see JLS 15.13.1 Compile-Time Declaration of a Method Reference
        ExecutableElement compileTimeDeclaration =
                (ExecutableElement) TreeUtils.elementFromTree(memRef);

        // For an unbound method reference, the first parameter of the function type is a subtype
        // of ReferenceType itself (JLS 18.2.1), as FB<?> for FB<?>::m, not of its non-wildcard
        // parameterization.
        AnnotatedTypeMirror referenceType = enclosingType;
        // A raw type has no non-wildcard parameterization, and a member of a raw type has the
        // erasure of its declared type (JLS 4.8), so a raw type stays raw.
        if (enclosingType.getKind() == TypeKind.DECLARED
                && !TypesUtils.isRawOrMemberOfRaw(enclosingType.getUnderlyingType())) {
            // The type to search for the compile-time declaration is the capture of the type
            // before :: and of its enclosing types (JLS 15.13.1), so that the type of a member of
            // Cell<? super Integer> or Cell<? super Integer>.Inner mentions a captured type
            // variable, as the type of the equivalent method invocation does. makeGround then
            // substitutes the type arguments, including those of the enclosing types.
            enclosingType =
                    AbstractType.makeGround(
                            AbstractType.captureWithEnclosingTypes(
                                    (AnnotatedDeclaredType) enclosingType, context),
                            typeFactory);
        }
        // The type of the compileTimeDeclaration if it were invoked with a receiver expression
        // of type {@code type}
        AnnotatedExecutableType compileTimeType =
                typeFactory.methodFromUseWithoutTypeArgInference(
                                memRef, compileTimeDeclaration, enclosingType)
                        .executableType;

        if (target != null) {
            resolvePolyQualifiers(memRef, compileTimeType, target);
        }

        // For an unbound method reference, the first parameter of the function type is a subtype
        // of ReferenceType, not of the receiver type of compileTimeDeclaration: that method may be
        // declared in a superclass, or, for a method of an array type, in Object or javac's
        // synthetic class Array, which is not a supertype of any array type. The type keeps the
        // primary qualifiers of the non-wildcard parameterization, as the receiver check of a
        // method reference ignores those of ReferenceType.
        AnnotatedTypeMirror unboundReceiverType = null;
        if (memRefKind.isUnbound()) {
            unboundReceiverType = referenceType.shallowCopy();
            unboundReceiverType.replaceAnnotations(enclosingType.getAnnotations());
        }

        return new InvocationType(
                compileTimeType,
                compileTimeType.getUnderlyingType(),
                unboundReceiverType,
                memRef,
                context);
    }

    /**
     * Resolves the polymorphic qualifiers of {@code compileTimeType}, the type of the compile-time
     * declaration of a method reference, using the parameter types of the function type of {@code
     * target}, the target type of that method reference. {@code compileTimeType} is side-effected.
     *
     * <p>This is the same resolution that {@code BaseTypeVisitor.checkMethodReferenceAsOverride}
     * performs on the method reference after inference. Performing it before the inference
     * constraints are built keeps a polymorphic qualifier from reaching the solver as a concrete
     * qualifier, which would make an otherwise-satisfiable inference problem unsatisfiable.
     *
     * <p>As there, the polymorphic qualifiers are instantiated from the parameter types of the
     * function type and, for a constructor reference, from the annotations written on the
     * constructed type, as {@code @A} in {@code @A C::new}.
     *
     * <p>Resolution is skipped unless every parameter type of the function type is a proper type:
     * an inference variable does not yet have a qualifier with which to instantiate a polymorphic
     * qualifier.
     *
     * @param memRef the method reference
     * @param compileTimeType the type of the compile-time declaration of a method reference; it is
     *     side-effected
     * @param target the target type of the method reference
     */
    private void resolvePolyQualifiers(
            MemberReferenceTree memRef,
            AnnotatedExecutableType compileTimeType,
            AbstractType target) {
        if (!(typeFactory instanceof GenericAnnotatedTypeFactory)) {
            return;
        }
        QualifierPolymorphism poly =
                ((GenericAnnotatedTypeFactory<?, ?, ?, ?>) typeFactory).getQualifierPolymorphism();
        if (!poly.hasPolymorphicQualifiers(compileTimeType)) {
            return;
        }
        List<AbstractType> functionTypeParams = target.getFunctionTypeParameterTypes();
        if (functionTypeParams == null) {
            // The target type is not a functional interface type.
            return;
        }
        for (AbstractType param : functionTypeParams) {
            if (!param.isProper()) {
                return;
            }
        }
        poly.resolve(memRef, target.getFunctionType().first, compileTimeType);
    }

    /**
     * Returns the pair of {@code a} as the least upper bound of {@code a} and {@code b} and {@code
     * b} as the least upper bound of {@code a} and {@code b}.
     *
     * @param a type
     * @param b type
     * @return the pair of {@code a} as the least upper bound of {@code a} and {@code b} and *
     *     {@code b} as the least upper bound of {@code a} and {@code b}
     */
    public Pair<AbstractType, AbstractType> getParameterizedSupers(AbstractType a, AbstractType b) {
        TypeMirror aTypeMirror = a.getJavaType();
        TypeMirror bTypeMirror = b.getJavaType();
        // com.sun.tools.javac.comp.Infer#getParameterizedSupers
        TypeMirror lubResult = lub(context.env, aTypeMirror, bTypeMirror);
        if (!TypesUtils.isParameterizedType(lubResult) || lubResult.getKind() == TypeKind.ARRAY) {
            return null;
        }

        Type asSuperOfA = context.types.asSuper((Type) aTypeMirror, ((Type) lubResult).asElement());
        Type asSuperOfB = context.types.asSuper((Type) bTypeMirror, ((Type) lubResult).asElement());

        return Pair.of(a.asSuper(asSuperOfA), b.asSuper(asSuperOfB));
    }

    /**
     * Returns the type of {@code element} using the type variable to inference variable mapping,
     * {@code map}.
     *
     * @param element some element
     * @param map type parameter to inference variables to use
     * @return the type of {@code element}
     */
    public AbstractType getTypeOfElement(Element element, Theta map) {
        AnnotatedTypeMirror atm = typeFactory.getAnnotatedType(element).asUse();
        return InferenceType.create(atm, element.asType(), map, context);
    }

    /**
     * Returns the type of {@code pEle} using the type variable to inference variable mapping,
     * {@code map}.
     *
     * @param pEle some element
     * @param map type parameter to inference variables to use
     * @return the type of {@code pEle}
     */
    public AbstractType getTypeOfBound(TypeParameterElement pEle, Theta map) {
        AnnotatedTypeVariable atm = (AnnotatedTypeVariable) typeFactory.getAnnotatedType(pEle);
        return InferenceType.create(
                atm.getUpperBound(), ((TypeVariable) pEle.asType()).getUpperBound(), map, context);
    }

    /**
     * Returns the proper type for object.
     *
     * @return the proper type for object
     */
    public ProperType getObject() {
        TypeMirror objectTypeMirror =
                TypesUtils.typeFromClass(
                        Object.class, context.modelTypes, context.env.getElementUtils());
        AnnotatedTypeMirror object =
                AnnotatedTypeMirror.createType(objectTypeMirror, typeFactory, false);
        object.addMissingAnnotations(typeFactory.getQualifierHierarchy().getTopAnnotations());
        return new ProperType(object, objectTypeMirror, context);
    }

    /**
     * Returns the least upper bounds of {@code properTypes}.
     *
     * @param properTypes types to lub
     * @return the least upper bounds of {@code properTypes}
     */
    public ProperType lub(Set<ProperType> properTypes) {
        return lub(properTypes, null);
    }

    /**
     * Returns the least upper bounds of {@code properTypes}, whose Java type is {@code javaLub} if
     * it is not null.
     *
     * @param properTypes types to lub
     * @param javaLub the Java type of the least upper bound, or null to compute it with javac's
     *     least upper bound
     * @return the least upper bounds of {@code properTypes}
     */
    public ProperType lub(Set<ProperType> properTypes, @Nullable TypeMirror javaLub) {
        if (properTypes.isEmpty()) {
            return null;
        }

        TypeMirror lubTM = null;
        AnnotatedTypeMirror lubATM = null;
        boolean ignoreAnnotations = false;
        for (ProperType properType : properTypes) {
            AnnotatedTypeMirror atm = properType.getAnnotatedType();
            TypeMirror tm = properType.getJavaType();
            if (lubATM == null) {
                lubATM = atm;
                lubTM = tm;
                ignoreAnnotations = properType.ignoreAnnotations;
            } else {
                lubTM = javaLub != null ? javaLub : lub(context.env, lubTM, tm);
                AnnotatedTypeMirror annotated = properType.ignoreAnnotations ? lubATM : atm;
                lubATM = AnnotatedTypes.leastUpperBound(typeFactory, lubATM, atm, lubTM);
                if (properType.ignoreAnnotations != ignoreAnnotations) {
                    // Only the primary annotations of one type are ignored: take those of the
                    // other type.
                    lubATM.replaceAnnotations(annotated.getAnnotations());
                    ignoreAnnotations = false;
                }
            }
        }
        return new ProperType(lubATM, lubTM, context, ignoreAnnotations);
    }

    /**
     * Returns the greatest lower bound of {@code abstractTypes}.
     *
     * @param abstractTypes types to glb
     * @return the greatest upper bounds of {@code abstractTypes}
     */
    public AbstractType glb(Set<AbstractType> abstractTypes) {
        AbstractType ti = null;
        for (AbstractType liProperType : abstractTypes) {
            AbstractType li = liProperType;
            if (ti == null) {
                ti = li;
            } else {
                ti = glb(ti, li);
            }
        }
        return ti;
    }

    /**
     * Returns the greatest lower bound of {@code a} and {@code b}.
     *
     * <p>javac's greatest lower bound ({@code Types#glbFlattened}) can drop a captured type
     * variable with a lower bound, such as the capture of {@code ? super T}: if the other type is a
     * subtype of the captured type variable, or if there is no intersection of the two types, as
     * for two types that are not interfaces. Then the result is the greatest lower bound with the
     * lower bound of the captured type variable instead, whose annotations a subtype of the
     * captured type variable must have.
     *
     * @param a type to glb
     * @param b type to glb
     * @return the greatest lower bound of {@code a} and {@code b}
     */
    public AbstractType glb(AbstractType a, AbstractType b) {
        Type aJavaType = (Type) a.getJavaType();
        Type bJavaType = (Type) b.getJavaType();
        TypeMirror glb = TypesUtils.greatestLowerBound(aJavaType, bJavaType, context.env);
        if (glb.getKind() != TypeKind.ERROR) {
            AbstractType aLower = lowerBoundsOfDroppedCaptures(a, glb);
            AbstractType bLower = lowerBoundsOfDroppedCaptures(b, glb);
            if (aLower != null || bLower != null) {
                // javac computed glb from the lower bounds of the captured type variables, so
                // the annotated type must be computed from them, too.
                return glb(aLower != null ? aLower : a, bLower != null ? bLower : b);
            }
        }

        AnnotatedTypeMirror aAtm = a.getAnnotatedType();
        AnnotatedTypeMirror bAtm = b.getAnnotatedType();
        AnnotatedTypeMirror glbATM = AnnotatedTypes.annotatedGLB(typeFactory, aAtm, bAtm);
        if (a.ignoreAnnotations != b.ignoreAnnotations) {
            if (a.ignoreAnnotations) {
                glbATM.replaceAnnotations(bAtm.getAnnotations());
            } else {
                glbATM.replaceAnnotations(aAtm.getAnnotations());
            }
        }
        // annotatedGLB need not return a subtype of a type variable without a primary annotation.
        if (!a.ignoreAnnotations) {
            glbATM = glbBelowTypeVariable(glbATM, aAtm, b);
        }
        if (!b.ignoreAnnotations) {
            glbATM = glbBelowTypeVariable(glbATM, bAtm, a);
        }
        if (context.types.isSameType(aJavaType, (Type) glb)) {
            return a.create(glbATM, glb, false);
        }

        if (context.types.isSameType(bJavaType, (Type) glb)) {
            return b.create(glbATM, glb, false);
        }

        if (a.isInferenceType()) {
            return a.create(glbATM, glb, false);
        } else if (b.isInferenceType()) {
            return b.create(glbATM, glb, false);
        }

        assert a.isProper() && b.isProper();
        return new ProperType(glbATM, glb, context, a.ignoreAnnotations && b.ignoreAnnotations);
    }

    /**
     * Returns {@code glb}, or a subtype of it that is also a subtype of {@code bound}, if {@code
     * glb} is a use of a type variable with a primary annotation that is not a subtype of the type
     * variable {@code bound}.
     *
     * <p>{@link AnnotatedTypes#annotatedGLB} gives the greatest lower bound of {@code @Nullable U}
     * and {@code T}, where {@code U extends T}, a primary annotation: the greatest lower bound of
     * {@code @Nullable} and the annotation on the upper bound of {@code T}. The result,
     * {@code @Nullable U} for {@code T extends @Nullable Object}, is not a subtype of {@code T}, so
     * an inference variable that is instantiated to it does not satisfy its upper bound {@code T}.
     *
     * <p>The type variable as declared, without a primary annotation, is the greatest lower bound
     * if it is a subtype of both types: {@code U} for {@code @Nullable U} and {@code T}, and {@code
     * T} for {@code @Nullable T} and {@code T}. Otherwise, the result is {@code glb} with its
     * primary annotations lowered to the annotations on the lower bound of {@code bound}.
     *
     * @param glb the annotated greatest lower bound of {@code bound} and {@code other}
     * @param bound one of the two types whose greatest lower bound is {@code glb}; its annotations
     *     are not ignored
     * @param other the other of the two types
     * @return {@code glb}, or a subtype of {@code glb} that is a subtype of {@code bound}
     */
    private AnnotatedTypeMirror glbBelowTypeVariable(
            AnnotatedTypeMirror glb, AnnotatedTypeMirror bound, AbstractType other) {
        if (glb.getKind() != TypeKind.TYPEVAR
                || bound.getKind() != TypeKind.TYPEVAR
                || glb.getAnnotations().isEmpty()) {
            return glb;
        }
        TypeHierarchy typeHierarchy = typeFactory.getTypeHierarchy();
        if (typeHierarchy.isSubtype(glb, bound)) {
            return glb;
        }

        TypeVariable glbJavaType = (TypeVariable) glb.getUnderlyingType();
        AnnotatedTypeMirror declared = null;
        if (context.types.isSameType((Type) glbJavaType, (Type) bound.getUnderlyingType())) {
            declared = bound;
        } else if (!TypesUtils.isCapturedTypeVariable(glbJavaType)) {
            declared = typeFactory.getAnnotatedType(glbJavaType.asElement()).asUse();
        }
        if (declared != null
                && typeHierarchy.isSubtype(declared, bound)
                && (other.ignoreAnnotations
                        || typeHierarchy.isSubtype(declared, other.getAnnotatedType()))) {
            return declared.deepCopy();
        }

        QualifierHierarchy qualHierarchy = typeFactory.getQualifierHierarchy();
        AnnotationMirrorSet lowerBoundAnnos =
                AnnotatedTypes.findEffectiveLowerBoundAnnotations(qualHierarchy, bound);
        AnnotatedTypeMirror result = glb.deepCopy();
        for (AnnotationMirror anno : glb.getAnnotations()) {
            AnnotationMirror lowerBoundAnno =
                    qualHierarchy.findAnnotationInSameHierarchy(lowerBoundAnnos, anno);
            if (lowerBoundAnno != null) {
                AnnotationMirror lowered =
                        qualHierarchy.greatestLowerBoundQualifiersOnly(anno, lowerBoundAnno);
                if (lowered != null) {
                    result.replaceAnnotation(lowered);
                }
            }
        }
        return result;
    }

    /**
     * Returns {@code type}, where each captured type variable with a lower bound that javac
     * replaced by that lower bound to compute {@code glb} is replaced by it, too. Such a captured
     * type variable is {@code type} itself or a bound of the intersection type {@code type}, and it
     * is not a bound of {@code glb}.
     *
     * @param type one of the types whose greatest lower bound is {@code glb}
     * @param glb javac's greatest lower bound of {@code type} and another type
     * @return {@code type} with the lower bounds of the captured type variables that are not in
     *     {@code glb}, or null if there are none
     */
    private @Nullable AbstractType lowerBoundsOfDroppedCaptures(AbstractType type, TypeMirror glb) {
        switch (type.getTypeKind()) {
            case TYPEVAR:
                if (TypesUtils.isCapturedTypeVariable(type.getJavaType())
                        && type.isLowerBoundTypeVariable()
                        && !isTypeOrIntersectionBound(type.getJavaType(), glb)) {
                    return type.getTypeVarLowerBound();
                }
                return null;
            case INTERSECTION:
                Set<AbstractType> newBounds = new LinkedHashSet<>();
                boolean changed = false;
                for (AbstractType bound : type.getIntersectionBounds()) {
                    AbstractType newBound = lowerBoundsOfDroppedCaptures(bound, glb);
                    if (newBound != null) {
                        changed = true;
                        newBounds.add(newBound);
                    } else {
                        newBounds.add(bound);
                    }
                }
                return changed ? glb(newBounds) : null;
            default:
                return null;
        }
    }

    /**
     * Returns true if {@code type} is {@code other} or one of the bounds of the intersection type
     * {@code other}.
     *
     * @param type a type
     * @param other a type
     * @return true if {@code type} is {@code other} or one of the bounds of the intersection type
     *     {@code other}
     */
    private boolean isTypeOrIntersectionBound(TypeMirror type, TypeMirror other) {
        if (other.getKind() == TypeKind.INTERSECTION) {
            for (TypeMirror bound : ((IntersectionType) other).getBounds()) {
                if (context.modelTypes.isSameType(type, bound)) {
                    return true;
                }
            }
            return false;
        }
        return context.modelTypes.isSameType(type, other);
    }

    /**
     * Returns the proper type for RuntimeException.
     *
     * @return the proper type for RuntimeException
     */
    public ProperType getRuntimeException() {
        AnnotatedTypeMirror runtimeEx = typeFactory.getAnnotatedType(RuntimeException.class);
        runtimeEx.addMissingAnnotations(typeFactory.getQualifierHierarchy().getTopAnnotations());
        return new ProperType(runtimeEx, context.runtimeEx, context);
    }

    /**
     * Creates and returns the set of checked exception constraints for the given lambda or method
     * reference.
     *
     * @param expression a lambda or method reference expression
     * @param targetType the target type of {@code expression}
     * @param map theta
     * @return the set of checked exception constraints for the given lambda or method reference
     */
    public ConstraintSet getCheckedExceptionConstraints(
            ExpressionTree expression, AbstractType targetType, Theta map) {
        ConstraintSet constraintSet = new ConstraintSet();
        ExecutableElement ele = TreeUtils.findFunction(expression, context.env);
        // The types in the function type's throws clause that are not proper types.
        List<UseOfVariable> es = new ArrayList<>();
        List<ProperType> properTypes = new ArrayList<>();

        AnnotatedExecutableType functionType =
                AnnotatedTypes.asMemberOf(
                        context.modelTypes,
                        context.typeFactory,
                        targetType.getAnnotatedType(),
                        ele);
        // Use the thrown types of the function type, in which the type arguments of the target
        // type are substituted, together with their own underlying types. The declared thrown
        // types of the function's method may differ: for a target type ThrowingSupplier<Exception>
        // of an interface that declares `String get() throws E`, the function type throws
        // Exception, a class type, where the method declares the type variable E. A pair of a
        // type variable and a class type made InferenceType.create cast the class type to a type
        // variable.
        for (AnnotatedTypeMirror thrownAtm : functionType.getThrownTypes()) {
            AbstractType ei =
                    InferenceType.create(thrownAtm, thrownAtm.getUnderlyingType(), map, context);
            if (ei.isProper()) {
                properTypes.add((ProperType) ei);
            } else {
                UseOfVariable varEi = (UseOfVariable) ei;
                if (varEi.getVariable().getInstantiation() != null) {
                    properTypes.add(varEi.getVariable().getInstantiation());
                } else {
                    es.add((UseOfVariable) ei);
                }
            }
        }
        if (es.isEmpty()) {
            return ConstraintSet.TRUE;
        }
        // JLS 18.2.5: each ei that is not a proper type gets the bound "throws ei", even if the
        // lambda or method reference throws no checked exception, so that ei resolves to
        // RuntimeException if nothing else constrains it.
        for (UseOfVariable ei : es) {
            ei.setHasThrowsBound(true);
        }
        List<? extends AnnotatedTypeMirror> thrownTypes;
        List<? extends TypeMirror> thrownTypeMirrors;
        if (expression instanceof LambdaExpressionTree) {
            thrownTypes =
                    CheckedExceptionsUtil.thrownCheckedExceptionsATM(
                            (LambdaExpressionTree) expression, context);
            // Use the underlying types of thrownTypes, so that the two lists correspond. These are
            // the thrown types after type argument inference, not the declared thrown types of a
            // method invocation in the body: a thrown type variable may be checked as declared,
            // but inferred to be RuntimeException.
            List<TypeMirror> underlyingTypes = new ArrayList<>(thrownTypes.size());
            for (AnnotatedTypeMirror thrownType : thrownTypes) {
                underlyingTypes.add(thrownType.getUnderlyingType());
            }
            thrownTypeMirrors = underlyingTypes;
        } else {
            // JLS 18.2.5: the checked exceptions that the compile-time declaration of the method
            // reference can throw, not those of the function type of its target.
            List<AnnotatedTypeMirror> checked = new ArrayList<>();
            List<TypeMirror> underlyingTypes = new ArrayList<>();
            ExecutableElement declaration =
                    (ExecutableElement) TreeUtils.elementFromTree((MemberReferenceTree) expression);
            for (AnnotatedTypeMirror thrownType :
                    compileTimeDeclarationType((MemberReferenceTree) expression, targetType)
                            .getAnnotatedType()
                            .getThrownTypes()) {
                TypeMirror underlying = thrownType.getUnderlyingType();
                // The type arguments that a generic method reference infers are not known here,
                // so a thrown type variable of the method is skipped, as if it were inferred to
                // be RuntimeException, which it is if nothing else constrains it (JLS 18.4).
                if (underlying.getKind() == TypeKind.TYPEVAR
                        && declaration
                                .getTypeParameters()
                                .contains(((TypeVariable) underlying).asElement())) {
                    continue;
                }
                if (!context.env.getTypeUtils().isSubtype(underlying, context.runtimeEx)
                        && !context.env.getTypeUtils().isSubtype(underlying, context.error)) {
                    checked.add(thrownType);
                    underlyingTypes.add(underlying);
                }
            }
            thrownTypes = checked;
            thrownTypeMirrors = underlyingTypes;
        }

        Iterator<? extends AnnotatedTypeMirror> iter2 = thrownTypes.iterator();
        for (TypeMirror xi : thrownTypeMirrors) {
            AnnotatedTypeMirror xiAtm = iter2.next();
            boolean isSubtypeOfProper = false;
            for (ProperType properType : properTypes) {
                if (context.env.getTypeUtils().isSubtype(xi, properType.getJavaType())) {
                    isSubtypeOfProper = true;
                }
            }
            if (!isSubtypeOfProper) {
                for (UseOfVariable ei : es) {
                    constraintSet.add(
                            new Typing(
                                    "Exception constraint for %s" + expression,
                                    new ProperType(xiAtm, xi, context),
                                    ei,
                                    TypeConstraint.Kind.SUBTYPE));
                }
            }
        }

        return constraintSet;
    }

    /**
     * Creates a wildcard using the upper and lower bounds provided.
     *
     * @param lowerBound a proper type or null
     * @param upperBound an abstract type or null
     * @return a wildcard with the provided upper and lower bounds
     */
    public ProperType createWildcard(ProperType lowerBound, AbstractType upperBound) {
        TypeMirror wildcard =
                TypesUtils.createWildcard(
                        lowerBound == null ? null : lowerBound.getJavaType(),
                        upperBound == null ? null : upperBound.getJavaType(),
                        context.env.getTypeUtils());
        AnnotatedWildcardType wildcardAtm =
                (AnnotatedWildcardType)
                        AnnotatedTypeMirror.createType(wildcard, typeFactory, false);
        if (lowerBound != null) {
            wildcardAtm.setSuperBound(lowerBound.getAnnotatedType());
        }
        if (upperBound != null) {
            wildcardAtm.setExtendsBound(upperBound.getAnnotatedType());
        }
        return new ProperType(wildcardAtm, wildcard, context);
    }

    /**
     * Creates a fresh type variable using the upper and lower bounds provided.
     *
     * @param lowerBound a proper type or null
     * @param lowerBoundAnnos annotations to use if {@code lowerBound} is null
     * @param upperBound an abstract type or null
     * @param upperBoundAnnos annotations to use if {@code upperBound} is null
     * @return a fresh type variable with the provided upper and lower bounds
     */
    public AbstractType createFreshTypeVariable(
            ProperType lowerBound,
            Set<? extends AnnotationMirror> lowerBoundAnnos,
            AbstractType upperBound,
            Set<? extends AnnotationMirror> upperBoundAnnos) {
        TypeMirror freshTypeVariable =
                TypesUtils.freshTypeVariable(
                        upperBound == null ? null : upperBound.getJavaType(),
                        lowerBound == null ? null : lowerBound.getJavaType(),
                        context.env);
        AnnotatedTypeVariable typeVariable =
                (AnnotatedTypeVariable)
                        AnnotatedTypeMirror.createType(freshTypeVariable, typeFactory, false);
        // Initialize bounds.
        typeVariable.getUpperBound();
        typeVariable.getLowerBound();
        if (lowerBound != null) {
            typeVariable.setLowerBound(lowerBound.getAnnotatedType());
        } else {
            typeVariable.getLowerBound().addAnnotations(lowerBoundAnnos);
        }
        if (upperBound != null) {
            typeVariable.setUpperBound(upperBound.getAnnotatedType());
        } else {
            typeVariable.getUpperBound().addAnnotations(upperBoundAnnos);
        }
        context.typeFactory.capturedTypeVarSubstitutor.substitute(
                typeVariable,
                Collections.singletonMap(typeVariable.getUnderlyingType(), typeVariable));
        return upperBound.create(typeVariable, freshTypeVariable, false);
    }

    /**
     * Returns the result of substituting {@code typeArg} for {@code typeVar} in {@code types}. Each
     * type argument is a fresh type variable; this substitution is also applied to its bounds, by
     * side effect.
     *
     * @param typeVar type variables
     * @param typeArg type arguments
     * @param types types
     * @return the result of substituting {@code typeArg} for {@code typeVar} in {@code types}
     */
    public List<AbstractType> getSubsTypeArgs(
            List<TypeVariable> typeVar, List<AbstractType> typeArg, List<Variable> types) {
        List<TypeMirror> javaTypeArgs = new ArrayList<>(typeArg.size());
        for (AbstractType inst : typeArg) {
            javaTypeArgs.add(inst.getJavaType());
        }
        // Each type argument is a fresh type variable whose bounds may refer to any of the type
        // variables, including its own (an F-bound). Make those bounds refer to the fresh type
        // variables instead, in place, so that the result is consistent with the annotated types
        // below and, for example, a fresh type variable whose bound refers to another one is a
        // subtype of it.
        TypesUtils.substituteInBounds(javaTypeArgs, typeVar, context.env);

        Map<TypeVariable, AnnotatedTypeMirror> map = new HashMap<>();

        List<AnnotatedTypeMirror> typeArgsATM = new ArrayList<>();
        // Recursive types:
        for (int i = 0; i < typeArg.size(); i++) {
            Variable ai = types.get(i);
            AbstractType inst = typeArg.get(i);
            typeArgsATM.add(inst.getAnnotatedType());
            TypeVariable typeVariableI = ai.getJavaType();
            map.put(typeVariableI, inst.getAnnotatedType());
        }

        TypeVariableSubstitutor typeVarSubstitutor = typeFactory.getTypeVarSubstitutor();
        // Substitute in the bounds of all the fresh type variables at once, so that the bounds
        // of an annotated use of one of them are its final bounds, whatever the order.
        List<AnnotatedTypeMirror> freshTypeVars = new ArrayList<>(typeArgsATM.size());
        for (AnnotatedTypeMirror type : typeArgsATM) {
            if (TypesUtils.isCapturedTypeVariable(type.getUnderlyingType())) {
                freshTypeVars.add(type);
            }
        }
        typeVarSubstitutor.substituteInBoundsWithoutCopyingTypeArguments(map, freshTypeVars);

        Iterator<TypeMirror> iter = javaTypeArgs.iterator();
        // Instantiations that refer to another variable
        List<AbstractType> subsTypeArg = new ArrayList<>();
        for (AnnotatedTypeMirror type : typeArgsATM) {
            AnnotatedTypeMirror subs;
            if (TypesUtils.isCapturedTypeVariable(type.getUnderlyingType())) {
                subs = type;
            } else {
                subs = typeVarSubstitutor.substituteWithoutCopyingTypeArguments(map, type);
            }
            subsTypeArg.add(new ProperType(subs, iter.next(), context));
        }
        return subsTypeArg;
    }
}
