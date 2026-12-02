package org.checkerframework.framework.util.typeinference8.util;

import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.UnionType;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/** Util for checked exception constraints. */
public class CheckedExceptionsUtil {

    /** Don't use. */
    private CheckedExceptionsUtil() {}

    /**
     * Returns true iff {@code type} is a checked exception, that is, it is neither a subtype of
     * {@code RuntimeException} nor of {@code Error} (JLS 11.1.1).
     *
     * @param type a type to check
     * @param context the context
     * @return true iff {@code type} is a checked exception
     */
    private static boolean isCheckedException(TypeMirror type, Java8InferenceContext context) {
        Types types = context.env.getTypeUtils();
        return !types.isSubtype(type, context.runtimeEx) && !types.isSubtype(type, context.error);
    }

    /**
     * Returns a list of checked exception types that can be thrown by the lambda.
     *
     * @param lambda an expression
     * @param context inference context
     * @return a list of types of checked exceptions that can be thrown by the lambda
     */
    public static List<AnnotatedTypeMirror> thrownCheckedExceptionsATM(
            LambdaExpressionTree lambda, Java8InferenceContext context) {
        @Nullable List<AnnotatedTypeMirror> result =
                new CheckedExceptionATMVisitor(context).scan(lambda.getBody(), null);
        return result != null ? result : Collections.emptyList();
    }

