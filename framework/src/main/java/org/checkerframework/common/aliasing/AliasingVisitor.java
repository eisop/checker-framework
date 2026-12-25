package org.checkerframework.common.aliasing;

import com.sun.source.tree.AssignmentTree;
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

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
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

import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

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
     * Checks that a method call in a constructor with result type {@code @Unique} does not leak the
     * reference {@code this} through the receiver or by calling a superclass constructor. For the
     * arguments, see {@link #checkArguments}.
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
                AnnotatedDeclaredType receiverType =
                        atypeFactory
                                .getAnnotatedType(TreeUtils.elementFromUse(tree))
                                .getReceiverType();
                if (receiverType != null && mayLeak(receiverType)) {
                    checker.reportError(tree, "unique.leaked");
                }
            }
        }
        return super.visitMethodInvocation(tree, p);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Also reports each {@code @Unique} reference that is passed to a parameter that may leak
     * it.
     */
    @Override
    protected void checkArguments(
            List<? extends AnnotatedTypeMirror> requiredTypes,
            List<? extends ExpressionTree> passedArgs,
            CharSequence executableName,
            List<?> paramNames) {
        super.checkArguments(requiredTypes, passedArgs, executableName, paramNames);
        for (int i = 0; i < passedArgs.size(); i++) {
            AnnotatedTypeMirror requiredType = requiredTypes.get(i);
            if (mayLeak(requiredType)) {
                checkStoredValue(requiredType.getUnderlyingType(), passedArgs.get(i));
            }
        }
    }

    /**
     * Returns true if the method or constructor invocation that is being visited may leak a
     * reference that it passes to a parameter or receiver of type {@code paramType}. It does not if
     * the type is {@code @NonLeaked}, or if the type is {@code @LeakedToResult} and the result of
     * the invocation is not used.
     *
     * @param paramType the type of a formal parameter or receiver
     * @return true if the invocation may leak a reference passed to {@code paramType}
     */
    private boolean mayLeak(AnnotatedTypeMirror paramType) {
        if (paramType.hasAnnotation(NonLeaked.class)) {
            return false;
        }
        return !paramType.hasAnnotation(LeakedToResult.class)
                || !(getCurrentPath().getParentPath().getLeaf() instanceof ExpressionStatementTree);
    }

    @Override
    public Void visitAssignment(AssignmentTree tree, Void p) {
        checkStoredValue(TreeUtils.typeOf(tree.getVariable()), tree.getExpression());
        return super.visitAssignment(tree, p);
    }

    /**
     * Reports each {@code @Unique} reference that is leaked by storing the value of {@code exp} in
     * a variable, parameter, or array element of type {@code type}.
     *
     * @param type the type that the value is stored as
     * @param exp the expression whose value is stored
     */
    private void checkStoredValue(TypeMirror type, ExpressionTree exp) {
        // Unboxing the value does not create an alias.
        if (!type.getKind().isPrimitive()) {
            reportUniqueReferences(exp, false);
        }
    }

    /**
     * Reports {@code unique.leaked} for each {@code @Unique} reference that {@code exp} may
     * evaluate to, ignoring parentheses and casts, and for each result expression of a conditional
     * or switch expression. A reference is {@code @Unique} if its type or the type of a cast around
     * it is. In a constructor with result type {@code @Unique}, {@code this} is, too; see {@link
     * #isUniqueConstructorResult}.
     *
     * <p>Does not report a fresh value, that is, a method invocation or the creation of an object
     * or array, because it has no other alias.
     *
     * @param exp an expression
     * @param isCastToUnique true if {@code exp} is the operand of a cast to a {@code @Unique} type
     */
    private void reportUniqueReferences(ExpressionTree exp, boolean isCastToUnique) {
        exp = TreeUtils.withoutParens(exp);
        if (TreeUtils.typeOf(exp).getKind().isPrimitive()) {
            // A primitive value is not an alias of the reference that it is unboxed from.
            return;
        }
        if (exp instanceof TypeCastTree) {
            TypeCastTree cast = (TypeCastTree) exp;
            // The type of the cast itself does not have the annotations written in it as explicit
            // annotations.
            AnnotatedTypeMirror castType =
                    atypeFactory.getAnnotatedTypeFromTypeTree(cast.getType());
            reportUniqueReferences(
                    cast.getExpression(),
                    isCastToUnique
                            || isUniqueClass(castType)
                            || castType.hasAnnotation(Unique.class));
            return;
        }
        List<ExpressionTree> results = TreeUtils.getResultExpressions(exp);
        if (!results.isEmpty()) {
            for (ExpressionTree result : results) {
                reportUniqueReferences(result, isCastToUnique);
            }
            return;
        }
        if (exp instanceof MethodInvocationTree
                || exp instanceof NewClassTree
                || exp instanceof NewArrayTree
                || exp.getKind() == Tree.Kind.NULL_LITERAL) {
            return;
        }
        if (isCastToUnique || isUniqueConstructorResult(exp) || hasUniqueType(exp)) {
            checker.reportError(exp, "unique.leaked");
        }
    }

    @Override
    public Void visitThrow(ThrowTree tree, Void p) {
        // throw is also an escape mechanism. If an expression of type
        // @Unique is thrown, it is not @Unique anymore.
        reportUniqueReferences(tree.getExpression(), false);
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
        if (tree.getInitializer() != null) {
            checkStoredValue(varType.getUnderlyingType(), tree.getInitializer());
        }
        return super.visitVariable(tree, p);
    }

    @Override
    public Void visitNewArray(NewArrayTree tree, Void p) {
        List<? extends ExpressionTree> initializers = tree.getInitializers();
        if (initializers != null) {
            TypeMirror componentType = ((ArrayType) TreeUtils.typeOf(tree)).getComponentType();
            for (ExpressionTree exp : initializers) {
                checkStoredValue(componentType, exp);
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
     * Returns true if {@code exp} is {@code this} or {@code C.this} and denotes the object that the
     * enclosing constructor creates, and the result type of that constructor is {@code @Unique}.
     * The type of such an expression is not always the type of the constructor result. Returns
     * false for an enclosing instance, and for {@code this} in the body of an anonymous class
     * within the constructor.
     *
     * @param exp an expression
     * @return true if {@code exp} denotes the result of an enclosing {@code @Unique} constructor
     */
    private boolean isUniqueConstructorResult(ExpressionTree exp) {
        if (!TreeUtils.isExplicitThisDereference(exp) || !isInUniqueConstructor()) {
            return false;
        }
        MethodTree constructor = TreePathUtil.enclosingMethod(getCurrentPath());
        // The element for `this` is a variable that is declared in the class whose instance it is.
        return TreeUtils.elementFromUse(exp)
                .getEnclosingElement()
                .equals(TreeUtils.elementFromDeclaration(constructor).getEnclosingElement());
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
