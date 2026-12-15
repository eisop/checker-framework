package org.checkerframework.checker.guieffect;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.guieffect.qual.AlwaysSafe;
import org.checkerframework.checker.guieffect.qual.PolyUI;
import org.checkerframework.checker.guieffect.qual.PolyUIEffect;
import org.checkerframework.checker.guieffect.qual.PolyUIType;
import org.checkerframework.checker.guieffect.qual.SafeEffect;
import org.checkerframework.checker.guieffect.qual.UI;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationBuilder;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;

/** Require that only UI code invokes code with the UI effect. */
public class GuiEffectVisitor extends BaseTypeVisitor<GuiEffectTypeFactory> {
    /** The type of the class currently being visited. */
    private @Nullable AnnotatedDeclaredType classType = null;

    /** The receiver type of the enclosing method tree. */
    private @Nullable AnnotatedDeclaredType receiverType = null;

    /** If true, display debugging information. */
    protected final boolean debugSpew;

    // effStack and currentMethods should always be the same size.

    /** The effects of the enclosing method declarations, innermost first. */
    protected final ArrayDeque<Effect> effStack;

    /** The enclosing method declarations, innermost first. */
    protected final ArrayDeque<MethodTree> currentMethods;

    /** The expressions that {@link #scanUp} has rechecked; see {@link #firstRecheck}. */
    private final Set<Tree> rechecked = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Creates a GuiEffectVisitor.
     *
     * @param checker the checker that uses this visitor
     */
    public GuiEffectVisitor(BaseTypeChecker checker) {
        super(checker);
        debugSpew = checker.getLintOption("debugSpew", false);
        if (debugSpew) {
            System.err.println("Running GuiEffectVisitor");
        }
        effStack = new ArrayDeque<>();
        currentMethods = new ArrayDeque<>();
    }

    @Override
    protected GuiEffectTypeFactory createTypeFactory() {
        return new GuiEffectTypeFactory(checker, debugSpew);
    }

    // The issue is that the receiver implicitly receives an @AlwaysSafe anno, so calls on @UI
    // references fail because the framework doesn't implicitly upcast the receiver (which in
    // general wouldn't be sound).
    // TODO: Fix method receiver defaults: method-polymorphic for any polymorphic method, UI
    //       for any UI instantiations, safe otherwise
    @Override
    protected void checkMethodInvocability(
            AnnotatedExecutableType method,
            MethodInvocationTree tree,
            @Nullable AnnotatedTypeMirror receiverType) {
        // The inherited version of this complains about invoking methods of @UI instantiations of
        // classes, which by default are annotated @AlwaysSafe, which for data type qualifiers is
        // reasonable, but it not what we want, since we want .
        // TODO: Undo this hack!
    }

    /**
     * Skips the receiver check of a method reference, as {@link #checkMethodInvocability} does for
     * a method invocation: {@link #visitMemberReference} checks the effect of the referenced
     * method, with a polymorphic effect instantiated by the receiver.
     */
    @Override
    protected boolean skipMethodReferenceReceiverSubtypeCheck(
            MemberReferenceTree tree,
            AnnotatedTypeMirror receiverDecl,
            AnnotatedTypeMirror receiverArg) {
        return true;
    }

