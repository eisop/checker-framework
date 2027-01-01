// Signs and operator precedence in the expressions of @LessThan and in the offsets of @LTLengthOf.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.NonNegative;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue3189Signs {
    @Pure
    static int f(int x) {
        return x;
    }

    static void minusMinus(@LessThan("5 - -5") int n) {
        int same = (@LessThan("10") int) n;
        int sameSum = (@LessThan("9 - -1") int) n;
        // :: warning: (cast.unsafe)
        int less = (@LessThan("1 - -1") int) n;
    }

    static void plusMinus(@LessThan("7 + -5") int n) {
        int same = (@LessThan("2") int) n;
        int sameSum = (@LessThan("5 + -3") int) n;
        // :: warning: (cast.unsafe)
        int less = (@LessThan("7 + -6") int) n;
    }

    static void variables(int a, int b, @LessThan("#1 - -#2") int n, @LessThan("#1 + -#2") int m) {
        int sum = (@LessThan("b + a") int) n;
        // :: warning: (cast.unsafe)
        int notSum = (@LessThan("a - b") int) n;
        int difference = (@LessThan("a - b") int) m;
        // :: warning: (cast.unsafe)
        int notDifference = (@LessThan("a + b") int) m;
    }

    static void charLiterals(@LessThan("'-' - -'+'") int n, @LessThan("'-' + -'+'") int m) {
        // '-' is 45 and '+' is 43.
        int sum = (@LessThan("88") int) n;
        // :: warning: (cast.unsafe)
        int notSum = (@LessThan("2") int) n;
        int difference = (@LessThan("2") int) m;
        // :: warning: (cast.unsafe)
        int notDifference = (@LessThan("1") int) m;
    }

    // The sign in `a * -1` is part of the product.
    static void product(int a, @LessThan("#1 * -1 + 1") int n) {
        int same = (@LessThan("1 + a * -1") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a * -2 + 2") int) n;
    }

    // The signs in an argument or an array index are not operators of the offset.
    static void nested(int a, int[] array, @LessThan("f(#1 + 5 + #1)") int n) {
        int same = (@LessThan("f(a + 5 + a)") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("f(a + a) + 5") int) n;
    }

    static void exponent(@LessThan("1.0E-6 + 1") int n, @LessThan("2 * 1.0E-5 + 1") int m) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1.0E-5") int) n;
        // :: warning: (cast.unsafe)
        int otherProduct = (@LessThan("2 * 1.0E-4") int) m;
        int sameProduct = (@LessThan("1 + 2 * 1.0E-5") int) m;
    }

    // An addition binds more tightly than a shift or a bitwise operator.
    static void shift(int a, @LessThan("#1 << 1 + 1") int n, @LessThan("#1 >>> 1 + 1") int m) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1 + a << 1") int) n;
        // :: warning: (cast.unsafe)
        int otherUnsigned = (@LessThan("1 + a >>> 1") int) m;
        // :: warning: (cast.unsafe)
        int otherSum = (@LessThan("(a << 1) + 1") int) n;
    }

    static void bitwise(int a, @LessThan("#1 & 3 + 1") int n) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1 + a & 3") int) n;
    }

    static void sumOfShift(int a, @LessThan("(#1 << 1) + 1") int n) {
        int same = (@LessThan("1 + (a << 1)") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a << 1 + 1") int) n;
    }

    static void negatedProduct(
            int a, int b, @LessThan("-#1 * #2 + 1") int n, @LessThan("-#1 / #2 + 1") int m) {
        int sameProduct = (@LessThan("1 - a * b") int) n;
        // :: warning: (cast.unsafe)
        int otherProduct = (@LessThan("1 + a * b") int) n;
        int sameQuotient = (@LessThan("1 + -a / b") int) m;
        // :: warning: (cast.unsafe)
        int otherQuotient = (@LessThan("1 + a / b") int) m;
    }

    static void byValue() {
        @LessThan("5 - -5") int less = 9;
        // :: error: (assignment.type.incompatible)
        @LessThan("5 - -5") int notLess = 10;
    }

    static void offset(int[] a, @NonNegative @LTLengthOf(value = "#1", offset = "1 - -1") int i) {
        a[i + 2] = 1;
        // :: error: (array.access.unsafe.high)
        a[i + 3] = 1;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "5 - -5") int j = i;
    }

    static void offsetShift(
            int[] a, int x, @LTLengthOf(value = "#1", offset = "#2 << 1 + 1") int i) {
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "1 + x << 1") int j = i;
    }

    static void negatedVariable(int[] a, @IndexFor("#1") int i, int x) {
        @LTLengthOf(value = "a", offset = "x") int j = i + -x;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "-x") int k = i + -x;
    }

    static void negatedInSum(int[] a, @IndexFor("#1") int i, int x) {
        @LTLengthOf(value = "a", offset = "x - 5") int j = i + (-x + 5);
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "x + 5") int k = i + (-x + 5);
    }
}
