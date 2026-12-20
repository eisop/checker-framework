package org.checkerframework.framework.util.typeinference8;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Type;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeFactory;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Name;
import javax.lang.model.element.VariableElement;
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
        if (isErasedInvocation(expressionTree, methodType)) {
            return InferenceResult.emptyResult();
        }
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
                    result =
                            inferEnclosingInvocations(
                                    typeFactory, expressionTree, outerTree, result);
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
                    && new JavacOnlyRawScanner(typeFactory).scan(outerTree, null)) {
                // An expression of the invocation has a type that javac considers raw, so javac
                // erased its members or converted it without a check, and did not infer with its
                // type arguments. Its annotated type has type arguments, as u.new Inner() has for
                // <U extends Outer<String>>, and under them the Java types of the invocation are
                // not compatible. That is an error in the program rather than in the inference.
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
     * invocations between it and {@code expressionTree} are inferred here, each on its own. An
     * invocation that was part of the problem of {@code outerTree}, or of an invocation inferred
     * here, is skipped: its type arguments are inferred already, and on its own its target type
     * would be the type of a parameter of the enclosing method before type argument inference. So
     * each invocation inferred here has a proper target type: the invocation enclosing it is
     * erased, or is {@code outerTree} or an invocation inferred here whose problem did not include
     * it. An erased invocation (see {@link #isErasedInvocation}) has no type arguments and is
     * skipped, too.
     *
     * @param typeFactory the type factory
     * @param expressionTree a method or constructor invocation
     * @param outerTree the outermost invocation whose type arguments were inferred for {@code
     *     expressionTree}, which encloses {@code expressionTree}
     * @param outerResult the result of inferring {@code outerTree}, which does not include {@code
     *     expressionTree}
     * @return the result of inferring the outermost enclosing invocation whose problem includes
     *     {@code expressionTree}, or null if none does
     */
    @SuppressWarnings("interning:not.interned") // comparing trees for identity
    private @Nullable InferenceResult inferEnclosingInvocations(
            AnnotatedTypeFactory typeFactory,
            ExpressionTree expressionTree,
            ExpressionTree outerTree,
            InferenceResult outerResult) {
        if (outerTree == expressionTree) {
            return null;
        }
        // The invocations whose type arguments were inferred as part of an enclosing problem.
        Set<Tree> inferred = Collections.newSetFromMap(new IdentityHashMap<>());
        inferred.addAll(outerResult.getResults().keySet());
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
            if (inferred.contains(invocation)) {
                continue;
            }
            AnnotatedExecutableType invocationType =
                    methodTypeWithoutTypeArgInference(typeFactory, invocation);
            if (isErasedInvocation(invocation, invocationType)) {
                continue;
            }
            java8Inference = new InvocationTypeInference(typeFactory, path);
            InferenceResult result = java8Inference.infer(invocation, invocationType);
            if (result.getResults().containsKey(expressionTree)) {
                return result;
            }
            inferred.addAll(result.getResults().keySet());
        }
        return null;
    }

    /**
     * Returns true if {@code invocation} invokes a generic method or constructor that is erased as
     * a member of a raw type (JLS 4.8), as {@code new Box(m)} with {@code <M> Box(M m)} and a raw
     * {@code Box}. Such an invocation has no type arguments to infer.
     *
     * @param invocation a method or constructor invocation or a member reference that needs type
     *     argument inference according to its declaration
     * @param methodType the type of the invoked method or constructor, before type argument
     *     inference
     * @return true if {@code invocation} invokes an erased generic method or constructor
     */
    private static boolean isErasedInvocation(
            ExpressionTree invocation, AnnotatedExecutableType methodType) {
        return !(invocation instanceof MemberReferenceTree)
                && methodType.getTypeVariables().isEmpty()
                && !TreeUtils.isDiamondTree(invocation);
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
     * Returns true for a tree that contains an expression whose Java type javac considers raw, but
     * that is not raw for the Checker Framework. Such an expression is an inner class instance
     * creation whose enclosing instance has a type variable or intersection type, as {@code u.new
     * Inner()} for {@code <U extends Outer<String>>}, or an expression whose type derives from one:
     * javac erases the members of its type, and the Checker Framework does not.
     *
     * <p>The scanner does not ask for the annotated type of the tree it is started on, of a poly
     * expression, or of an expression in the body of a lambda other than a variable declared
     * outside the lambda, and does not look into the bodies of classes: these types can depend on
     * the inference that failed. In the body of a lambda, which takes part in the inference of the
     * invocation that it is an argument of, the scanner otherwise only recognizes an expression
     * whose Java type is a member type of a type variable, as {@code u.new Inner()}, from which the
     * other such expressions derive.
     *
     * <p>The scanner does not determine whether the expression that it finds caused the false
     * bound. So a false bound from another part of the same invocation, as one for a generic method
     * of a genuinely raw receiver in another argument, is also reported as an error rather than as
     * a crash.
     */
    private static class JavacOnlyRawScanner extends TreeScanner<Boolean, Void> {

        /** The type factory. */
        private final AnnotatedTypeFactory typeFactory;

        /** The tree that {@link #scan(Tree, Void)} was first called on, or null before that. */
        private @Nullable Tree root;

        /** True while the body of a lambda is scanned. */
        private boolean inLambda = false;

        /** The parameters of the lambdas and the variables declared in their bodies so far. */
        private final Set<Element> lambdaVariables = new HashSet<>();

        /**
         * Creates a scanner.
         *
         * @param typeFactory the type factory
         */
        JavacOnlyRawScanner(AnnotatedTypeFactory typeFactory) {
            this.typeFactory = typeFactory;
        }

        @Override
        public Boolean scan(Tree tree, Void p) {
            if (tree == null) {
                return false;
            }
            boolean isRoot = root == null;
            if (isRoot) {
                root = tree;
            }
            return isJavacOnlyRaw(tree, !isRoot && (!inLambda || isVariableOutsideLambda(tree)))
                    || Boolean.TRUE.equals(super.scan(tree, p));
        }

        @Override
        public Boolean reduce(Boolean r1, Boolean r2) {
            return Boolean.TRUE.equals(r1) || Boolean.TRUE.equals(r2);
        }

        @Override
        public Boolean visitLambdaExpression(LambdaExpressionTree tree, Void p) {
            boolean oldInLambda = inLambda;
            inLambda = true;
            for (VariableTree parameter : tree.getParameters()) {
                lambdaVariables.add(TreeUtils.elementFromDeclaration(parameter));
            }
            try {
                return scan(tree.getBody(), p);
            } finally {
                inLambda = oldInLambda;
            }
        }

        @Override
        public Boolean visitClass(ClassTree tree, Void p) {
            return false;
        }

        @Override
        public Boolean visitVariable(VariableTree tree, Void p) {
            if (inLambda) {
                lambdaVariables.add(TreeUtils.elementFromDeclaration(tree));
            }
            return super.visitVariable(tree, p);
        }

        /**
         * Returns true if {@code tree} is a use of a variable that is declared outside the lambdas
         * that are being scanned. The type of such a variable does not depend on the inference of
         * the invocation that the lambda is an argument of, unlike that of a lambda parameter or of
         * a variable declared with {@code var} in the body of a lambda.
         *
         * @param tree a tree
         * @return true if {@code tree} is a use of a variable declared outside the scanned lambdas
         */
        private boolean isVariableOutsideLambda(Tree tree) {
            if (!(tree instanceof IdentifierTree)) {
                return false;
            }
            Element element = TreeUtils.elementFromTree(tree);
            return element instanceof VariableElement && !lambdaVariables.contains(element);
        }

        /**
         * Returns true if {@code tree} is an expression, other than the name of a type, whose Java
         * type javac considers raw, but that is not raw for the Checker Framework.
         *
         * @param tree a tree
         * @param useAnnotatedType whether the annotated type of {@code tree} may be computed
         * @return true if javac considers the type of the expression {@code tree} raw, but the
         *     Checker Framework does not
         */
        private boolean isJavacOnlyRaw(Tree tree, boolean useAnnotatedType) {
            switch (tree.getKind()) {
                case IDENTIFIER:
                case MEMBER_SELECT:
                    Element element = TreeUtils.elementFromTree(tree);
                    if (TreeUtils.isExplicitThisDereference((ExpressionTree) tree)
                            || isSuper(tree)) {
                        // The type of this or super is the type of a class declaration or its
                        // declared superclass, which is raw for javac exactly if it is raw here.
                        return false;
                    }
                    if (element == null
                            || element.getKind() == ElementKind.PACKAGE
                            || element.getKind().isClass()
                            || element.getKind().isInterface()) {
                        // The name of a type, as before the dot of a static method invocation.
                        // javac's type of it is the erasure of the type.
                        return false;
                    }
                    break;
                case ARRAY_ACCESS:
                case METHOD_INVOCATION:
                case NEW_CLASS:
                    break;
                default:
                    return false;
            }
            TypeMirror javaType = TreeUtils.typeOf(tree);
            if (javaType == null
                    || javaType.getKind() != TypeKind.DECLARED
                    || !((Type) javaType).isRaw()) {
                return false;
            }
            if (!TypesUtils.isRawOrMemberOfRaw(javaType)) {
                // A member type of a type variable, as the type U.Inner of u.new Inner(): javac
                // considers it raw, but it is raw only if the bound of the type variable is.
                return true;
            }
            if (!useAnnotatedType || InferenceFactory.isPolyExpression((ExpressionTree) tree)) {
                return false;
            }
            // The Java type is raw, but the annotated type need not be, as that of
            // u.new Inner().new Deeper(), whose Java type is Outer.Inner.Deeper.
            AnnotatedTypeMirror type = typeFactory.getAnnotatedType(tree);
            return type.getKind() == TypeKind.DECLARED
                    && !((AnnotatedDeclaredType) type).isUnderlyingTypeRaw()
                    && !TypesUtils.isRawOrMemberOfRaw(type.getUnderlyingType());
        }

        /**
         * Returns true if {@code tree} is {@code super} or {@code C.super}.
         *
         * @param tree an identifier or member select
         * @return true if {@code tree} is {@code super} or {@code C.super}
         */
        private static boolean isSuper(Tree tree) {
            Name name =
                    tree instanceof IdentifierTree
                            ? ((IdentifierTree) tree).getName()
                            : ((MemberSelectTree) tree).getIdentifier();
            return name.contentEquals("super");
        }
    }
}
