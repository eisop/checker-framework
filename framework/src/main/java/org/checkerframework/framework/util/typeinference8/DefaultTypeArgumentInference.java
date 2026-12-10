package org.checkerframework.framework.util.typeinference8;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.util.typeinference8.types.ContainsInferenceVariable;
import org.checkerframework.framework.util.typeinference8.types.InferenceFactory;
import org.checkerframework.framework.util.typeinference8.types.Variable;
import org.checkerframework.framework.util.typeinference8.util.FalseBoundException;
import org.checkerframework.framework.util.typeinference8.util.InferenceBudgetExceededError;
import org.checkerframework.framework.util.typeinference8.util.Theta;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/** Implementation of type argument inference. */
public class DefaultTypeArgumentInference implements TypeArgumentInference {

    /** Current inference problem that is being solved. */
    private InvocationTypeInference java8Inference = null;

    /** Stack of all inference problems currently being solved. */
    private final ArrayDeque<InvocationTypeInference> java8InferenceStack = new ArrayDeque<>();

    /**
     * A poly expression whose type arguments are inferred as if it were not nested in another
     * expression, or null; see {@link #inferStandalone}.
     */
    private @Nullable ExpressionTree standaloneTree = null;

    /**
     * Returns the result of {@code computation}, during which the type arguments of {@code tree}
     * are inferred as if {@code tree} were not nested in another expression: without inferring the
     * invocations whose inference includes it, and without a target type.
     *
     * @param <R> the type of the result
     * @param tree a poly expression
     * @param computation the computation
     * @return the result of {@code computation}
     */
    public <R> R inferStandalone(ExpressionTree tree, Supplier<R> computation) {
        ExpressionTree previous = standaloneTree;
        standaloneTree = tree;
        try {
            return computation.get();
        } finally {
            standaloneTree = previous;
        }
    }

    /**
     * Returns true if {@link #inferStandalone} is running.
     *
     * @return true if {@link #inferStandalone} is running
     */
    public boolean isInferringStandalone() {
        return standaloneTree != null;
    }

    /** Creates a DefaultTypeArgumentInference. */
    public DefaultTypeArgumentInference() {}

    /**
     * Returns true if an inference problem is being solved. While it is, the types of the
     * expressions that are part of the problem are computed without inferring their type arguments.
     *
     * @return true if an inference problem is being solved
     */
    public boolean isInferring() {
        return java8Inference != null;
    }

