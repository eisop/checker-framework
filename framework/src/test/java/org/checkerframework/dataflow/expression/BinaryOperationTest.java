package org.checkerframework.dataflow.expression;

import com.sun.source.tree.Tree;
import com.sun.tools.javac.main.JavaCompiler;
import com.sun.tools.javac.main.Option;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.List;
import com.sun.tools.javac.util.Options;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/**
 * Tests that {@link BinaryOperation#equals(Object)} and {@link BinaryOperation#hashCode()} stay
 * consistent with each other (see the contract of {@link Object#hashCode()}), in particular for
 * commutative operators, where {@code equals} considers {@code a OP b} and {@code b OP a} equal.
 */
public class BinaryOperationTest {

    /** The {@code int} type, used as both the operand type and the result type below. */
    private TypeMirror intType;

    /** The {@code long} type. */
    private TypeMirror longType;

    /** The {@code String} type. */
    private TypeMirror stringType;

    /** A {@code ValueLiteral} operand with value {@code 1}. */
    private JavaExpression one;

    /** A {@code ValueLiteral} operand with value {@code 2}, distinct from {@link #one}. */
    private JavaExpression two;

    /**
     * Builds a minimal {@link ProcessingEnvironment} (following the same approach as {@code
     * AnnotationBuilderTest}) so that a real {@link TypeMirror} is available for the operands and
     * result type of the {@link BinaryOperation}s under test.
     */
    @Before
    public void setUp() {
        Context context = new Context();
        // Set source and target to 8, as in AnnotationBuilderTest.
        Options options = Options.instance(context);
        options.put(Option.SOURCE, "8");
        options.put(Option.TARGET, "8");

        ProcessingEnvironment env = JavacProcessingEnvironment.instance(context);
        JavaCompiler javac = JavaCompiler.instance(context);
        // Even though source/target are set to 8, the modules in the JavaCompiler
        // need to be initialized by setting the list of modules to nil.
        javac.initModules(List.nil());
        javac.enterDone();

        intType = env.getTypeUtils().getPrimitiveType(TypeKind.INT);
        longType = env.getTypeUtils().getPrimitiveType(TypeKind.LONG);
        stringType = env.getElementUtils().getTypeElement("java.lang.String").asType();
        one = new ValueLiteral(intType, 1);
        two = new ValueLiteral(intType, 2);
    }

    /** Checks that {@code equals} considers {@code 1 + 2} and {@code 2 + 1} equal. */
    @Test
    public void commutativeEqualsIsOrderIndependent() {
        BinaryOperation oneTwo = new BinaryOperation(intType, Tree.Kind.PLUS, one, two);
        BinaryOperation twoOne = new BinaryOperation(intType, Tree.Kind.PLUS, two, one);
        Assert.assertEquals(oneTwo, twoOne);
    }

    /**
     * Checks that {@code hashCode} agrees with {@code equals}: since {@code 1 + 2} and {@code 2 +
     * 1} are equal, they must hash identically. This is the contract violation reported in issue
     * #1653.
     */
    @Test
    public void commutativeHashCodeIsOrderIndependent() {
        BinaryOperation oneTwo = new BinaryOperation(intType, Tree.Kind.PLUS, one, two);
        BinaryOperation twoOne = new BinaryOperation(intType, Tree.Kind.PLUS, two, one);
        Assert.assertEquals(
                "equal commutative BinaryOperations must have equal hash codes",
                oneTwo.hashCode(),
                twoOne.hashCode());
    }

    /** Checks that {@code equals} distinguishes {@code 1 - 2} from {@code 2 - 1}. */
    @Test
    public void nonCommutativeEqualsIsOrderSensitive() {
        BinaryOperation oneTwo = new BinaryOperation(intType, Tree.Kind.MINUS, one, two);
        BinaryOperation twoOne = new BinaryOperation(intType, Tree.Kind.MINUS, two, one);
        Assert.assertNotEquals(oneTwo, twoOne);
    }

    /**
     * Checks that {@code hashCode} remains order-sensitive for a non-commutative operator, i.e.
     * that the fix for commutative operators did not make {@code hashCode} order-independent in
     * general.
     */
    @Test
    public void nonCommutativeHashCodeIsOrderSensitive() {
        BinaryOperation oneTwo = new BinaryOperation(intType, Tree.Kind.MINUS, one, two);
        BinaryOperation twoOne = new BinaryOperation(intType, Tree.Kind.MINUS, two, one);
        Assert.assertNotEquals(oneTwo.hashCode(), twoOne.hashCode());
    }

