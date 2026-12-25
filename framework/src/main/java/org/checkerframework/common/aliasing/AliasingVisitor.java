package org.checkerframework.common.aliasing;

import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.formatter.qual.FormatMethod;
import org.checkerframework.common.aliasing.qual.LeakedToResult;
import org.checkerframework.common.aliasing.qual.NonLeaked;
import org.checkerframework.common.aliasing.qual.Unique;
import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.TreePathUtil;
import org.checkerframework.javacutil.TreeUtils;

import java.util.ArrayList;
import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;

/**
 * This visitor ensures that every constructor whose result is annotated as {@literal @}Unique does
 * not leak aliases.
 *
 * <p>TODO: Implement {@literal @}NonLeaked and {@literal @}LeakedToResult verifications:
 *
 * <p>{@literal @}NonLeaked: When a method declaration has a parameter annotated as
 * {@literal @}NonLeaked, the method body must not leak a reference to that parameter.
 *
 * <p>{@literal @}LeakedToResult: When a method declaration has a parameter annotated as
 * {@literal @}LeakedToResult, the method body must not leak a reference to that parameter, except
 * at the method return statements.
 *
 * <p>Both of the checks above are similar to the @Unique check that is implemented in this visitor.
 */
public class AliasingVisitor extends BaseTypeVisitor<AliasingAnnotatedTypeFactory> {

    public AliasingVisitor(BaseTypeChecker checker) {
        super(checker);
    }

    /**
     * Checks that if a method call is being invoked inside a constructor with result type
     * {@literal @}Unique, it must not leak the "this" reference. There are 3 ways to make sure that
     * this is not happening:
     *
     * <ol>
     *   <li>{@code this} is not an argument of the method call.
     *   <li>{@code this} is an argument of the method call, but the respective parameter is
     *       annotated as {@literal @}NonLeaked.
     *   <li>{@code this} is an argument of the method call, but the respective parameter is
     *       annotated as {@literal @}LeakedToResult AND the result of the method call is not being
     *       stored (the method call is a statement).
     * </ol>
     *
     * The private method {@code isUniqueCheck} handles cases 2 and 3.
     */
    @Override
    public Void visitMethodInvocation(MethodInvocationTree tree, Void p) {
        // The check only needs to be done for constructors with result type
        // @Unique. We also want to avoid visiting the <init> method.
        if (isInUniqueConstructor()) {
            if (TreeUtils.isSuperConstructorCall(tree)) {
                // Check if a call to super() might create an alias: that
                // happens when the parent's respective constructor is not @Unique.
                AnnotatedTypeMirror superResult = atypeFactory.getAnnotatedType(tree);
                if (!superResult.hasAnnotation(Unique.class)) {
                    checker.reportError(tree, "unique.leaked");
                }
            } else {
                // TODO: Currently the type of "this" doesn't always return the type of the
                // constructor result, therefore we need this "else" block. Once constructors are
                // implemented correctly we could remove that code below, since the type of "this"
                // in a @Unique constructor will be @Unique.
                Tree parent = getCurrentPath().getParentPath().getLeaf();
                boolean parentIsStatement = parent instanceof ExpressionStatementTree;
                ExecutableElement methodElement = TreeUtils.elementFromUse(tree);
                List<? extends VariableElement> params = methodElement.getParameters();
                List<? extends ExpressionTree> args = tree.getArguments();
                assert (args.size() == params.size())
                        : "Number of arguments in"
                                + " the method call "
                                + tree
                                + " is different from the "
                                + "number of parameters for the method declaration: "
                                + methodElement.getSimpleName();
                for (int i = 0; i < args.size(); i++) {
                    // Here we are traversing the arguments of the method call.
                    // For every argument we check if it is a reference to "this".
                    if (uniqueReferences(args.get(i), true).stream()
                            .anyMatch(TreeUtils::isExplicitThisDereference)) {
                        // If it is a reference to "this", there is still hope that
                        // it is not being leaked (2. and 3. from the javadoc).
                        VariableElement param = params.get(i);
                        boolean hasNonLeaked =
                                atypeFactory.getAnnotatedType(param).hasAnnotation(NonLeaked.class);
                        boolean hasLeakedToResult =
                                atypeFactory
                                        .getAnnotatedType(param)
                                        .hasAnnotation(LeakedToResult.class);
                        isUniqueCheck(tree, parentIsStatement, hasNonLeaked, hasLeakedToResult);
                    } else {
                        // Not possible to leak reference here (case 1. from the javadoc).
                    }
                }

                // Now, doing the same as above for the receiver parameter
                AnnotatedExecutableType annotatedType =
                        atypeFactory.getAnnotatedType(methodElement);
                AnnotatedDeclaredType receiverType = annotatedType.getReceiverType();
                if (receiverType != null) {
                    boolean hasNonLeaked = receiverType.hasAnnotation(NonLeaked.class);
                    boolean hasLeakedToResult = receiverType.hasAnnotation(LeakedToResult.class);
                    isUniqueCheck(tree, parentIsStatement, hasNonLeaked, hasLeakedToResult);
                }
            }
        }
        return super.visitMethodInvocation(tree, p);
    }

