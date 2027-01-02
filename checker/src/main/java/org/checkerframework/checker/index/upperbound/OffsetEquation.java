package org.checkerframework.checker.index.upperbound;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.InstanceOfTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.common.value.ValueAnnotatedTypeFactory;
import org.checkerframework.common.value.ValueCheckerUtils;
import org.checkerframework.dataflow.cfg.node.Node;
import org.checkerframework.dataflow.cfg.node.NumericalAdditionNode;
import org.checkerframework.dataflow.cfg.node.NumericalMinusNode;
import org.checkerframework.dataflow.cfg.node.NumericalSubtractionNode;
import org.checkerframework.dataflow.expression.JavaExpression;
import org.checkerframework.dataflow.expression.Unknown;
import org.checkerframework.framework.util.dependenttypes.DependentTypesError;
import org.checkerframework.javacutil.AnnotationProvider;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;
import org.checkerframework.javacutil.javacparse.JavacParse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * An offset equation is 2 multisets of Java expression strings, one of added terms and one of
 * subtracted terms, and a single integer constant. The Java expression strings have been
 * standardized and viewpoint-adapted.
 *
 * <p>The terms are integers, whose types are unknown. An offset equation reorders them, so it
 * assumes that the addition of terms does not overflow, as the Index Checker does. Two expressions
 * with equal offset equations always have the same value only if all their additions are int
 * additions.
 *
 * <p>An OffsetEquation is mutable.
 */
public class OffsetEquation {
    /** The equation for 0 (zero). */
    public static final OffsetEquation ZERO = createOffsetForInt(0);

    /** The equation for -1. */
    public static final OffsetEquation NEG_1 = createOffsetForInt(-1);

    /** The equation for 1. */
    public static final OffsetEquation ONE = createOffsetForInt(1);

    /** Mutable sorted list of terms that have been added to this. */
    private final List<String> addedTerms;

    /** Mutable sorted list of terms that have been subtracted from this. */
    private final List<String> subtractedTerms;

    /** The integer offset. */
    private int intValue;

    /** Non-null if an error has occurred. */
    private @Nullable String error;

    /** Create a new OffsetEquation. */
    private OffsetEquation() {
        addedTerms = new ArrayList<>(1);
        subtractedTerms = new ArrayList<>(1);
        this.intValue = 0;
        this.error = null;
    }

    /**
     * Create a new OffsetEquation that is a copy of the given one.
     *
     * @param other the OffsetEquation to copy
     */
    protected OffsetEquation(OffsetEquation other) {
        this.addedTerms = new ArrayList<>(other.addedTerms);
        this.subtractedTerms = new ArrayList<>(other.subtractedTerms);
        this.intValue = other.intValue;
        this.error = other.error;
    }

    public boolean hasError() {
        return error != null;
    }

    public @Nullable String getError() {
        return error;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        OffsetEquation that = (OffsetEquation) o;

        if (intValue != that.intValue) {
            return false;
        }
        return addedTerms.equals(that.addedTerms)
                && subtractedTerms.equals(that.subtractedTerms)
                && Objects.equals(error, that.error);
    }

    @Override
    public int hashCode() {
        return Objects.hash(addedTerms, subtractedTerms, intValue, error);
    }

    @Override
    public String toString() {
        if (addedTerms.isEmpty() && subtractedTerms.isEmpty()) {
            return String.valueOf(intValue);
        }
        StringBuilder sb = new StringBuilder(String.join(" + ", addedTerms));
        for (String term : subtractedTerms) {
            boolean isFirst = sb.length() == 0;
            sb.append(isFirst ? "-" : " - ");
            // `--x / y` is not the negation of `-x / y`. `-x / y` is not that of `x / y` if x is
            // Integer.MIN_VALUE.
            if (term.startsWith("-") || (isFirst && (term.contains("/") || term.contains("%")))) {
                sb.append('(').append(term).append(')');
            } else {
                sb.append(term);
            }
        }
        if (intValue != 0) {
            // The negation of Integer.MIN_VALUE is not an int.
            boolean isAdded = intValue > 0 || intValue == Integer.MIN_VALUE;
            sb.append(isAdded ? " + " : " - ").append(isAdded ? intValue : -intValue);
        }
        return sb.toString();
    }