    /** An override checker that permits a safe override of a method of a safe instantiation. */
    protected class GuiEffectOverrideChecker extends OverrideChecker {
        /**
         * Extend the receiver part of the method override check. We extend the standard check, to
         * additionally permit narrowing the receiver's permission to {@code @AlwaysSafe} in a safe
         * instantiation of a {@code @PolyUIType}. Returns true if the override is permitted.
         */
        @Override
        protected boolean checkReceiverOverride() {
            // We cannot reuse the inherited method because it directly issues the failure, but we
            // want a more permissive check.  So this is copied down and modified from
            // BaseTypeVisitor.OverrideChecker.checkReceiverOverride.
            // isSubtype() requires its arguments to be actual subtypes with
            // respect to JLS, but the overrider receiver is not a subtype of the
            // overridden receiver.  Hence copying the annotations.
            // TODO: Does this need to be improved for generic receivers?  I.e., do we need to
            // add extra checking to reject the case of also changing qualifiers in type parameters?
            // Such as overriding a {@code @PolyUI C<@UI T>} by {@code @AlwaysSafe C<@AlwaysSafe
            // T>}?  The change to the receiver permission is acceptable, while the change to the
            // parameter should be rejected.
            AnnotatedTypeMirror overriddenReceiver =
                    overrider.getReceiverType().getErased().shallowCopy(false);
            overriddenReceiver.addAnnotations(overridden.getReceiverType().getAnnotations());
            if (!atypeFactory
                    .getTypeHierarchy()
                    .isSubtype(overriddenReceiver, overrider.getReceiverType().getErased())) {
                // This is the point at which the default check would issue an error.
                // We additionally permit overrides to move from @PolyUI receivers to @AlwaysSafe
                // receivers, if it's in a @AlwaysSafe specialization of a @PolyUIType
                boolean safeParent = overriddenType.getAnnotation(AlwaysSafe.class) != null;
                boolean polyParentDecl =
                        atypeFactory.getDeclAnnotation(
                                        overriddenType.getUnderlyingType().asElement(),
                                        PolyUIType.class)
                                != null;
                // TODO: How much validation do I need here?  Do I need to check that the overridden
                // receiver was really @PolyUI and the method is really an @PolyUIEffect?  I don't
                // think so - we know it's a polymorphic parent type, so all receivers would be
                // @PolyUI.
                // Java would already reject before running type annotation processors if the Java
                // types were wrong.
                // The *only* extra leeway we want to permit is overriding @PolyUI receiver to
                // @AlwaysSafe.  But with generics, the tentative check below is inadequate.
                boolean safeReceiverOverride =
                        overrider.getReceiverType().getAnnotation(AlwaysSafe.class) != null;
                if (safeParent && polyParentDecl && safeReceiverOverride) {
                    return true;
                }
                checker.reportError(
                        overriderTree,
                        "override.receiver.invalid",
                        overrider.getReceiverType(),
                        overridden.getReceiverType(),
                        overriderType,
                        overrider,
                        overriddenType,
                        overridden);
                return false;
            }
            return true;
        }

        /**
         * Create a GuiEffectOverrideChecker.
         *
         * @param overriderTree the AST node of the overriding method or method reference
         * @param overrider the type of the overriding method
         * @param overridingType the type enclosing the overrider method, usually an
         *     AnnotatedDeclaredType; for Method References may be something else
         * @param overridingReturnType the return type of the overriding method
         * @param overridden the type of the overridden method
         * @param overriddenType the declared type enclosing the overridden method
         * @param overriddenReturnType the return type of the overridden method
         */
        public GuiEffectOverrideChecker(
                Tree overriderTree,
                AnnotatedExecutableType overrider,
                AnnotatedTypeMirror overridingType,
                AnnotatedTypeMirror overridingReturnType,
                AnnotatedExecutableType overridden,
                AnnotatedDeclaredType overriddenType,
                AnnotatedTypeMirror overriddenReturnType) {
            super(
                    overriderTree,
                    overrider,
                    overridingType,
                    overridingReturnType,
                    overridden,
                    overriddenType,
                    overriddenReturnType);
        }
    }

    @Override
    protected OverrideChecker createOverrideChecker(
            Tree overriderTree,
            AnnotatedExecutableType overrider,
            AnnotatedTypeMirror overridingType,
            AnnotatedTypeMirror overridingReturnType,
            AnnotatedExecutableType overridden,
            AnnotatedTypeMirror.AnnotatedDeclaredType overriddenType,
            AnnotatedTypeMirror overriddenReturnType) {
        return new GuiEffectOverrideChecker(
                overriderTree,
                overrider,
                overridingType,
                overridingReturnType,
                overridden,
                overriddenType,
                overriddenReturnType);
    }