    /**
     * Possibly issue a "unique.leaked" error.
     *
     * @param tree a method invocation
     * @param parentIsStatement is the parent of {@code tree} a statement?
     * @param hasNonLeaked does the receiver have a {@code @NonLeaked} annotation?
     * @param hasLeakedToResult does the receiver have a {@code @LeakedToResult} annotation?
     */
    private void isUniqueCheck(
            MethodInvocationTree tree,
            boolean parentIsStatement,
            boolean hasNonLeaked,
            boolean hasLeakedToResult) {
        if (hasNonLeaked || (hasLeakedToResult && parentIsStatement)) {
            // Not leaked according to cases 2. and 3. from the javadoc of
            // visitMethodInvocation.
        } else {
            // May be leaked, raise warning.
            checker.reportError(tree, "unique.leaked");
        }
    }

    // TODO: Merge that code in commonAssignmentCheck(AnnotatedTypeMirror varType, ExpressionTree
    // valueExp, String errorKey, boolean isLocalVariableAssignment), because the method below
    // isn't called for pseudo-assignments, but the mentioned one is. The issue of copy-pasting the
    // code from this method to the other one is that a declaration such as: List<@Unique Object>
    // will raise a unique.leaked warning, as there is a pseudo-assignment from @Unique to a
    // @MaybeAliased object, if the @Unique annotation is not in the stubfile.  TODO: Change the
    // documentation in BaseTypeVisitor to point out that this isn't called for pseudo-assignments.
    @Override
    protected boolean commonAssignmentCheck(
            Tree varTree,
            ExpressionTree valueExp,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        boolean result = super.commonAssignmentCheck(varTree, valueExp, errorKey, extraArgs);
        // For a conditional or switch expression, the overridden method calls this method for each
        // result expression.
        if (TreeUtils.getResultExpressions(valueExp).isEmpty() && reportIfLeaked(valueExp)) {
            result = false;
        }
        return result;
    }

    /**
     * Reports {@code unique.leaked} if storing the value of {@code exp} leaks a {@code Unique}
     * reference. In a constructor with result type {@code @Unique}, storing {@code this} is a leak,
     * because it creates an alias of the constructor result.
     *
     * @param exp the expression whose value is stored
     * @return true if an error was reported
     */
    private boolean reportIfLeaked(ExpressionTree exp) {
        List<ExpressionTree> leaked = uniqueReferences(exp, isInUniqueConstructor());
        for (ExpressionTree reference : leaked) {
            checker.reportError(reference, "unique.leaked");
        }
        return !leaked.isEmpty();
    }

    /**
     * Returns the {@code @Unique} references that {@code exp} may evaluate to: {@code exp} without
     * parentheses and casts or, for a conditional or switch expression, those of its result
     * expressions. A reference is {@code @Unique} if its type or the type of a cast around it is.
     * The result does not contain method invocations and new class expressions: their value has no
     * other alias.
     *
     * @param exp an expression
     * @param isThisUnique true if {@code this} is a {@code @Unique} reference
     * @return the {@code @Unique} references that {@code exp} may evaluate to
     */
    private List<ExpressionTree> uniqueReferences(ExpressionTree exp, boolean isThisUnique) {
        List<ExpressionTree> references = new ArrayList<>();
        addUniqueReferences(exp, isThisUnique, false, references);
        return references;
    }