    @SuppressWarnings("interning:not.interned")
    @Override
    public InferenceResult inferTypeArgs(
            AnnotatedTypeFactory typeFactory,
            ExpressionTree expressionTree,
            AnnotatedExecutableType methodType) {
        TreePath pathToExpression = typeFactory.getPath(expressionTree);

        // In order to find the type arguments for expressionTree, type arguments for outer method
        // calls may need be inferred, too.
        // So, first find the outermost tree that is required to infer the type arguments for
        // expressionTree
        ExpressionTree outerTree = outerInference(expressionTree, pathToExpression.getParentPath());
        if (standaloneTree != null && outerTree != expressionTree) {
            // Do not infer the invocations that enclose standaloneTree.
            for (TreePath p = pathToExpression;
                    p != null && p.getLeaf() != outerTree;
                    p = p.getParentPath()) {
                if (p.getLeaf() == standaloneTree) {
                    outerTree = standaloneTree;
                    break;
                }
            }
        }

        if (java8Inference != null && java8Inference.context.maps.containsKey(expressionTree)) {
            // Inference of expressionTree has started as part of the current inference problem,
            // and something it needs is asking for the type of expressionTree -- for example, the
            // context type of a new array argument in PropagationTreeAnnotator#visitNewArray.
            // Starting a separate inference here would use the current problem's uninferred type
            // variables as its target.
            return partialResult(java8Inference, expressionTree);
        }
        for (InvocationTypeInference i : java8InferenceStack) {
            if (i.getInferenceExpression() == outerTree) {
                // Inference is running and is asking for the type of the method before type
                // arguments are substituted. So don't infer any type arguments.  This happens when
                // getting the type of a lambda's returned expression.
                return partialResult(i, expressionTree);
            }
        }
        AnnotatedExecutableType outerMethodType;
        if (outerTree != expressionTree) {
            pathToExpression = typeFactory.getPath(outerTree);
            if (outerTree instanceof MemberReferenceTree) {
                outerMethodType = null;
            } else {
                outerMethodType = methodTypeWithoutTypeArgInference(typeFactory, outerTree);
            }
        } else {
            outerMethodType = methodType;
        }
        if (java8Inference != null) {
            java8InferenceStack.push(java8Inference);
        }
        try {
            java8Inference = new InvocationTypeInference(typeFactory, pathToExpression);
            java8Inference.withoutTargetType = outerTree == standaloneTree;
            if (outerTree instanceof MemberReferenceTree) {
                return java8Inference.infer((MemberReferenceTree) outerTree);
            } else {
                InferenceResult result = java8Inference.infer(outerTree, outerMethodType);
                if (!result.getResults().containsKey(expressionTree)) {
                    if (expressionTree instanceof MemberReferenceTree) {
                        java8Inference.context.pathToExpression =
                                typeFactory.getPath(expressionTree);
                        return java8Inference.infer((MemberReferenceTree) expressionTree);
                    }
                    // expressionTree is not part of the problem of outerTree (see
                    // AdditionalArgument#reduce). An invocation between the two may still have
                    // it as part of its problem, and inferring expressionTree on its own would
                    // take its target type from that invocation's method type before type
                    // argument inference. So infer the enclosing invocations first.
                    result = inferEnclosingInvocations(typeFactory, expressionTree, outerTree);
                    if (result == null) {
                        // Infer expressionTree on its own, now that the lambda parameters it
                        // uses have their types.
                        java8Inference =
                                new InvocationTypeInference(
                                        typeFactory, typeFactory.getPath(expressionTree));
                        result = java8Inference.infer(expressionTree, methodType);
                    }
                }
                return result.swapTypeVariables(methodType, expressionTree);
            }
        } catch (InferenceBudgetExceededError budget) {
            // Inference for this invocation was too expensive (see MAX_INCORPORATION_WORK). Give up
            // soundly: this is a deliberate abandonment (not a crash), so flag it as a budget
            // overflow. A distinct error is reported in BaseTypeVisitor, and the return type is
            // defaulted (as for a crash) so that checking continues soundly.
            return new InferenceResult(
                    Collections.emptyList(), false, true, false, true, budget.getMessage());
        } catch (Exception ex) {
            if (ex instanceof FalseBoundException
                    && (hasRawJavaReceiver(expressionTree) || hasRawJavaReceiver(outerTree))) {
                // javac's type of the receiver is raw or a member of a raw type, so javac erased
                // the method and inferred nothing. The annotated type of the receiver has type
                // arguments, as for u.new Inner().new Deeper().m(o) for <U extends Outer<String>>,
                // and under them the Java types of the invocation are not compatible.
                return new InferenceResult(
                        Collections.emptyList(), false, true, ex.getLocalizedMessage());
            }
            if (typeFactory
                    .getChecker()
                    .getBooleanOption("convertTypeArgInferenceCrashToWarning", true)) {
                // This should never happen, if javac infers type arguments so should the Checker
                // Framework. However, given how buggy javac inference is, this probably will, so
                // deal with it gracefully.
                return new InferenceResult(
                        Collections.emptyList(),
                        false,
                        true,
                        true,
                        "An exception occurred: " + ex.getLocalizedMessage());
            }
            throw BugInCF.addLocation(outerTree, ex);
        } finally {
            if (!java8InferenceStack.isEmpty()) {
                java8Inference = java8InferenceStack.pop();
            } else {
                java8Inference = null;
            }
        }
    }

    /**
     * Infers the type arguments of the method and constructor invocations that enclose {@code
     * expressionTree}, up to but not including {@code outerTree}, from the outermost one in, until
     * one of them has {@code expressionTree} in its inference problem. Returns the result of that
     * one, or null if there is none.
     *
     * <p>{@link #outerInference} decides from the declared type of a method whether an argument
     * needs the enclosing invocation to be inferred. The type of the method as a member of the
     * receiver type may have no type variables at all, for example when the receiver is raw (JLS
     * 4.8). The problem of such an invocation does not include its arguments, so the generic
     * invocations between it and {@code expressionTree} are inferred here, each on its own. Each
     * has a proper target type: the invocation enclosing it is {@code outerTree} or was inferred
     * already, and did not include it in its problem.
     *
     * @param typeFactory the type factory
     * @param expressionTree a method or constructor invocation
     * @param outerTree the outermost invocation whose type arguments were inferred for {@code
     *     expressionTree}, which encloses {@code expressionTree}
     * @return the result of inferring the outermost enclosing invocation whose problem includes
     *     {@code expressionTree}, or null if none does
     */
    @SuppressWarnings("interning:not.interned") // comparing trees for identity
    private @Nullable InferenceResult inferEnclosingInvocations(
            AnnotatedTypeFactory typeFactory,
            ExpressionTree expressionTree,
            ExpressionTree outerTree) {
        List<TreePath> enclosing = new ArrayList<>();
        for (TreePath path = typeFactory.getPath(expressionTree).getParentPath();
                path != null && path.getLeaf() != outerTree;
                path = path.getParentPath()) {
            if (needsTypeArgInference(path.getLeaf())) {
                enclosing.add(path);
            }
        }
        for (int i = enclosing.size() - 1; i >= 0; i--) {
            TreePath path = enclosing.get(i);
            ExpressionTree invocation = (ExpressionTree) path.getLeaf();
            java8Inference = new InvocationTypeInference(typeFactory, path);
            InferenceResult result =
                    java8Inference.infer(
                            invocation, methodTypeWithoutTypeArgInference(typeFactory, invocation));
            if (result.getResults().containsKey(expressionTree)) {
                return result;
            }
        }
        return null;
    }