    @Override
    protected AnnotationMirrorSet getExceptionParameterLowerBoundAnnotations() {
        return AnnotationMirrorSet.singleton(
                AnnotationBuilder.fromClass(elements, AlwaysSafe.class));
    }

    @Override
    public boolean isValidUse(
            AnnotatedTypeMirror.AnnotatedDeclaredType declarationType,
            AnnotatedTypeMirror.AnnotatedDeclaredType useType,
            Tree tree) {
        boolean ret =
                useType.hasAnnotation(AlwaysSafe.class)
                        || useType.hasAnnotation(PolyUI.class)
                        || atypeFactory.isPolymorphicType(
                                (TypeElement) declarationType.getUnderlyingType().asElement())
                        || (useType.hasAnnotation(UI.class)
                                && declarationType.hasAnnotation(UI.class));
        if (debugSpew && !ret) {
            System.err.println("use: " + useType);
            System.err.println("use safe: " + useType.hasAnnotation(AlwaysSafe.class));
            System.err.println("use poly: " + useType.hasAnnotation(PolyUI.class));
            System.err.println("use ui: " + useType.hasAnnotation(UI.class));
            System.err.println(
                    "declaration safe: " + declarationType.hasAnnotation(AlwaysSafe.class));
            System.err.println(
                    "declaration poly: "
                            + atypeFactory.isPolymorphicType(
                                    (TypeElement) declarationType.getUnderlyingType().asElement()));
            System.err.println("declaration ui: " + declarationType.hasAnnotation(UI.class));
            System.err.println("declaration: " + declarationType);
        }
        return ret;
    }

    /**
     * Checks that the effect of the method that a method reference refers to is permitted by the
     * effect of its functional interface method, as for a call in the body of a lambda expression.
     * A polymorphic effect of the functional interface method is instantiated by the type of the
     * functional interface: the UI effect for a {@code @UI} type, the safe effect for an
     * {@code @AlwaysSafe} type, and the polymorphic effect for a {@code @PolyUI} type.
     */
    @Override
    public Void visitMemberReference(MemberReferenceTree tree, Void p) {
        Effect targetEffect = atypeFactory.getComputedEffectOfMemberReference(tree);
        if (!targetEffect.isSafe()) {
            Effect functionEffect =
                    atypeFactory.getDeclaredEffect(
                            TreeUtils.findFunction(tree, checker.getProcessingEnvironment()));
            if (functionEffect.isPoly()) {
                AnnotatedTypeMirror fnInterface = atypeFactory.getFnInterfaceFromTree(tree).first;
                if (fnInterface.hasAnnotation(UI.class)) {
                    functionEffect = new Effect(UIEffect.class);
                } else if (!fnInterface.hasAnnotation(PolyUI.class)) {
                    functionEffect = new Effect(SafeEffect.class);
                }
            }
            if (!Effect.lessThanOrEqualTo(targetEffect, functionEffect)) {
                checker.reportError(tree, "call.invalid.ui", targetEffect, functionEffect);
            }
        }
        return super.visitMemberReference(tree, p);
    }

    @Override
    public Void visitLambdaExpression(LambdaExpressionTree tree, Void p) {
        Void v = super.visitLambdaExpression(tree, p);
        // If this is a lambda inferred to be @UI, scan up the path and re-check any assignments
        // involving it.
        if (atypeFactory.isDirectlyMarkedUIThroughInference(tree)) {
            // The current path is the path to the lambda expression.
            scanUp(getCurrentPath().getParentPath(), tree);
        }
        return v;
    }

    @Override
    protected void checkExtendsAndImplements(ClassTree classTree) {
        // Skip this check
    }

    @Override
    protected void checkConstructorResult(
            AnnotatedExecutableType constructorType, MethodTree constructorTree) {
        // Skip this check.
    }

    @Override
    protected void warnInvalidPolymorphicQualifier(ClassTree classTree) {
        // Polymorphic qualifiers are legal on classes, so skip this check.
    }