    /**
     * Makes a copy of this offset and removes any added terms that are accesses to the length of
     * the listed sequences. If any terms were removed, then the copy is returned. Otherwise, null
     * is returned.
     *
     * @param sequences list of sequences (arrays or strings)
     * @return a copy of this equation with array.length and string.length() removed or null if no
     *     array.lengths or string.length() could be removed
     */
    public @Nullable OffsetEquation removeSequenceLengths(List<String> sequences) {
        OffsetEquation copy = new OffsetEquation(this);
        boolean simplified = false;
        for (String sequence : sequences) {
            String arrayLen = sequence + ".length";
            if (addedTerms.contains(arrayLen)) {
                copy.addedTerms.remove(arrayLen);
                simplified = true;
            }
            String stringLen = sequence + ".length()";
            if (addedTerms.contains(stringLen)) {
                copy.addedTerms.remove(stringLen);
                simplified = true;
            }
        }
        return simplified ? copy : null;
    }

    /**
     * Adds or subtracts the other equation to a copy of this one.
     *
     * <p>If subtraction is specified, then every term in other is subtracted.
     *
     * @param op '-' for subtraction or '+' for addition
     * @param other equation to add or subtract
     * @return a copy of this equation +/- other
     */
    public OffsetEquation copyAdd(char op, OffsetEquation other) {
        assert op == '-' || op == '+';
        OffsetEquation copy = new OffsetEquation(this);
        if (op == '+') {
            copy.plus(other);
        } else {
            copy.minus(other);
        }
        return copy;
    }

    private void plus(OffsetEquation eq) {
        addInt(eq.intValue);
        for (String term : eq.addedTerms) {
            addTerm('+', term);
        }
        for (String term : eq.subtractedTerms) {
            addTerm('-', term);
        }
    }

    private void minus(OffsetEquation eq) {
        addInt(-1 * eq.intValue);
        for (String term : eq.addedTerms) {
            addTerm('-', term);
        }
        for (String term : eq.subtractedTerms) {
            addTerm('+', term);
        }
    }

    /**
     * Returns true if this equation is known to be less than or equal to the other equation.
     *
     * @param other equation
     * @return true if this equation is known to be less than or equal to the other equation
     */
    public boolean lessThanOrEqual(OffsetEquation other) {
        return (isInt() && other.isInt() && intValue <= other.getInt()) || this.equals(other);
    }

    /**
     * Returns true if this equation is a single int value.
     *
     * @return true if this equation is a single int value
     */
    public boolean isInt() {
        return addedTerms.isEmpty() && subtractedTerms.isEmpty();
    }

    /**
     * Returns the int value associated with this equation.
     *
     * <p>The equation may or may not have other terms. Use {@link #isInt()} to determine if the
     * equation is only this int value.
     *
     * @return the int value associated with this equation
     */
    public int getInt() {
        return intValue;
    }

    /**
     * Returns true if this equation is exactly -1.
     *
     * @return true if this equation is exactly -1
     */
    public boolean isNegOne() {
        return isInt() && getInt() == -1;
    }

    /**
     * Returns true if this equation non-negative.
     *
     * @return true if this equation non-negative
     */
    public boolean isNonNegative() {
        return isInt() && getInt() >= 0;
    }

    /**
     * Returns true if this equation is negative or zero.
     *
     * @return true if this equation is negative or zero
     */
    public boolean isNegativeOrZero() {
        return isInt() && getInt() <= 0;
    }