    /**
     * Returns true if {@code tree} is a method or constructor invocation that has type arguments to
     * infer: it has type parameters, or is a diamond, and no explicit type arguments.
     *
     * @param tree a tree
     * @return true if {@code tree} is an invocation that has type arguments to infer
     */
    private static boolean needsTypeArgInference(Tree tree) {
        if (tree instanceof MethodInvocationTree) {
            MethodInvocationTree methodInvocation = (MethodInvocationTree) tree;
            return methodInvocation.getTypeArguments().isEmpty()
                    && !TreeUtils.elementFromUse(methodInvocation).getTypeParameters().isEmpty();
        } else if (tree instanceof NewClassTree) {
            NewClassTree newClass = (NewClassTree) tree;
            return newClass.getTypeArguments().isEmpty()
                    && (TreeUtils.isDiamondTree(newClass)
                            || !TreeUtils.elementFromUse(newClass).getTypeParameters().isEmpty());
        }
        return false;
    }

    /**
     * Returns the type of the method or constructor invoked by {@code invocation}, without
     * inferring its type arguments.
     *
     * @param typeFactory the type factory
     * @param invocation a method or constructor invocation
     * @return the type of the invoked method or constructor, before type argument inference
     */
    private static AnnotatedExecutableType methodTypeWithoutTypeArgInference(
            AnnotatedTypeFactory typeFactory, ExpressionTree invocation) {
        if (invocation instanceof MethodInvocationTree) {
            return typeFactory.methodFromUseWithoutTypeArgInference(
                            (MethodInvocationTree) invocation)
                    .executableType;
        } else if (invocation instanceof NewClassTree) {
            return typeFactory.constructorFromUseWithoutTypeArgInference((NewClassTree) invocation)
                    .executableType;
        }
        throw new BugInCF(
                "Unexpected kind of outer expression to infer type arguments: %s",
                invocation.getKind());
    }

    /**
     * Returns the type arguments of {@code expressionTree} that the running inference problem
     * {@code inference} has already instantiated, without inferring any others.
     *
     * @param inference an inference problem that is being solved
     * @param expressionTree a method invocation, constructor invocation, or method reference
     * @return the type arguments of {@code expressionTree} instantiated so far by {@code inference}
     */
    private static InferenceResult partialResult(
            InvocationTypeInference inference, ExpressionTree expressionTree) {
        Theta m = inference.context.maps.get(expressionTree);
        if (m == null) {
            return InferenceResult.emptyResult();
        }
        List<Variable> instantiated = new ArrayList<>();
        m.values()
                .forEach(var -> {
                    if (var.getInstantiation() != null) {
                        instantiated.add(var);
                    }
                });
        if (instantiated.isEmpty()) {
            return InferenceResult.emptyResult();
        }
        return new InferenceResult(instantiated, false, false, "");
    }