    // Check that the invoked effect is <= permitted effect (effStack.peek())
    @Override
    public Void visitMethodInvocation(MethodInvocationTree tree, Void p) {
        if (debugSpew) {
            System.err.println("For invocation " + tree + " in " + currentMethods.peek().getName());
        }

        // Target method annotations
        ExecutableElement methodElt = TreeUtils.elementFromUse(tree);
        if (debugSpew) {
            System.err.println("methodElt found");
        }

        Tree callerTree = TreePathUtil.enclosingMethodOrLambda(getCurrentPath());
        if (callerTree == null) {
            // Static initializer; let's assume this is safe to have the UI effect
            if (debugSpew) {
                System.err.println("No enclosing method: likely static initializer");
            }
            return super.visitMethodInvocation(tree, p);
        }
        if (debugSpew) {
            System.err.println("callerTree found: " + callerTree.getKind());
        }

        Effect targetEffect =
                atypeFactory.getComputedEffectAtCallsite(tree, receiverType, methodElt);

        Effect callerEffect = null;
        if (callerTree instanceof MethodTree) {
            ExecutableElement callerElt = TreeUtils.elementFromDeclaration((MethodTree) callerTree);
            if (debugSpew) {
                System.err.println("callerElt found");
            }

            callerEffect = atypeFactory.getDeclaredEffect(callerElt);
            DeclaredType callerReceiverType = classType.getUnderlyingType();
            assert callerReceiverType != null;
            TypeElement callerReceiverElt = (TypeElement) callerReceiverType.asElement();
            // Note: All these checks should be fast in the common case, but happen for every method
            // call inside the anonymous class. Consider a cache here if profiling surfaces this as
            // taking too long.
            if (ElementUtils.isAnonymous(callerReceiverElt)
                    // Skip if already inferred @UI
                    && !effStack.peek().isUI()
                    // Ignore if explicitly annotated
                    && !atypeFactory.fromElement(callerReceiverElt).hasAnnotation(AlwaysSafe.class)
                    && !atypeFactory.fromElement(callerReceiverElt).hasAnnotation(UI.class)) {
                boolean overridesPolymorphic = false;
                Map<AnnotatedTypeMirror.AnnotatedDeclaredType, ExecutableElement>
                        overriddenMethods =
                                AnnotatedTypes.overriddenMethods(elements, atypeFactory, callerElt);
                for (Map.Entry<AnnotatedTypeMirror.AnnotatedDeclaredType, ExecutableElement> pair :
                        overriddenMethods.entrySet()) {
                    AnnotatedTypeMirror.AnnotatedDeclaredType overriddenType = pair.getKey();
                    AnnotatedExecutableType overriddenMethod =
                            AnnotatedTypes.asMemberOf(
                                    types, atypeFactory, overriddenType, pair.getValue());
                    if (atypeFactory.getDeclAnnotation(
                                            overriddenMethod.getElement(), PolyUIEffect.class)
                                    != null
                            && atypeFactory.getDeclAnnotation(
                                            overriddenType.getUnderlyingType().asElement(),
                                            PolyUIType.class)
                                    != null) {
                        overridesPolymorphic = true;
                        break;
                    }
                }
                // Perform anonymous class polymorphic effect inference:
                // method overrides @PolyUIEffect method of @PolyUIClass class, calls @UIEffect =>
                // @UI anon class
                if (overridesPolymorphic && targetEffect.isUI()) {
                    // Mark the anonymous class as @UI
                    atypeFactory.constrainAnonymousClassToUI(callerReceiverElt);
                    // Then re-calculate this method's effect (it might still not be an
                    // @PolyUIEffect method).
                    callerEffect = atypeFactory.getDeclaredEffect(callerElt);
                    effStack.pop();
                    effStack.push(callerEffect);
                }
            }

            // Field initializers inside anonymous inner classes show up with a null current-method
            // --- the traversal goes straight from the class to the initializer.
            assert (currentMethods.peek() == null || callerEffect.equals(effStack.peek()));
        } else if (callerTree instanceof LambdaExpressionTree) {
            callerEffect =
                    atypeFactory.getInferedEffectForLambdaExpression(
                            (LambdaExpressionTree) callerTree);
            // Perform lambda polymorphic effect inference: @PolyUI lambda, calling @UIEffect => @UI
            // lambda
            if (targetEffect.isUI() && callerEffect.isPoly()) {
                atypeFactory.constrainLambdaToUI((LambdaExpressionTree) callerTree);
                callerEffect = new Effect(UIEffect.class);
            }
        }
        assert callerEffect != null;

        if (!Effect.lessThanOrEqualTo(targetEffect, callerEffect)) {
            checker.reportError(tree, "call.invalid.ui", targetEffect, callerEffect);
            if (debugSpew) {
                System.err.println("Issuing error for tree: " + tree);
            }
        }
        if (debugSpew) {
            System.err.println(
                    "Successfully finished main non-recursive checkinv of invocation " + tree);
        }
        return super.visitMethodInvocation(tree, p);
    }