    /**
     * Adds the term to the added or subtracted terms of this equation, depending on operator, or
     * cancels the same term with the other operator.
     *
     * @param operator '+' or '-'
     * @param term a Java expression to add to this equation; it is not an int literal, an addition,
     *     or a subtraction
     */
    private void addTerm(char operator, String term) {
        if (operator == '-') {
            if (addedTerms.contains(term)) {
                addedTerms.remove(term);
            } else {
                subtractedTerms.add(term);
                subtractedTerms.sort(Comparator.naturalOrder());
            }
        } else if (operator == '+') {
            if (subtractedTerms.contains(term)) {
                subtractedTerms.remove(term);
            } else {
                addedTerms.add(term);
                addedTerms.sort(Comparator.naturalOrder());
            }
        } else {
            assert false;
        }
    }

    private void addInt(int value) {
        intValue += value;
    }

    /**
     * Returns the offset equation that is an int value or null if there isn't one.
     *
     * @param equationSet a set of offset equations
     * @return the offset equation that is an int value or null if there isn't one
     */
    public static @Nullable OffsetEquation getIntOffsetEquation(Set<OffsetEquation> equationSet) {
        for (OffsetEquation eq : equationSet) {
            if (eq.isInt()) {
                return eq;
            }
        }
        return null;
    }

    /**
     * Creates an offset equation that is only the int value specified.
     *
     * @param value int value of the equation
     * @return an offset equation that is only the int value specified
     */
    public static OffsetEquation createOffsetForInt(int value) {
        OffsetEquation equation = new OffsetEquation();
        equation.intValue = value;
        return equation;
    }

    /**
     * Creates an offset equation from the expressionEquation. Its int and char literals that are
     * added or subtracted are combined to one int value. Other operands of additions and
     * subtractions are terms of the equation. If the expressionEquation is the empty string, then
     * the offset equation returned is zero. If it cannot be parsed, if an operand is a
     * floating-point literal, or if the sum of the literals is not an int, then the offset equation
     * returned has an error.
     *
     * @param expressionEquation a Java expression
     * @return an offset equation created from expressionEquation
     */
    public static OffsetEquation createOffsetFromJavaExpression(String expressionEquation) {
        expressionEquation = expressionEquation.trim();
        OffsetEquation equation = new OffsetEquation();
        if (expressionEquation.isEmpty()) {
            return equation;
        }
        if (DependentTypesError.isExpressionError(expressionEquation)) {
            equation.error = expressionEquation;
            return equation;
        }
        // The two most frequent kinds of expressions need no parser.
        if (intPattern.matcher(expressionEquation).matches()) {
            equation.addInt(Integer.parseInt(expressionEquation));
            return equation;
        }
        if (namePattern.matcher(expressionEquation).matches()) {
            equation.addTerm('+', expressionEquation);
            return equation;
        }
        ExpressionTree tree = parse(expressionEquation);
        if (tree == null) {
            equation.error = expressionEquation;
        } else {
            equation.addExpression('+', tree);
        }
        return equation;
    }

    /** A regular expression that matches a decimal int value that has at most 9 digits. */
    private static final Pattern intPattern = Pattern.compile("-?(0|[1-9][0-9]{0,8})");

    /** A regular expression that matches a variable, a field access, or a formal parameter. */
    private static final Pattern namePattern = Pattern.compile("#[0-9]+|[a-zA-Z_$][\\w$.]*");

    /** A regular expression that matches a formal parameter such as "#1". */
    private static final Pattern parameterPattern = Pattern.compile("#([0-9]+)");

    /** A regular expression that matches the identifier that replaces a formal parameter. */
    private static final Pattern parameterIdentifierPattern =
            Pattern.compile("(?<![\\w$])_param_([0-9]+)(?![\\w$])");