    /**
     * Helper class for gathering the types of checked exceptions in a lambda. See
     * https://docs.oracle.com/javase/specs/jls/se9/html/jls-11.html#jls-11.2.2
     */
    private static class CheckedExceptionATMVisitor
            extends TreeScanner<@Nullable List<AnnotatedTypeMirror>, Void> {

        /** The context. */
        private final Java8InferenceContext context;

        /**
         * The checked exceptions that the try block of its catch clause can throw and that the
         * catch clause catches, for each exception parameter. A {@code throw} of a final or
         * effectively final exception parameter throws only these (JLS 11.2.2).
         */
        private final IdentityHashMap<Element, List<AnnotatedTypeMirror>> caughtExceptions =
                new IdentityHashMap<>();

        /**
         * Creates the visitor.
         *
         * @param context the context
         */
        private CheckedExceptionATMVisitor(Java8InferenceContext context) {
            this.context = context;
        }

        @Override
        public List<AnnotatedTypeMirror> reduce(
                List<AnnotatedTypeMirror> r1, List<AnnotatedTypeMirror> r2) {
            if (r1 == null) {
                return r2;
            }
            if (r2 == null) {
                return r1;
            }
            r1.addAll(r2);
            return r1;
        }

        /**
         * Returns null: the exceptions thrown in the body of a nested lambda are not thrown by the
         * enclosing lambda.
         */
        @Override
        public @Nullable List<AnnotatedTypeMirror> visitLambdaExpression(
                LambdaExpressionTree node, Void aVoid) {
            return null;
        }

        /**
         * Returns null: the exceptions thrown in the methods and initializers of a local or
         * anonymous class are not thrown by the enclosing lambda. The exceptions of the constructor
         * of an anonymous class are those of the class instance creation, see {@link
         * #visitNewClass}.
         */
        @Override
        public @Nullable List<AnnotatedTypeMirror> visitClass(ClassTree node, Void aVoid) {
            return null;
        }

        @Override
        public List<AnnotatedTypeMirror> visitTry(TryTree node, Void aVoid) {
            // The catch clauses catch the exceptions of the block and of the resources, including
            // those of the implicit calls to close (JLS 14.20.3.2).
            List<AnnotatedTypeMirror> results = scan(node.getBlock(), aVoid);
            results = reduce(results, scan(node.getResources(), aVoid));
            if (results == null) {
                results = new ArrayList<>();
            }
            for (Tree resource : node.getResources()) {
                addCloseExceptions(resource, results);
            }

            List<AnnotatedTypeMirror> uncaught = new ArrayList<>(results);
            for (CatchTree catchTree : node.getCatches()) {
                List<AnnotatedTypeMirror> caught = new ArrayList<>(uncaught);
                removeAssignable(TreeUtils.typeOf(catchTree.getParameter()), uncaught);
                caught.removeAll(uncaught);
                caughtExceptions.put(
                        TreeUtils.elementFromDeclaration(catchTree.getParameter()), caught);
            }
            if (!results.isEmpty()) {
                for (CatchTree catchTree : node.getCatches()) {
                    // Remove any type that would be caught.
                    removeAssignable(TreeUtils.typeOf(catchTree.getParameter()), results);
                }
            }
            // scan returns null for a tree that throws nothing, such as an empty finally block.
            results = reduce(results, scan(node.getCatches(), aVoid));
            results = reduce(results, scan(node.getFinallyBlock(), aVoid));

            return results;
        }

        /**
         * Adds the checked exceptions thrown by the {@code close} method of the given resource of a
         * {@code try}-with-resources statement to {@code results}.
         *
         * @param resource a resource: a variable declaration or an expression
         * @param results a list of thrown exception types; side-effected by this method
         */
        private void addCloseExceptions(Tree resource, List<AnnotatedTypeMirror> results) {
            AnnotatedTypeMirror resourceType =
                    resource instanceof VariableTree
                            ? context.typeFactory.getAnnotatedType(
                                    TreeUtils.elementFromDeclaration((VariableTree) resource))
                            : context.typeFactory.getAnnotatedType((ExpressionTree) resource);
            ExecutableElement close = findClose(resourceType.getUnderlyingType());
            if (close == null) {
                return;
            }
            AnnotatedExecutableType closeType =
                    AnnotatedTypes.asMemberOf(
                            context.env.getTypeUtils(), context.typeFactory, resourceType, close);
            for (AnnotatedTypeMirror type : closeType.getThrownTypes()) {
                if (isCheckedException(type, context)) {
                    results.add(type);
                }
            }
        }

        /**
         * Returns the {@code close} method without parameters of the given type that no other such
         * method of the type overrides, or null if there is none.
         *
         * @param type the type of a resource
         * @return the {@code close} method of {@code type}, or null
         */
        private @Nullable ExecutableElement findClose(TypeMirror type) {
            TypeMirror erased = context.env.getTypeUtils().erasure(type);
            if (erased.getKind() != TypeKind.DECLARED) {
                return null;
            }
            TypeElement typeElement = (TypeElement) ((DeclaredType) erased).asElement();
            Elements elements = context.env.getElementUtils();
            List<ExecutableElement> closes = new ArrayList<>();
            for (Element member : elements.getAllMembers(typeElement)) {
                if (member.getKind() == ElementKind.METHOD
                        && member.getSimpleName().contentEquals("close")
                        && ((ExecutableElement) member).getParameters().isEmpty()) {
                    closes.add((ExecutableElement) member);
                }
            }
            for (ExecutableElement candidate : closes) {
                boolean overridden = false;
                for (ExecutableElement other : closes) {
                    if (!other.equals(candidate)
                            && elements.overrides(other, candidate, typeElement)) {
                        overridden = true;
                        break;
                    }
                }
                if (!overridden) {
                    return candidate;
                }
            }
            return null;
        }

        /**
         * If any type in {@code thrownExceptionTypes} is assignable to {@code type}, then remove it
         * from the list.
         *
         * @param type an exception type
         * @param thrownExceptionTypes a list of thrown exception types; side-effected by this
         *     method
         */
        private void removeAssignable(
                TypeMirror type, List<AnnotatedTypeMirror> thrownExceptionTypes) {
            if (thrownExceptionTypes.isEmpty()) {
                return;
            }
            if (type.getKind() == TypeKind.UNION) {
                for (TypeMirror altern : ((UnionType) type).getAlternatives()) {
                    removeAssignable(altern, thrownExceptionTypes);
                }
            } else {
                for (AnnotatedTypeMirror thrownType : new ArrayList<>(thrownExceptionTypes)) {
                    if (context.env
                            .getTypeUtils()
                            .isAssignable(thrownType.getUnderlyingType(), type)) {
                        thrownExceptionTypes.remove(thrownType);
                    }
                }
            }
        }

        @Override
        public List<AnnotatedTypeMirror> visitThrow(ThrowTree node, Void aVoid) {
            List<AnnotatedTypeMirror> result = super.visitThrow(node, aVoid);
            if (result == null) {
                result = new ArrayList<>();
            }
            ExpressionTree expression = TreeUtils.withoutParens(node.getExpression());
            if (expression instanceof IdentifierTree) {
                Element element = TreeUtils.elementFromUse(expression);
                List<AnnotatedTypeMirror> caught = caughtExceptions.get(element);
                if (caught != null
                        && (ElementUtils.isFinal(element)
                                || ElementUtils.isEffectivelyFinal(element))) {
                    // A precise rethrow: the parameter can hold only an exception that the catch
                    // clause catches from its try block, or an unchecked exception.
                    result.addAll(caught);
                    return result;
                }
            }
            AnnotatedTypeMirror type = context.typeFactory.getAnnotatedType(node.getExpression());
            if (isCheckedException(type, context)) {
                result.add(type);
            }
            return result;
        }

        @Override
        public List<AnnotatedTypeMirror> visitMethodInvocation(
                MethodInvocationTree node, Void aVoid) {
            List<AnnotatedTypeMirror> result = super.visitMethodInvocation(node, aVoid);
            if (result == null) {
                result = new ArrayList<>();
            }
            AnnotatedExecutableType method = context.typeFactory.methodFromUse(node).executableType;
            for (AnnotatedTypeMirror type : method.getThrownTypes()) {
                if (isCheckedException(type, context)) {
                    result.add(type);
                }
            }
            return result;
        }

        @Override
        public List<AnnotatedTypeMirror> visitNewClass(NewClassTree node, Void aVoid) {
            List<AnnotatedTypeMirror> result = super.visitNewClass(node, aVoid);
            if (result == null) {
                result = new ArrayList<>();
            }
            AnnotatedExecutableType method =
                    context.typeFactory.constructorFromUse(node).executableType;

            for (AnnotatedTypeMirror type : method.getThrownTypes()) {
                if (isCheckedException(type, context)) {
                    result.add(type);
                }
            }
            return result;
        }
    }

    /**
     * Returns true iff {@code type} is a checked exception.
     *
     * @param type a type to check
     * @param context the context
     * @return true iff {@code type} is a checked exception
     */
    private static boolean isCheckedException(
            AnnotatedTypeMirror type, Java8InferenceContext context) {
        return isCheckedException(type.getUnderlyingType(), context);
    }
}