    /** Checks that a string concatenation is not commutative. */
    @Test
    public void stringConcatenationIsNotCommutative() {
        BinaryOperation oneTwo = new BinaryOperation(stringType, Tree.Kind.PLUS, one, two);
        BinaryOperation twoOne = new BinaryOperation(stringType, Tree.Kind.PLUS, two, one);
        Assert.assertNotEquals(oneTwo, twoOne);
    }

    /** Checks that {@code toString} writes the parentheses that Java needs. */
    @Test
    public void toStringHasParentheses() {
        JavaExpression sum = new BinaryOperation(intType, Tree.Kind.PLUS, one, two);
        JavaExpression difference = new BinaryOperation(intType, Tree.Kind.MINUS, one, two);
        assertString("(1 + 2) * 1", Tree.Kind.MULTIPLY, sum, one);
        assertString("1 * (1 + 2)", Tree.Kind.MULTIPLY, one, sum);
        assertString("1 - 2 - 1", Tree.Kind.MINUS, difference, one);
        assertString("1 - (1 - 2)", Tree.Kind.MINUS, one, difference);
        assertString("1 + 1 + 2", Tree.Kind.PLUS, one, sum);
        assertString("1 + (1 - 2)", Tree.Kind.PLUS, one, difference);
        assertString("1 + 2 << 1", Tree.Kind.LEFT_SHIFT, sum, one);
        Assert.assertEquals(
                "1 + (1 + 2)",
                new BinaryOperation(stringType, Tree.Kind.PLUS, one, sum).toString());
        JavaExpression negation = new UnaryOperation(intType, Tree.Kind.UNARY_MINUS, sum);
        Assert.assertEquals("-(1 + 2)", negation.toString());
        Assert.assertEquals(
                "-(-(1 + 2))",
                new UnaryOperation(intType, Tree.Kind.UNARY_MINUS, negation).toString());
    }

    /** Checks that {@code toString} keeps the grouping of products, quotients, and remainders. */
    @Test
    public void toStringKeepsGroupingOfProducts() {
        JavaExpression three = new ValueLiteral(intType, 3);
        JavaExpression product = new BinaryOperation(intType, Tree.Kind.MULTIPLY, two, three);
        JavaExpression quotient = new BinaryOperation(intType, Tree.Kind.DIVIDE, two, three);
        JavaExpression remainder = new BinaryOperation(intType, Tree.Kind.REMAINDER, two, three);
        assertString("1 * (2 * 3)", Tree.Kind.MULTIPLY, one, product);
        assertString("1 * (2 / 3)", Tree.Kind.MULTIPLY, one, quotient);
        assertString("1 / (2 * 3)", Tree.Kind.DIVIDE, one, product);
        assertString("1 % (2 * 3)", Tree.Kind.REMAINDER, one, product);
        assertString("2 * 3 / 1", Tree.Kind.DIVIDE, product, one);
        // The last operator of the right operand is `*`, but another one is not.
        for (JavaExpression start : new JavaExpression[] {quotient, remainder}) {
            JavaExpression right = new BinaryOperation(intType, Tree.Kind.MULTIPLY, start, two);
            assertString("1 * (" + start + " * 2)", Tree.Kind.MULTIPLY, one, right);
        }
        for (Tree.Kind kind : new Tree.Kind[] {Tree.Kind.DIVIDE, Tree.Kind.REMAINDER}) {
            JavaExpression start = new BinaryOperation(intType, kind, product, one);
            JavaExpression right = new BinaryOperation(intType, Tree.Kind.MULTIPLY, start, two);
            assertString("1 * (" + start + " * 2)", Tree.Kind.MULTIPLY, one, right);
        }
    }

    /** Checks that only the grouping of int additions is dropped. */
    @Test
    public void toStringDropsGroupingOfIntSums() {
        JavaExpression difference = new BinaryOperation(intType, Tree.Kind.MINUS, one, two);
        JavaExpression sum = new BinaryOperation(intType, Tree.Kind.PLUS, difference, two);
        assertString("1 + 1 - 2 + 2", Tree.Kind.PLUS, one, sum);
        assertString("1 - (1 - 2 + 2)", Tree.Kind.MINUS, one, sum);
        // An int addition can overflow before it is promoted to long.
        Assert.assertEquals(
                "1 + (1 - 2 + 2)",
                new BinaryOperation(longType, Tree.Kind.PLUS, one, sum).toString());
    }

    /**
     * Checks the string of an int operation.
     *
     * @param expected the expected string
     * @param kind the operator
     * @param left the left operand
     * @param right the right operand
     */
    private void assertString(
            String expected, Tree.Kind kind, JavaExpression left, JavaExpression right) {
        Assert.assertEquals(expected, new BinaryOperation(intType, kind, left, right).toString());
    }
}