    /**
     * Parses a Java expression, which can contain formal parameters such as "#1".
     *
     * @param expression a Java expression
     * @return the expression, or null if it cannot be parsed
     */
    private static @Nullable ExpressionTree parse(String expression) {
        // "#1" is not a Java expression, so replace it by an identifier.
        String javaExpression = parameterPattern.matcher(expression).replaceAll("_param_$1");
        try {
            return JavacParse.parseExpression(javaExpression).getTree();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Adds or subtracts an expression. If the sum of its literals is not an int, sets the error:
     * whether Java's result overflows depends on the types of the terms, which are unknown.
     *
     * @param operator '+' or '-'
     * @param tree the expression to add to or subtract from this equation
     */
    private void addExpression(char operator, ExpressionTree tree) {
        long constant = intValue + addTree(operator, tree);
        if (constant == (int) constant) {
            intValue = (int) constant;
        } else {
            error = "overflow: " + constant;
        }
    }

    /**
     * Adds or subtracts the terms of an expression, but not its int and char literals.
     *
     * @param operator '+' or '-'
     * @param tree the expression whose terms to add to or subtract from this equation
     * @return the sum of the literals to add to this equation
     */
    private long addTree(char operator, ExpressionTree tree) {
        switch (tree.getKind()) {
            case PARENTHESIZED:
                return addTree(operator, ((ParenthesizedTree) tree).getExpression());
            case PLUS:
                return addTree(operator, ((BinaryTree) tree).getLeftOperand())
                        + addTree(operator, ((BinaryTree) tree).getRightOperand());
            case MINUS:
                return addTree(operator, ((BinaryTree) tree).getLeftOperand())
                        + addTree(negate(operator), ((BinaryTree) tree).getRightOperand());
            case UNARY_PLUS:
                return addTree(operator, ((UnaryTree) tree).getExpression());
            case UNARY_MINUS:
                return addTree(negate(operator), ((UnaryTree) tree).getExpression());
            case INT_LITERAL:
                long intLiteral = (Integer) ((LiteralTree) tree).getValue();
                return operator == '-' ? -intLiteral : intLiteral;
            case CHAR_LITERAL:
                long charLiteral = (Character) ((LiteralTree) tree).getValue();
                return operator == '-' ? -charLiteral : charLiteral;
            case FLOAT_LITERAL:
            case DOUBLE_LITERAL:
                // An offset is an integer.
                error = tree.toString();
                return 0;
            default:
                String term = parameterIdentifierPattern.matcher(tree.toString()).replaceAll("#$1");
                if (!bindsTighterThanAddition(tree)) {
                    term = "(" + term + ")";
                } else if (term.startsWith("-") && isProduct(tree)) {
                    // `-x * y` is the negation of `x * y`. For a quotient or a remainder, this does
                    // not hold if x is Integer.MIN_VALUE.
                    operator = negate(operator);
                    term = term.substring(1);
                }
                addTerm(operator, term);
                return 0;
        }
    }

    /**
     * Returns true if an expression can be an operand of an addition without parentheses.
     *
     * @param tree an expression that is not an addition or subtraction
     * @return true if the expression can be an operand of an addition without parentheses
     */
    private static boolean bindsTighterThanAddition(ExpressionTree tree) {
        switch (tree.getKind()) {
            case MULTIPLY:
            case DIVIDE:
            case REMAINDER:
                return true;
            default:
                return !(tree instanceof BinaryTree
                        || tree instanceof ConditionalExpressionTree
                        || tree instanceof InstanceOfTree);
        }
    }

    /**
     * Returns true if an expression is a multiplication whose first operand is not a quotient or a
     * remainder.
     *
     * @param tree an expression
     * @return true if the expression is a multiplication without a leading quotient or remainder
     */
    private static boolean isProduct(ExpressionTree tree) {
        boolean result = false;
        while (tree.getKind() == Tree.Kind.MULTIPLY) {
            result = true;
            tree = ((BinaryTree) tree).getLeftOperand();
        }
        return result && !(tree instanceof BinaryTree);
    }

    /**
     * Returns the other operator.
     *
     * @param operator '+' or '-'
     * @return '-' for '+', and '+' for '-'
     */
    private static char negate(char operator) {
        return operator == '+' ? '-' : '+';
    }

    /**
     * If node is an int value known at compile time, then the returned equation is just the int
     * value or if op is '-', the return equation is the negation of the int value.
     *
     * <p>Otherwise, null is returned.
     *
     * @param node the Node from which to create an offset equation
     * @param factory an AnnotationTypeFactory
     * @param op '+' or '-'
     * @return an offset equation from value of known or null if the value isn't known
     */
    public static @Nullable OffsetEquation createOffsetFromNodesValue(
            Node node, ValueAnnotatedTypeFactory factory, char op) {
        assert op == '+' || op == '-';
        if (node.getTree() != null && TreeUtils.isExpressionTree(node.getTree())) {
            Long i = ValueCheckerUtils.getExactValue(node.getTree(), factory);
            if (i != null) {
                if (op == '-') {
                    i = -i;
                }
                OffsetEquation eq = new OffsetEquation();
                eq.addInt(i.intValue());
                return eq;
            }
        }
        return null;
    }

    /**
     * Creates an offset equation from the Node.
     *
     * <p>If node is an addition, subtraction, or negation, then this method is called recursively
     * on its operands, which are added or subtracted depending on the value of op.
     *
     * <p>Otherwise the return equation is created by converting the node to a {@link
     * org.checkerframework.dataflow.expression.JavaExpression} and then added as a term to the
     * returned equation. If op is '-' then it is a subtracted term. If the expression contains a
     * call of a method that is not pure, then the equation has an error.
     *
     * @param node the Node from which to create an offset equation
     * @param factory an AnnotationTypeFactory
     * @param op '+' or '-'
     * @return an offset equation from the Node
     */
    public static OffsetEquation createOffsetFromNode(
            Node node, AnnotationProvider factory, char op) {
        assert op == '+' || op == '-';
        OffsetEquation eq = new OffsetEquation();
        createOffsetFromNode(node, factory, eq, op);
        return eq;
    }

    /**
     * Updates an offset equation from a Node.
     *
     * @param node the Node from which to create an offset equation
     * @param factory an AnnotationTypeFactory
     * @param eq an OffsetEquation to update
     * @param op '+' or '-'
     */
    private static void createOffsetFromNode(
            Node node, AnnotationProvider factory, OffsetEquation eq, char op) {
        if (node instanceof NumericalAdditionNode) {
            NumericalAdditionNode addition = (NumericalAdditionNode) node;
            createOffsetFromNode(addition.getLeftOperand(), factory, eq, op);
            createOffsetFromNode(addition.getRightOperand(), factory, eq, op);
            return;
        }
        if (node instanceof NumericalSubtractionNode) {
            NumericalSubtractionNode subtraction = (NumericalSubtractionNode) node;
            createOffsetFromNode(subtraction.getLeftOperand(), factory, eq, op);
            createOffsetFromNode(subtraction.getRightOperand(), factory, eq, negate(op));
            return;
        }
        if (node instanceof NumericalMinusNode) {
            createOffsetFromNode(((NumericalMinusNode) node).getOperand(), factory, eq, negate(op));
            return;
        }

        if (TypesUtils.isFloatingPrimitive(node.getType())) {
            // An offset is an integer.
            eq.error = node.toString();
            return;
        }
        JavaExpression je = JavaExpression.fromNode(node);
        // The equation denotes the same value later only if the methods that `je` calls are
        // deterministic and have no side effects.
        ExpressionTree tree =
                je == null || je instanceof Unknown || !je.isPure(factory)
                        ? null
                        : parse(je.toString());
        if (tree == null) {
            eq.error = node.toString();
        } else {
            eq.addExpression(op, tree);
        }
    }
}