    @Override
    public void processMethodTree(String className, MethodTree tree) {
        AnnotatedExecutableType methodType = atypeFactory.getAnnotatedType(tree).deepCopy();
        AnnotatedDeclaredType previousReceiverType = receiverType;
        receiverType = methodType.getReceiverType();

        // TODO: If the type we're in is a polymorphic (over effect qualifiers) type, the receiver
        // must be @PolyUI.  Otherwise a "non-polymorphic" method of a polymorphic type could be
        // called on a UI instance, which then gets a Safe reference to itself (unsound!) that it
        // can then pass off elsewhere (dangerous!).  So all receivers in methods of a @PolyUIType
        // must be @PolyUI.

        // TODO: What do we do then about classes that inherit from a concrete instantiation?  If it
        // subclasses a Safe instantiation, all is well.  If it subclasses a UI instantiation, then
        // the receivers should probably be @UI in both new and override methods, so calls to
        // polymorphic methods of the parent class will work correctly.  In which case for proving
        // anything, the qualifier on sublasses of UI instantiations would always have to be @UI...
        // Need to write down |- t for this system!  And the judgments for method overrides and
        // inheritance!  Those are actually the hardest part of the system.

        ExecutableElement methElt = TreeUtils.elementFromDeclaration(tree);
        if (debugSpew) {
            System.err.println(
                    "Visiting method " + methElt + " of " + methElt.getEnclosingElement());
        }

        // Check for conflicting (multiple) annotations
        // TypeMirror scratch = methElt.getReturnType();
        AnnotationMirror targetUIP = atypeFactory.getDeclAnnotation(methElt, UIEffect.class);
        AnnotationMirror targetSafeP = atypeFactory.getDeclAnnotation(methElt, SafeEffect.class);
        AnnotationMirror targetPolyP = atypeFactory.getDeclAnnotation(methElt, PolyUIEffect.class);
        TypeElement targetClassElt = (TypeElement) methElt.getEnclosingElement();

        if ((targetUIP != null && (targetSafeP != null || targetPolyP != null))
                || (targetSafeP != null && targetPolyP != null)) {
            checker.reportError(tree, "annotations.conflicts");
        }
        if (targetPolyP != null && !atypeFactory.isPolymorphicType(targetClassElt)) {
            checker.reportError(tree, "polymorphism.invalid");
        }
        if (targetUIP != null && atypeFactory.isUIType(targetClassElt)) {
            checker.reportWarning(tree, "effects.redundant.uitype");
        }

        // TODO: Report an error for polymorphic method bodies??? Until we fix the receiver
        // defaults, it won't really be correct
        @SuppressWarnings("unused") // call has side effects
        Effect.EffectRange range =
                atypeFactory.findInheritedEffectRange(
                        ((TypeElement) methElt.getEnclosingElement()), methElt, true, tree);
        // if (targetUIP == null && targetSafeP == null && targetPolyP == null) {
        // implicitly annotate this method with the LUB of the effects of the methods it overrides
        // atypeFactory.fromElement(methElt).addAnnotation(range != null ? range.min.getAnnot()
        // : (isUIType(((TypeElement)methElt.getEnclosingElement())) ? UI.class :
        // AlwaysSafe.class));
        // TODO: This line does nothing! AnnotatedTypeMirror.addAnnotation
        // silently ignores non-qualifier annotations!
        // System.err.println("ERROR: TREE ANNOTATOR SHOULD HAVE ADDED EXPLICIT ANNOTATION! ("
        //     +tree.getName()+")");
        // atypeFactory
        //         .fromElement(methElt)
        //         .addAnnotation(atypeFactory.getDeclaredEffect(methElt).getAnnot());
        // }

        // We hang onto the current method here for ease.  We back up the old
        // current method because this code is reentrant when we traverse methods of an inner class
        currentMethods.addFirst(tree);
        // effStack.push(targetSafeP != null ? new Effect(AlwaysSafe.class) :
        //                (targetPolyP != null ? new Effect(PolyUI.class) :
        //                   (targetUIP != null ? new Effect(UI.class) :
        //                      (range != null ? range.min :
        // (isUIType(((TypeElement)methElt.getEnclosingElement())) ? new Effect(UI.class) : new
        // Effect(AlwaysSafe.class))))));
        effStack.addFirst(atypeFactory.getDeclaredEffect(methElt));
        if (debugSpew) {
            System.err.println(
                    "Pushing " + effStack.peek() + " onto the stack when checking " + methElt);
        }

        super.processMethodTree(className, tree);
        currentMethods.removeFirst();
        effStack.removeFirst();
        receiverType = previousReceiverType;
    }

