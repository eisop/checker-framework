package org.checkerframework.framework.util.dependenttypes;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import com.sun.tools.javac.code.Type;

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.expression.ArrayAccess;
import org.checkerframework.dataflow.expression.ArrayCreation;
import org.checkerframework.dataflow.expression.BinaryOperation;
import org.checkerframework.dataflow.expression.ClassName;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.FormalParameter;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionVisitor;
import org.checkerframework.dataflow.expression.LocalVariable;
import org.checkerframework.dataflow.expression.MethodCall;
import org.checkerframework.dataflow.expression.SuperReference;
import org.checkerframework.dataflow.expression.ThisReference;
import org.checkerframework.dataflow.expression.UnaryOperation;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.dataflow.expression.ValueLiteral;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.Resolver;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Computes the Java type that the string of a {@link JavaExpression} has where a dependent type
 * annotation is used, or null if the string does not denote the expression there.
 *
 * <p>A string gives a field or a method only by its name. Viewpoint adaptation keeps the member
 * that the declaration selected and its type, but replaces receivers and arguments by expressions
 * whose types can be more specific. Then the name can denote another member: a field that hides the
 * original one, or a more specific overload. An override is the same method, but can have a more
 * specific return type, which in turn can change the member that an enclosing expression denotes.
 * So this visitor computes the types bottom-up, from the members that the string denotes.
 *
 * <p>The result has kind {@link TypeKind#NONE} if the string denotes the expression, but its type
 * is not known, because it depends on type arguments of a method call, which javac infers.
 */
class UseSiteTypeVisitor extends JavaExpressionVisitor<@Nullable TypeMirror, Void> {

    /** The processing environment. */
    private final ProcessingEnvironment env;

    /** The element utilities. */
    private final Elements elements;

    /** The type utilities. */
    private final Types types;

    /** The current compilation unit. */
    private final CompilationUnitTree root;

    /** Finds the method that a call selects. Initialized lazily by {@link #findMethod}. */
    private @MonotonicNonNull Resolver resolver = null;

    /**
     * Creates a UseSiteTypeVisitor.
     *
     * @param env the processing environment
     * @param root the current compilation unit
     */
    UseSiteTypeVisitor(ProcessingEnvironment env, CompilationUnitTree root) {
        this.env = env;
        this.elements = env.getElementUtils();
        this.types = env.getTypeUtils();
        this.root = root;
    }

    /**
     * Visits each of the expressions.
     *
     * @param exprs Java expressions
     * @return the types of the expressions, or null if the string of one of them does not denote it
     */
    private @Nullable List<TypeMirror> visitAll(List<? extends @Nullable JavaExpression> exprs) {
        List<TypeMirror> result = new ArrayList<>(exprs.size());
        for (JavaExpression expr : exprs) {
            if (expr == null) {
                // An omitted dimension of an array creation.
                continue;
            }
            TypeMirror type = visit(expr, null);
            if (type == null) {
                return null;
            }
            result.add(type);
        }
        return result;
    }

    @Override
    protected @Nullable TypeMirror visitFieldAccess(FieldAccess fieldAccessExpr, Void unused) {
        TypeMirror receiverType = visit(fieldAccessExpr.getReceiver(), null);
        if (receiverType == null || receiverType.getKind() == TypeKind.NONE) {
            return null;
        }
        receiverType = TypesUtils.upperBound(receiverType);
        VariableElement field = fieldAccessExpr.getField();
        return isHidden(field, receiverType)
                ? null
                : TypesUtils.memberType(field, receiverType, env);
    }

    /**
     * Returns true if the class of the receiver, or a superclass of it below the class that
     * declares {@code field}, declares a field with the same name.
     *
     * @param field a field
     * @param receiverType the type of the receiver of an access to {@code field}
     * @return true if the class of the receiver hides {@code field}
     */
    private static boolean isHidden(VariableElement field, TypeMirror receiverType) {
        String name = field.getSimpleName().toString();
        for (TypeElement clazz = TypesUtils.getTypeElement(receiverType);
                clazz != null && !clazz.equals(field.getEnclosingElement());
                clazz = ElementUtils.getSuperClass(clazz)) {
            if (ElementUtils.findFieldInType(clazz, name) != null) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected @Nullable TypeMirror visitMethodCall(MethodCall methodCallExpr, Void unused) {
        TypeMirror receiverType = visit(methodCallExpr.getReceiver(), null);
        List<TypeMirror> argumentTypes = visitAll(methodCallExpr.getArguments());
        if (receiverType == null
                || receiverType.getKind() == TypeKind.NONE
                || argumentTypes == null) {
            return null;
        }
        receiverType = TypesUtils.upperBound(receiverType);
        TypeElement clazz = TypesUtils.getTypeElement(receiverType);
        if (clazz == null) {
            return null;
        }

        ExecutableElement method = methodCallExpr.getElement();
        for (TypeMirror argumentType : argumentTypes) {
            if (argumentType.getKind() == TypeKind.NONE) {
                // Which declaration of the method is selected, and so its return type, is not
                // known either.
                return hasOverload(method, clazz, receiverType) ? null : argumentType;
            }
        }

        ExecutableElement selected =
                findMethod(method, clazz, receiverType, argumentTypes, new TreePath(root));
        if (selected == null) {
            return null;
        }
        // A private or protected method is accessible in the body of the class, but not everywhere
        // in the compilation unit.  The string must denote the method in both.
        TreePath classPath = Trees.instance(env).getPath(clazz);
        if (classPath != null
                && findMethod(method, clazz, receiverType, argumentTypes, classPath) == null) {
            return null;
        }

        TypeMirror returnType = TypesUtils.substituteMethodReturnType(selected, receiverType, env);
        return ((Type) returnType).containsAny(((Type) selected.asType()).getTypeArguments())
                ? types.getNoType(TypeKind.NONE)
                : returnType;
    }

    /**
     * Returns the method that a call with the name of {@code method} selects at {@code path}, if it
     * is {@code method} or another declaration of it; otherwise null.
     *
     * @param method a method
     * @param clazz the class of {@code receiverType}
     * @param receiverType the type of the receiver
     * @param argumentTypes the types of the arguments
     * @param path where to resolve the call
     * @return {@code method} or another declaration of it, or null
     */
    private @Nullable ExecutableElement findMethod(
            ExecutableElement method,
            TypeElement clazz,
            TypeMirror receiverType,
            List<TypeMirror> argumentTypes,
            TreePath path) {
        if (resolver == null) {
            resolver = new Resolver(env);
        }
        String name = method.getSimpleName().toString();
        ExecutableElement selected = resolver.findMethod(name, receiverType, path, argumentTypes);
        if (selected == null) {
            selected = resolver.findMethod(name, receiverType, path, argumentTypes, true);
        }
        return selected != null && isSameMethod(selected, method, clazz, receiverType)
                ? selected
                : null;
    }

    /**
     * Returns true if {@code clazz} has a method, other than {@code method}, that a call with the
     * name and the number of arguments of {@code method} could select.
     *
     * @param method a method
     * @param clazz the class of {@code receiverType}
     * @param receiverType the type of the receiver
     * @return true if {@code clazz} has an overload of {@code method}
     */
    private boolean hasOverload(
            ExecutableElement method, TypeElement clazz, TypeMirror receiverType) {
        for (ExecutableElement other : ElementFilter.methodsIn(elements.getAllMembers(clazz))) {
            if (other.getSimpleName() == method.getSimpleName()
                    && (other.isVarArgs()
                            || method.isVarArgs()
                            || other.getParameters().size() == method.getParameters().size())
                    && !isSameMethod(other, method, clazz, receiverType)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if a call of {@code selected} and one of {@code method} on an object of class
     * {@code clazz} dispatch to the same implementation: they are the same method, {@code selected}
     * overrides {@code method}, or both are abstract and have the same signature. The latter is the
     * case for the methods of two interfaces, neither of which overrides the other.
     *
     * @param selected a method of {@code clazz}
     * @param method a method of {@code clazz} or of a superclass
     * @param clazz the class of {@code receiverType}
     * @param receiverType the type of the receiver
     * @return true if calls of the two methods dispatch to the same implementation
     */
    private boolean isSameMethod(
            ExecutableElement selected,
            ExecutableElement method,
            TypeElement clazz,
            TypeMirror receiverType) {
        if (selected.equals(method) || elements.overrides(selected, method, clazz)) {
            return true;
        }
        return selected.getModifiers().contains(Modifier.ABSTRACT)
                && method.getModifiers().contains(Modifier.ABSTRACT)
                && types.isSubsignature(
                        (ExecutableType) TypesUtils.memberType(selected, receiverType, env),
                        (ExecutableType) TypesUtils.memberType(method, receiverType, env));
    }

    @Override
    protected @Nullable TypeMirror visitArrayAccess(ArrayAccess arrayAccessExpr, Void unused) {
        TypeMirror arrayType = visit(arrayAccessExpr.getArray(), null);
        if (arrayType == null || visit(arrayAccessExpr.getIndex(), null) == null) {
            return null;
        }
        if (arrayType.getKind() == TypeKind.NONE) {
            return arrayType;
        }
        arrayType = TypesUtils.upperBound(arrayType);
        return arrayType.getKind() == TypeKind.ARRAY
                ? ((ArrayType) arrayType).getComponentType()
                : arrayAccessExpr.getType();
    }

    @Override
    protected @Nullable TypeMirror visitArrayCreation(
            ArrayCreation arrayCreationExpr, Void unused) {
        return visitAll(arrayCreationExpr.getDimensions()) == null
                        || visitAll(arrayCreationExpr.getInitializers()) == null
                ? null
                : arrayCreationExpr.getType();
    }

    @Override
    protected @Nullable TypeMirror visitBinaryOperation(BinaryOperation binaryOpExpr, Void unused) {
        return visit(binaryOpExpr.getLeft(), null) == null
                        || visit(binaryOpExpr.getRight(), null) == null
                ? null
                : binaryOpExpr.getType();
    }

    @Override
    protected @Nullable TypeMirror visitUnaryOperation(UnaryOperation unaryOpExpr, Void unused) {
        return visit(unaryOpExpr.getOperand(), null) == null ? null : unaryOpExpr.getType();
    }

    @Override
    protected @Nullable TypeMirror visitUnknown(Unknown unknownExpr, Void unused) {
        // The string of an Unknown that was created from an expression is the source text of that
        // expression.  The string "?" of any other one does not denote it.
        return unknownExpr.hasOriginalExpression() ? unknownExpr.getType() : null;
    }

    @Override
    protected TypeMirror visitClassName(ClassName classNameExpr, Void unused) {
        return classNameExpr.getType();
    }

    @Override
    protected TypeMirror visitFormalParameter(FormalParameter parameterExpr, Void unused) {
        return parameterExpr.getType();
    }

    @Override
    protected TypeMirror visitLocalVariable(LocalVariable localVarExpr, Void unused) {
        return localVarExpr.getType();
    }

    @Override
    protected TypeMirror visitThisReference(ThisReference thisExpr, Void unused) {
        return thisExpr.getType();
    }

    @Override
    protected TypeMirror visitSuperReference(SuperReference superExpr, Void unused) {
        return superExpr.getType();
    }

    @Override
    protected TypeMirror visitValueLiteral(ValueLiteral literalExpr, Void unused) {
        return literalExpr.getType();
    }
}