    /**
     * Returns the outermost tree required to find the type of {@code tree}.
     *
     * @param tree tree that may need an outer tree to find the type
     * @param parentPath path to the parent of {@code tree} or null if no such parent exists
     * @return the outermost tree required to find the type of {@code tree}
     */
    @SuppressWarnings("interning:not.interned") // Checking for exact object.
    public static ExpressionTree outerInference(
            ExpressionTree tree, @Nullable TreePath parentPath) {
        if (parentPath == null) {
            return tree;
        }
        if (!InferenceFactory.isPolyExpression(tree)) {
            return tree;
        }

        Tree parentTree = parentPath.getLeaf();
        switch (parentTree.getKind()) {
            case PARENTHESIZED:
            case CONDITIONAL_EXPRESSION:
                ExpressionTree outer =
                        outerInference((ExpressionTree) parentTree, parentPath.getParentPath());
                if (outer == parentTree) {
                    return tree;
                }
                return outer;
            case METHOD_INVOCATION:
                MethodInvocationTree methodInvocationTree = (MethodInvocationTree) parentTree;
                if (!methodInvocationTree.getTypeArguments().isEmpty()) {
                    return tree;
                }
                ExecutableElement methodElement = TreeUtils.elementFromUse(methodInvocationTree);
                if (methodElement.getTypeParameters().isEmpty()) {
                    return tree;
                }
                if (argumentNeedsInference(
                        methodElement, methodInvocationTree.getArguments(), tree, null)) {
                    return outerInference((ExpressionTree) parentTree, parentPath.getParentPath());
                }
                return tree;
            case NEW_CLASS:
                NewClassTree newClassTree = (NewClassTree) parentTree;
                if (!newClassTree.getTypeArguments().isEmpty()) {
                    return tree;
                }
                // The type arguments of the superclass of an anonymous class created with a
                // diamond are inferred from the super constructor (JLS 15.9.3).
                ExecutableElement constructor =
                        TreeUtils.isAnonymousDiamondTree(newClassTree)
                                ? TreeUtils.getSuperConstructor(newClassTree)
                                : TreeUtils.elementFromUse(newClassTree);
                if (argumentNeedsInference(
                        constructor, newClassTree.getArguments(), tree, newClassTree)) {
                    return outerInference((ExpressionTree) parentTree, parentPath.getParentPath());
                }
                return tree;
            case RETURN:
                TreePath parentParentPath = parentPath.getParentPath();
                if (parentParentPath.getLeaf() instanceof LambdaExpressionTree) {
                    return outerInference(
                            (ExpressionTree) parentParentPath.getLeaf(),
                            parentParentPath.getParentPath());
                }
                return tree;
            default:
                TreePath switchPath = TreePathUtil.pathToSwitchExpressionOfResult(tree, parentPath);
                if (switchPath == null) {
                    return tree;
                }
                ExpressionTree switchTree = (ExpressionTree) switchPath.getLeaf();
                ExpressionTree outerTree = outerInference(switchTree, switchPath.getParentPath());
                if (outerTree == switchTree) {
                    return tree;
                }
                return outerTree;
        }
    }

    /**
     * Returns true if {@code argTree} is pseudo-assigned to a parameter in {@code
     * executableElement} that contains a type variable that needs to be inferred.
     *
     * @param executableElement symbol of method or constructor
     * @param argTrees all the arguments of the method or constructor call
     * @param argTree the argument of interest
     * @param newClassTree the new class tree or {@code null} if {@code executableElement} is a
     *     method
     * @return true if {@code argTree} is pseudo-assigned to a parameter in {@code
     *     executableElement} that contains a type variable that needs to be inferred
     */
    private static boolean argumentNeedsInference(
            ExecutableElement executableElement,
            List<? extends ExpressionTree> argTrees,
            Tree argTree,
            @Nullable NewClassTree newClassTree) {
        int index = -1;
        for (int i = 0; i < argTrees.size(); i++) {
            @SuppressWarnings("interning") // looking for exact argTree.
            boolean found = argTrees.get(i) == argTree;
            if (found) {
                index = i;
            }
        }
        if (index == -1) {
            // This happens for an invocation of an inner constructor:
            // var x = new Issue6839<>(1). new Inner<>(1);
            return false;
        }

        ExecutableType executableType = (ExecutableType) executableElement.asType();
        // There are fewer parameters than arguments if this is a var args method.
        if (executableType.getParameterTypes().size() <= index) {
            index = executableType.getParameterTypes().size() - 1;
        }
        TypeMirror param = executableType.getParameterTypes().get(index);

        if (executableElement.getKind() == ElementKind.CONSTRUCTOR) {
            List<TypeVariable> list = new ArrayList<>(executableType.getTypeVariables());
            if (newClassTree != null && TreeUtils.isDiamondTree(newClassTree)) {
                Tree classTypeTree =
                        newClassTree.getClassBody() == null
                                ? newClassTree
                                : newClassTree.getIdentifier();
                DeclaredType declaredType =
                        (DeclaredType)
                                ((DeclaredType) TreeUtils.typeOf(classTypeTree))
                                        .asElement()
                                        .asType();
                for (TypeMirror typeVar : declaredType.getTypeArguments()) {
                    list.add((TypeVariable) typeVar);
                }
            }
            return ContainsInferenceVariable.hasAnyTypeVariable(list, param);
        }
        return ContainsInferenceVariable.hasAnyTypeVariable(
                executableType.getTypeVariables(), param);
    }

    /**
     * Returns true if {@code tree} is a method invocation whose receiver has a Java type that is
     * raw or a member type of a raw type.
     *
     * @param tree an expression
     * @return true if {@code tree} is a method invocation on a receiver with a raw Java type
     */
    private static boolean hasRawJavaReceiver(ExpressionTree tree) {
        if (!(tree instanceof MethodInvocationTree)) {
            return false;
        }
        ExpressionTree receiver = TreeUtils.getReceiverTree(tree);
        if (receiver == null) {
            return false;
        }
        TypeMirror receiverType = TreeUtils.typeOf(receiver);
        return receiverType.getKind() == TypeKind.DECLARED
                && TypesUtils.isRawOrMemberOfRaw(receiverType);
    }
}
