package org.checkerframework.checker.index;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;

import org.checkerframework.checker.index.qual.HasSubsequence;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.dataflow.expression.FieldAccess;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.expression.JavaExpressionParseUtil;
import org.checkerframework.framework.source.SourceChecker;
import org.checkerframework.framework.util.StringToJavaExpression;
import org.checkerframework.javacutil.TreeUtils;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.VariableElement;

/** Holds information from {@link HasSubsequence} annotations. */
public class Subsequence {

    /** Name of the Subsequence. */
    public final String array;

    /** First index of the subsequence in the backing sequence. */
    public final String from;

    /**
     * Index in the backing sequence immediately past the end of the subsequence. Null if {@link
     * #getSubsequenceFromReceiver} cannot express it at the field access; never null for a result
     * of {@link #getSubsequenceFromTree}.
     */
    public final @Nullable String to;

    /**
     * Creates a Subsequence.
     *
     * @param array the subsequence
     * @param from first index of the subsequence in the backing sequence
     * @param to index in the backing sequence immediately past the end of the subsequence, or null
     *     if it cannot be expressed
     */
    private Subsequence(String array, String from, @Nullable String to) {
        this.array = array;
        this.from = from;
        this.to = to;
    }

    /**
     * Returns a Subsequence representing the {@link HasSubsequence} annotation on the declaration
     * of {@code varTree} or null if there is not such annotation.
     *
     * <p>Note that this method does not standardize or viewpoint adapt the arguments to the
     * annotation, unlike getSubsequenceFromReceiver.
     *
     * @param varTree some tree
     * @param factory an AnnotatedTypeFactory
     * @return null or a new Subsequence from the declaration of {@code varTree}
     */
    public static @Nullable Subsequence getSubsequenceFromTree(
            Tree varTree, BaseAnnotatedTypeFactoryForIndexChecker factory) {

        if (!(varTree instanceof IdentifierTree
                || varTree instanceof MemberSelectTree
                || varTree instanceof VariableTree)) {
            return null;
        }

        Element element = TreeUtils.elementFromTree(varTree);
        AnnotationMirror hasSub = factory.getDeclAnnotation(element, HasSubsequence.class);
        return createSubsequence(hasSub, factory);
    }

    /**
     * Returns true if {@code valueTree} is a result expression of the value of the assignment or
     * variable declaration at the leaf of {@code path}, rather than the value itself. {@link
     * BaseTypeVisitor#commonAssignmentCheck(Tree, ExpressionTree, String, Object[])} checks each
     * result expression of an assigned conditional or switch expression with another call, but the
     * {@link HasSubsequence} checks depend only on the variable, so they are made once, for the
     * whole value.
     *
     * @param valueTree the value of a (pseudo-)assignment, or one of its result expressions
     * @param path the path to the tree that is being visited
     * @return true if {@code valueTree} is a result expression of the assigned value
     */
    @SuppressWarnings("interning:not.interned") // comparing AST nodes
    public static boolean isResultOfAssignedValue(ExpressionTree valueTree, TreePath path) {
        Tree leaf = path.getLeaf();
        ExpressionTree value;
        if (leaf instanceof AssignmentTree) {
            value = ((AssignmentTree) leaf).getExpression();
        } else if (leaf instanceof VariableTree) {
            value = ((VariableTree) leaf).getInitializer();
        } else {
            return false;
        }
        return value != null && value != valueTree;
    }

    /**
     * Factory method to create a representation of a subsequence.
     *
     * @param hasSub {@link HasSubsequence} annotation or null
     * @param factory the type factory
     * @return a new Subsequence object representing {@code hasSub} or null
     */
    private static @Nullable Subsequence createSubsequence(
            AnnotationMirror hasSub, BaseAnnotatedTypeFactoryForIndexChecker factory) {
        if (hasSub == null) {
            return null;
        }
        String from = factory.hasSubsequenceFromValue(hasSub);
        String to = factory.hasSubsequenceToValue(hasSub);
        String array = factory.hasSubsequenceSubsequenceValue(hasSub);

        return new Subsequence(array, from, to);
    }

    /**
     * Returns a Subsequence representing the {@link HasSubsequence} annotation on the declaration
     * of the field that {@code expr} accesses, viewpoint-adapted to that access. Returns null if
     * there is no such annotation or if its array or first index cannot be expressed at {@code
     * expr}. If only its end cannot be expressed, {@link #to} is null.
     *
     * @param expr an expression
     * @param factory an AnnotatedTypeFactory
     * @return a new Subsequence from the declaration of the field that {@code expr} accesses, or
     *     null if there is none or its array or first index cannot be expressed at {@code expr}
     */
    public static @Nullable Subsequence getSubsequenceFromReceiver(
            JavaExpression expr, BaseAnnotatedTypeFactoryForIndexChecker factory) {
        if (!(expr instanceof FieldAccess)) {
            return null;
        }

        FieldAccess fa = (FieldAccess) expr;
        VariableElement element = fa.getField();
        AnnotationMirror hasSub = factory.getDeclAnnotation(element, HasSubsequence.class);
        if (hasSub == null) {
            return null;
        }

        String array =
                standardizeAndViewpointAdapt(
                        factory.hasSubsequenceSubsequenceValue(hasSub), fa, factory.getChecker());
        String from =
                standardizeAndViewpointAdapt(
                        factory.hasSubsequenceFromValue(hasSub), fa, factory.getChecker());
        String to =
                standardizeAndViewpointAdapt(
                        factory.hasSubsequenceToValue(hasSub), fa, factory.getChecker());

        if (array == null || from == null) {
            // Without them, nothing is known about the array.
            return null;
        }
        return new Subsequence(array, from, to);
    }

    /**
     * Helper function to standardize and viewpoint-adapt a string at a given field access. Wraps
     * {@link JavaExpressionParseUtil#parse}. If a parse exception is encountered, this returns its
     * argument.
     *
     * @param s a Java expression string
     * @param fieldAccess the field access
     * @param checker used to parse the expression
     * @return the argument, standardized and viewpoint-adapted, or null if it cannot be expressed
     *     at the field access
     */
    private static @Nullable String standardizeAndViewpointAdapt(
            String s, FieldAccess fieldAccess, SourceChecker checker) {
        JavaExpression parseResult;
        try {
            parseResult = StringToJavaExpression.atFieldDecl(s, fieldAccess.getField(), checker);
        } catch (JavaExpressionParseException e) {
            return s;
        }

        JavaExpression adapted =
                parseResult.atFieldAccess(fieldAccess.getReceiver(), fieldAccess.getField());
        // Two different `Unknown`s have the same string.
        return adapted.containsUnknown() ? null : adapted.toString();
    }

    /**
     * Returns the additive inverse of the given String. That is, if the result of this method is
     * some String s', then s + s' == 0 will evaluate to true. Note that this relies on the fact
     * that the JavaExpression parser cannot parse multiplication, so it naively just changes '-' to
     * '+' and vice-versa.
     *
     * @param s a Java expression string
     * @return the negated string
     */
    public static String negateString(String s) {
        String original = s;
        String result = "";
        if (!original.startsWith("-")) {
            result += '-';
        }
        for (int i = 0; i < original.length(); i++) {
            char c = original.charAt(i);
            if (c == '-') {
                result += '+';
            } else if (c == '+') {
                result += '-';
            } else {
                result += c;
            }
        }
        return result;
    }

    @Override
    public String toString() {
        return "Subsequence(array=" + this.array + ", from=" + this.from + ", to=" + this.to + ")";
    }
}