    @Override
    public Void visitNewClass(NewClassTree tree, Void p) {
        Void v = super.visitNewClass(tree, p);
        // If this is an anonymous inner class inferred to be @UI, scan up the path and re-check any
        // assignments involving it.
        if (atypeFactory.isDirectlyMarkedUIThroughInference(tree)) {
            // The current path is the path to the new class expression.
            scanUp(getCurrentPath().getParentPath(), tree);
        }
        return v;
    }

    /**
     * Returns true if the type of {@code tree} may be inferred to be UI-affecting: if it is an
     * anonymous inner class or a lambda expression, or a conditional or switch expression with such
     * a result expression.
     *
     * @param tree an expression
     * @return true if the type of {@code tree} may be inferred to be UI-affecting
     */
    private static boolean mayBeInferredUI(ExpressionTree tree) {
        tree = TreeUtils.withoutParens(tree);
        if ((tree instanceof NewClassTree && ((NewClassTree) tree).getClassBody() != null)
                || tree instanceof LambdaExpressionTree) {
            return true;
        }
        for (ExpressionTree result : TreeUtils.getResultExpressions(tree)) {
            if (mayBeInferredUI(result)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true the first time it is called for {@code valueTree}. A conditional or switch
     * expression can have several result expressions that are inferred to be UI-affecting, and each
     * of them would recheck it; the first recheck already sees the expression as UI-affecting.
     *
     * @param valueTree an assigned, passed, or returned expression that is about to be rechecked
     * @return true if {@code valueTree} has not been rechecked before
     */
    private boolean firstRecheck(Tree valueTree) {
        return rechecked.add(valueTree);
    }

    /**
     * Rechecks the argument {@code child} of {@code invocation}, if its type may be inferred to be
     * UI-affecting, against the corresponding parameter of {@code invokedMethod}. Does nothing if
     * {@code child} is not an argument of {@code invocation}, such as its receiver.
     *
     * @param invocation a method or constructor invocation
     * @param args the arguments of {@code invocation}
     * @param invokedMethod the type of the invoked method or constructor, as returned by {@code
     *     methodFromUse} or {@code constructorFromUse}
     * @param child the child of {@code invocation} that contains a UI-affecting class or lambda
     */
    private void recheckArguments(
            ExpressionTree invocation,
            List<? extends ExpressionTree> args,
            AnnotatedExecutableType invokedMethod,
            Tree child) {
        ExecutableElement method = invokedMethod.getElement();
        CharSequence methodName = ElementUtils.getSimpleDescription(method);
        List<? extends VariableElement> methodParams = method.getParameters();
        if (invocation instanceof NewClassTree
                && TreeUtils.hasEnclosingInstanceParameter(method, (NewClassTree) invocation)) {
            // The first parameter is the enclosing instance, which is not among the arguments.
            methodParams = methodParams.subList(1, methodParams.size());
        }
        // methodFromUse and constructorFromUse adapt the parameter types to the arguments, so
        // there is one per argument, also for a variable-arity invocation.
        List<AnnotatedTypeMirror> paramTypes = invokedMethod.getParameterTypes();
        for (int i = 0; i < args.size(); ++i) {
            @SuppressWarnings("interning:not.interned") // comparing AST nodes
            boolean isChild = args.get(i) == child;
            if (isChild && mayBeInferredUI(args.get(i)) && firstRecheck(args.get(i))) {
                commonAssignmentCheck(
                        paramTypes.get(i),
                        atypeFactory.getAnnotatedType(args.get(i)),
                        args.get(i),
                        "argument.type.incompatible",
                        methodParams.get(Math.min(i, methodParams.size() - 1)),
                        methodName);
            }
        }
    }

    /**
     * This method is called to traverse the path back up from any anonymous inner class or lambda
     * which has been inferred to be UI affecting and re-run {@code commonAssignmentCheck()} as
     * needed on places where the class declaration or lambda expression are being assigned to a
     * variable, passed as a parameter or returned from a method. This is necessary because the
     * normal visitor traversal only checks assignments on the way down the AST, before inference
     * has had a chance to run. A value is also passed as the argument of a constructor, and
     * returned as the body of an expression lambda; it may be the UI-affecting class or lambda
     * itself, parenthesized, or a result expression of a conditional or switch expression.
     *
     * @param path the path to traverse up from a UI-affecting class or lambda, starting at its
     *     parent
     * @param child the child of the leaf of {@code path} through which the path was reached
     */
    private void scanUp(TreePath path, Tree child) {
        Tree tree = path.getLeaf();
        switch (tree.getKind()) {
            case ASSIGNMENT:
                AssignmentTree assignmentTree = (AssignmentTree) tree;
                if (!firstRecheck(assignmentTree.getExpression())) {
                    break;
                }
                commonAssignmentCheck(
                        atypeFactory.getAnnotatedType(assignmentTree.getVariable()),
                        atypeFactory.getAnnotatedType(assignmentTree.getExpression()),
                        assignmentTree.getExpression(),
                        "assignment.type.incompatible");
                break;
            case VARIABLE:
                VariableTree variableTree = (VariableTree) tree;
                if (!firstRecheck(variableTree.getInitializer())) {
                    break;
                }
                commonAssignmentCheck(
                        atypeFactory.getAnnotatedType(variableTree),
                        atypeFactory.getAnnotatedType(variableTree.getInitializer()),
                        variableTree.getInitializer(),
                        "assignment.type.incompatible");
                break;
            case METHOD_INVOCATION:
                MethodInvocationTree invocationTree = (MethodInvocationTree) tree;
                recheckArguments(
                        invocationTree,
                        invocationTree.getArguments(),
                        atypeFactory.methodFromUse(invocationTree).executableType,
                        child);
                break;
            case NEW_CLASS:
                NewClassTree newClassTree = (NewClassTree) tree;
                recheckArguments(
                        newClassTree,
                        newClassTree.getArguments(),
                        atypeFactory.constructorFromUse(newClassTree).executableType,
                        child);
                break;
            case LAMBDA_EXPRESSION:
                LambdaExpressionTree lambdaTree = (LambdaExpressionTree) tree;
                @SuppressWarnings("interning:not.interned") // comparing AST nodes
                boolean isBody = lambdaTree.getBody() == child;
                if (isBody
                        && lambdaTree.getBodyKind() == LambdaExpressionTree.BodyKind.EXPRESSION
                        && mayBeInferredUI((ExpressionTree) lambdaTree.getBody())) {
                    // The body of an expression lambda is returned, as by a return statement,
                    // unless the function type returns void.
                    ExpressionTree body = (ExpressionTree) lambdaTree.getBody();
                    AnnotatedTypeMirror ret =
                            atypeFactory.getFunctionTypeFromTree(lambdaTree).getReturnType();
                    if (ret.getKind() != TypeKind.VOID && firstRecheck(body)) {
                        commonAssignmentCheck(
                                ret,
                                atypeFactory.getAnnotatedType(body),
                                body,
                                "return.type.incompatible");
                    }
                    break;
                }
                scanUp(path.getParentPath(), tree);
                break;
            case RETURN:
                ReturnTree returnTree = (ReturnTree) tree;
                if (returnTree.getExpression() != null
                        && mayBeInferredUI(returnTree.getExpression())) {
                    Tree enclosing = TreePathUtil.enclosingMethodOrLambda(path);
                    AnnotatedTypeMirror ret = null;
                    if (enclosing instanceof MethodTree) {
                        MethodTree enclosingMethod = (MethodTree) enclosing;
                        boolean valid = validateTypeOf(enclosing);
                        if (valid) {
                            ret = atypeFactory.getMethodReturnType(enclosingMethod, returnTree);
                        }
                    } else {
                        ret =
                                atypeFactory
                                        .getFunctionTypeFromTree((LambdaExpressionTree) enclosing)
                                        .getReturnType();
                    }

                    if (ret != null && firstRecheck(returnTree.getExpression())) {
                        commonAssignmentCheck(
                                ret,
                                atypeFactory.getAnnotatedType(returnTree.getExpression()),
                                returnTree.getExpression(),
                                "return.type.incompatible");
                    }
                }
                break;
            case METHOD:
                // Stop scanning at method boundaries, since the expression can't escape the method
                // without either being assigned to a field or returned.
                return;
            case CLASS:
                // An initializer block of a class: nothing is assigned, passed, or returned.
                return;
            default:
                scanUp(path.getParentPath(), tree);
        }
    }

    // @Override
    // public Void visitMemberSelect(MemberSelectTree tree, Void p) {
    // TODO: Same effect checks as for methods
    // return super.visitMemberSelect(tree, p);
    // }

    // @Override
    // public void processClassTree(ClassTree tree) {
    // TODO: Check constraints on this class decl vs. parent class decl., and interfaces
    // TODO: This has to wait for now: maybe this will be easier with the isValidUse on the
    // TypeFactory.
    // AnnotatedTypeMirror.AnnotatedDeclaredType atype = atypeFactory.fromClass(tree);

    // Push a null method and UI effect onto the stack for static field initialization
    // TODO: Figure out if this is safe! For static data, almost certainly,
    // but for statically initialized instance fields, I'm assuming those
    // are implicitly moved into each constructor, which must then be @UI.
    // currentMethods.addFirst(null);
    // effStack.addFirst(new Effect(UIEffect.class));
    // super.processClassTree(tree);
    // currentMethods.removeFirst();
    // effStack.removeFirst();
    // }

    @Override
    public void processClassTree(ClassTree classTree) {
        AnnotatedDeclaredType previousClassType = classType;
        AnnotatedDeclaredType previousReceiverType = receiverType;
        receiverType = null;
        classType = atypeFactory.getAnnotatedType(TreeUtils.elementFromDeclaration(classTree));
        try {
            super.processClassTree(classTree);
        } finally {
            classType = previousClassType;
            receiverType = previousReceiverType;
        }
    }
}
