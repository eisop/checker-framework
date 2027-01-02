package org.checkerframework.checker.test.junit;

import org.checkerframework.checker.index.upperbound.OffsetEquation;
import org.junit.Assert;
import org.junit.Test;

/** Tests for {@link OffsetEquation}. */
public class OffsetEquationTest {

    /**
     * Returns the offset equation of an expression that has one.
     *
     * @param expression a Java expression
     * @return the offset equation of the expression
     */
    private static OffsetEquation offset(String expression) {
        OffsetEquation equation = OffsetEquation.createOffsetFromJavaExpression(expression);
        Assert.assertFalse(expression, equation.hasError());
        return equation;
    }

    /**
     * Checks that two expressions have equal offset equations.
     *
     * @param expression1 a Java expression
     * @param expression2 a Java expression
     */
    private static void assertSame(String expression1, String expression2) {
        Assert.assertEquals(offset(expression1), offset(expression2));
        Assert.assertEquals(offset(expression1).hashCode(), offset(expression2).hashCode());
        Assert.assertEquals(offset(expression1).toString(), offset(expression2).toString());
    }

    /**
     * Checks that two expressions have different offset equations.
     *
     * @param expression1 a Java expression
     * @param expression2 a Java expression
     */
    private static void assertDifferent(String expression1, String expression2) {
        Assert.assertNotEquals(offset(expression1), offset(expression2));
        Assert.assertNotEquals(offset(expression2), offset(expression1));
    }

    /** The order of the terms does not matter, but their number does. */
    @Test
    public void repeatedTerms() {
        assertSame("a + a + b", "b + a + a");
        assertSame("a + a + b", "a + b + a");
        assertDifferent("a + a + b", "a + b + b");
        assertSame("x - a - a - b", "x - b - a - a");
        assertDifferent("x - a - a - b", "x - a - b - b");
        assertDifferent("a - b", "b - a");
        assertDifferent("a + 1", "a + 2");
    }

    /** An added and a subtracted occurrence of a term cancel each other. */
    @Test
    public void cancellation() {
        assertSame("a + a + b - a", "a + b");
        assertSame("a - a - a", "-a");
        assertSame("a - (a + b) + b", "0");
        assertDifferent("a + a - b", "a - b");
    }

    /** The result of {@code copyAdd} is equal to the offset of the sum. */
    @Test
    public void copyAdd() {
        Assert.assertEquals(offset("b + a + a"), offset("a").copyAdd('+', offset("a + b")));
        Assert.assertEquals(offset("-b - a"), offset("a").copyAdd('-', offset("a + a + b")));
        Assert.assertEquals(OffsetEquation.ZERO, offset("a + b").copyAdd('-', offset("b + a")));
    }

    /** An int constant is not wrapped, because the expression can be a long. */
    @Test
    public void constants() {
        assertSame("2147483646 + 1", "2147483647");
        assertSame("-2147483647 - 1", "-2147483648");
        assertSame("2147483647 + x + 1 - 2", "x + 2147483646");
        for (String expression :
                new String[] {
                    "2147483647 + 1",
                    "-2147483648 - 1",
                    "x - -2147483648",
                    "1L + 2000000000 + 2000000000",
                    "1.5",
                    "x + 1.5",
                    "x +"
                }) {
            OffsetEquation equation = OffsetEquation.createOffsetFromJavaExpression(expression);
            Assert.assertTrue(expression, equation.hasError());
            Assert.assertNotEquals(OffsetEquation.ZERO, equation);
        }
    }

    /** The string of an offset equation has the same offset equation. */
    @Test
    public void strings() {
        for (String expression :
                new String[] {
                    "a - (b - c) - 1",
                    "-(a / b) + 1",
                    "x - -a / b",
                    "(a << 1) + 1",
                    "a << 1 + 1",
                    "2 * (a + 1) - #1",
                    "x + -2147483648",
                    "-2147483648",
                    "s.indexOf('+') - '+'",
                    "f(a - 1, \"-\") + g[i + 1]"
                }) {
            assertSame(expression, offset(expression).toString());
        }
    }
}