    /**
     * Adds the result of {@link #uniqueReferences} to {@code references}.
     *
     * @param exp an expression
     * @param isThisUnique true if {@code this} is a {@code @Unique} reference
     * @param isCastToUnique true if {@code exp} is the operand of a cast to a {@code @Unique} type
     * @param references the list to add to
     */
    private void addUniqueReferences(
            ExpressionTree exp,
            boolean isThisUnique,
            boolean isCastToUnique,
            List<ExpressionTree> references) {
        exp = TreeUtils.withoutParens(exp);
        if (exp instanceof TypeCastTree) {
            TypeCastTree cast = (TypeCastTree) exp;
            // The type of the cast itself does not have the annotations written in it as explicit
            // annotations.
            AnnotatedTypeMirror castType =
                    atypeFactory.getAnnotatedTypeFromTypeTree(cast.getType());
            addUniqueReferences(
                    cast.getExpression(),
                    isThisUnique,
                    isCastToUnique
                            || isUniqueClass(castType)
                            || castType.hasAnnotation(Unique.class),
                    references);
            return;
        }
        List<ExpressionTree> results = TreeUtils.getResultExpressions(exp);
        if (!results.isEmpty()) {
            for (ExpressionTree result : results) {
                addUniqueReferences(result, isThisUnique, isCastToUnique, references);
            }
            return;
        }
        if (exp instanceof MethodInvocationTree
                || exp instanceof NewClassTree
                || exp.getKind() == Tree.Kind.NULL_LITERAL) {
            return;
        }
        if (isCastToUnique
                || (isThisUnique && TreeUtils.isExplicitThisDereference(exp))
                || hasUniqueType(exp)) {
            references.add(exp);
        }
    }

    @Override
    @FormatMethod
    protected boolean commonAssignmentCheck(
            AnnotatedTypeMirror varType,
            AnnotatedTypeMirror valueType,
            Tree valueTree,
            @CompilerMessageKey String errorKey,
            Object... extraArgs) {
        boolean result =
                super.commonAssignmentCheck(varType, valueType, valueTree, errorKey, extraArgs);

        // If we are visiting a pseudo-assignment, visitorLeafKind is either
        // Tree.Kind.NEW_CLASS or Tree.Kind.METHOD_INVOCATION.
        // The result expressions of a switch expression are checked against the type of the switch
        // expression while visiting its parent. That is not a pseudo-assignment: if the switch
        // expression is an argument, its result expressions are checked as part of the argument.
        TreePath path = getCurrentPath();
        if (path == null
                || !(valueTree instanceof ExpressionTree)
                || errorKey.equals("switch.expression.type.incompatible")) {
            return result;
        }
        Tree.Kind visitorLeafKind = path.getLeaf().getKind();

        if (visitorLeafKind == Tree.Kind.NEW_CLASS
                || visitorLeafKind == Tree.Kind.METHOD_INVOCATION) {
            // Handling pseudo-assignments
            Tree.Kind parentKind = path.getParentPath().getLeaf().getKind();
            if (!varType.hasAnnotation(NonLeaked.class)
                    && !(varType.hasAnnotation(LeakedToResult.class)
                            && parentKind == Tree.Kind.EXPRESSION_STATEMENT)) {
                for (ExpressionTree reference :
                        uniqueReferences((ExpressionTree) valueTree, false)) {
                    checker.reportError(reference, "unique.leaked");
                    result = false;
                }
            }
        }
        return result;
    }

    @Override
    public Void visitThrow(ThrowTree tree, Void p) {
        // throw is also an escape mechanism. If an expression of type
        // @Unique is thrown, it is not @Unique anymore.
        reportIfLeaked(tree.getExpression());
        return super.visitThrow(tree, p);
    }

