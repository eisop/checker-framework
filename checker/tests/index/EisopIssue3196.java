// The parentheses of a nested sum matter for the offset of an index.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.NonNegative;

public class EisopIssue3196 {
    static void sum(int[] a, @NonNegative int i, @NonNegative int x) {
        if (i + x < a.length + 5) {
            // :: error: (array.access.unsafe.high)
            a[i + (x + 5)] = 1;
        }
        if (i + (x + 5) < a.length) {
            a[i + (x + 5)] = 1;
        }
    }

    static void product(int[] a, @NonNegative int i, int w, int h) {
        if (i + w * (h + 1) < a.length) {
            @LTLengthOf("a") int same = i + w * (h + 1);
            // :: error: (assignment.type.incompatible)
            @LTLengthOf("a") int other = i + w * h + 1;
        }
    }

    static void shift(int[] a, @IndexFor("#1") int i, int x) {
        int shifted = i + (x << 2);
        @LTLengthOf("a") int same = shifted - (x << 2);
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int other = shifted - (x << 1);
    }

    static void written(int a, int b, int c, @LessThan("#1 - (#2 - #3)") int n) {
        int same = (@LessThan("a - b + c") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a - b - c") int) n;
    }

    static void writtenProduct(int a, int b, @LessThan("#1 * (#2 + 1)") int n) {
        int same = (@LessThan("a * (b + 1)") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a * b + 1") int) n;
    }

    // Parentheses around the operand of a sum do not matter.
    static void lessThanSum(int a, int b, @LessThan("#1 + (#2 + 1)") int n) {}

    static void callLessThanSum(int a, int b, int n) {
        if (n < a + b + 1) {
            lessThanSum(a, b, n);
        }
    }

    static void lessThanOrEqual(int a, int n) {
        if (n <= a << 1) {
            @LessThan("(a << 1) + 1") int same = n;
            // :: error: (assignment.type.incompatible)
            @LessThan("a << 1 + 1") int other = n;
            @NonNegative int difference = (a << 1) - n;
        }
    }

    static void lessThanShift(int a, @LessThan("#1 << 1 + 1") int n) {
        // :: error: (assignment.type.incompatible)
        @NonNegative int difference = (a << 1) - n;
    }

    // The name of a variable can contain the internal name of a formal parameter.
    static void name(int[] a, @NonNegative int n_param_1, @NonNegative int i) {
        if (i + n_param_1 < a.length) {
            @LTLengthOf(value = "a", offset = "n_param_1") int j = i;
        }
    }

    static void repeatedTerms(int a, int b, @LessThan("#1 + #1 + #2 + 1") int n) {
        @NonNegative int same = (a + a + b) - n;
        // :: error: (assignment.type.incompatible)
        @NonNegative int other = (a + b + b) - n;
    }

    static void repeatedOffsets(
            int[] array, int a, int b, @LTLengthOf(value = "#1", offset = "-#2 - #2 - #3") int i) {
        @LTLengthOf(value = "array", offset = "-a - b - a") int same = i;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "array", offset = "-a - b - b") int other = i;
        @LTLengthOf(value = "array", offset = "-a") int cancelled = i - a - b;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "array", offset = "-b") int notCancelled = i - a - b;
    }

    static void repeatedCast(int a, int b, @LessThan("#1 + #1 - #2") int n) {
        int same = (@LessThan("a - b + a") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a - b") int) n;
    }

    // For a = 4, b = 3, c = 2, and d = 1, the bounds are 7 and 5.
    static void mixedProduct(int a, int b, int c, int d, @LessThan("#1 * #2 / #3 * #4 + 1") int n) {
        int same = (@LessThan("1 + a * b / c * d") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1 + a * (b / c * d)") int) n;
    }

    static void groupedProduct(
            int a, int b, int c, int d, @LessThan("#1 * (#2 % #3 * #4) + 1") int n) {
        int same = (@LessThan("1 + b % c * d * a") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1 + a * b % c * d") int) n;
    }

    static void productOffset(int[] array, @IndexFor("#1") int i, int a, int b, int c) {
        int k = i + a * (b / c * 2);
        @LTLengthOf("array") int same = k - a * (b / c * 2);
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("array") int other = k - a * b / c * 2;
    }
}