    @Override
    public Void visitVariable(VariableTree tree, Void p) {
        // Component types are not allowed to have the @Unique annotation.
        AnnotatedTypeMirror varType = atypeFactory.getAnnotatedType(tree);
        VariableElement elt = TreeUtils.elementFromDeclaration(tree);
        if (elt.getKind().isField() && varType.hasExplicitAnnotation(Unique.class)) {
            checker.reportError(tree, "unique.location.forbidden");
        } else if (varType.getKind() == TypeKind.ARRAY) {
            // Check the annotated type rather than the type tree: the tree of a `var` variable is
            // javac's type of the variable, which differs from its annotated type if that has
            // captured type variables as type arguments.
            AnnotatedArrayType arrayType = (AnnotatedArrayType) varType;
            if (arrayType.getComponentType().hasAnnotation(Unique.class)) {
                checker.reportError(tree, "unique.location.forbidden");
            }
        } else if (varType.getKind() == TypeKind.DECLARED) {
            AnnotatedDeclaredType declaredType = (AnnotatedDeclaredType) varType;
            for (AnnotatedTypeMirror atm : declaredType.getTypeArguments()) {
                if (atm.hasAnnotation(Unique.class)) {
                    checker.reportError(tree, "unique.location.forbidden");
                }
            }
        }
        // BaseTypeVisitor#visitVariable checks the initializer of a variable declared using `var`
        // with the overload of commonAssignmentCheck that takes the type of the variable, which
        // does not report a leak.
        ExpressionTree initializer = tree.getInitializer();
        if (initializer != null && TreeUtils.isVariableTreeDeclaredUsingVar(tree)) {
            reportIfLeaked(initializer);
        }
        return super.visitVariable(tree, p);
    }

    @Override
    public Void visitNewArray(NewArrayTree tree, Void p) {
        List<? extends ExpressionTree> initializers = tree.getInitializers();
        if (initializers != null) {
            for (ExpressionTree exp : initializers) {
                reportIfLeaked(exp);
            }
        }
        return super.visitNewArray(tree, p);
    }

    @Override
    protected void checkConstructorResult(
            AnnotatedExecutableType constructorType, MethodTree constructorTree) {
        // @Unique is verified, so don't check this.
        AnnotatedTypeMirror returnType = constructorType.getReturnType();
        if (returnType.hasAnnotation(atypeFactory.UNIQUE)) {
            return;
        }

        // Don't issue warnings about @LeakedToResult or (implicit) @MaybeLeaked on constructor
        // results.
        if (!returnType.hasAnnotation(atypeFactory.NON_LEAKED)) {
            // TODO: the visitor should not change qualifiers.
            // Possible problem from aliasing of `returnType`, but all tests pass.
            returnType.replaceAnnotation(atypeFactory.NON_LEAKED);
        }

        super.checkConstructorResult(constructorType, constructorTree);
    }

    @Override
    protected void checkThisOrSuperConstructorCall(
            MethodInvocationTree superCall, @CompilerMessageKey String errorKey) {
        if (isInUniqueConstructor()) {
            // Check if a call to super() might create an alias: that
            // happens when the parent's respective constructor is not @Unique.
            AnnotatedTypeMirror superResult = atypeFactory.getAnnotatedType(superCall);
            if (!superResult.hasAnnotation(Unique.class)) {
                checker.reportError(superCall, "unique.leaked");
            }
        }
    }

    /**
     * Returns true if the type of {@code exp} has an explicit {@code @Unique} annotation or is a
     * class whose declaration has one.
     *
     * @param exp an expression
     * @return true if {@code exp} has type {@code @Unique}
     */
    private boolean hasUniqueType(ExpressionTree exp) {
        AnnotatedTypeMirror type = atypeFactory.getAnnotatedType(exp);
        return isUniqueClass(type) || type.hasExplicitAnnotation(Unique.class);
    }

    /**
     * Returns true if the class declaration for annotated type {@code type} has annotation
     * {@code @Unique}.
     *
     * @param type the annotated type whose class must be checked
     * @return boolean true if class is unique and false otherwise
     */
    private boolean isUniqueClass(AnnotatedTypeMirror type) {
        Element el = types.asElement(type.getUnderlyingType());
        if (el == null) {
            return false;
        }
        AnnotationMirrorSet annoMirrors = atypeFactory.getDeclAnnotations(el);
        if (annoMirrors == null) {
            return false;
        }
        if (atypeFactory.containsSameByClass(annoMirrors, Unique.class)) {
            return true;
        }
        return false;
    }

    /**
     * Returns true if the enclosing method is a constructor whose return type is annotated as
     * {@code @Unique}.
     *
     * @return true if the enclosing method is a constructor whose return type is annotated as
     *     {@code @Unique}
     */
    private boolean isInUniqueConstructor() {
        MethodTree enclosingMethod = TreePathUtil.enclosingMethod(getCurrentPath());
        if (enclosingMethod == null) {
            return false; // No enclosing method.
        }
        return TreeUtils.isConstructor(enclosingMethod)
                && atypeFactory
                        .getAnnotatedType(enclosingMethod)
                        .getReturnType()
                        .hasAnnotation(Unique.class);
    }
}
