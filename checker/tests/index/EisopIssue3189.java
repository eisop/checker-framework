// Literals in the offset of an index.  A char literal is its int value, even if the literal is a
// plus or minus sign.  A floating-point literal is not an offset.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.NonNegative;
import org.checkerframework.checker.index.qual.Positive;

public class EisopIssue3189 {
    static void negated(int[] a, @LTLengthOf(value = "#1", offset = "-'a'") int i) {
        // 'a' is 97.
        @LTLengthOf(value = "a", offset = "-97") int same = i;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "-96") int more = i;
    }

    static void written(int[] a, @NonNegative @LTLengthOf(value = "#1", offset = "'+' - 1") int i) {
        a[i + 42] = 1;
        // :: error: (array.access.unsafe.high)
        a[i + 43] = 1;
    }

    static void writtenEscape(
            int[] a, @NonNegative @LTLengthOf(value = "#1", offset = "'\\''") int i) {
        a[i + '\''] = 1;
        // The value of the literal is 39.
        a[i + 39] = 1;
        // :: error: (array.access.unsafe.high)
        a[i + 40] = 1;
    }

    static void letter(int[] a, @IndexFor("#1") int i) {
        // :: error: (array.access.unsafe.high)
        a[i + 'a'] = 1;
    }

    static void plus(int[] a, @IndexFor("#1") int i) {
        // '+' is 43.
        // :: error: (array.access.unsafe.high)
        a[i + '+'] = 1;
        @LTLengthOf(value = "a", offset = "-43") int same = i + '+';
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "-42") int more = i + '+';
    }

    static void minus(int[] a, @IndexFor("#1") int i) {
        // :: error: (array.access.unsafe.high)
        a['-' + i] = 1;
    }

    static void comparison(int[] a, @NonNegative int i) {
        if (i + '+' < a.length) {
            a[i + '+'] = 1;
            a[i + 43] = 1;
            // :: error: (array.access.unsafe.high)
            a[i + 44] = 1;
        }
        if (i - '+' < a.length) {
            // :: error: (array.access.unsafe.high)
            a[i] = 1;
        }
    }

    static void difference(int k, char c) {
        if (k < 'a') {
            @Positive int p = 'a' - k;
        }
        if (c <= 'z') {
            @NonNegative int n = 'z' - c;
        }
    }

    static void unknownDifference(@LessThan("0") int n, boolean b) {
        // The left operand is not an offset, so nothing is known about the difference.
        // :: error: (assignment.type.incompatible)
        @Positive int p = (b ? -100 : -200) - n;
    }

    static void rounded(int[] a, @IndexFor("#1") int i) {
        // :: error: (array.access.unsafe.high) :: error: (array.access.unsafe.low)
        a[(int) (i + 0.5)] = 1;
        // :: error: (array.access.unsafe.high) :: error: (array.access.unsafe.low)
        a[(int) (1.5f + i)] = 1;
    }

    static void writtenDouble(int[] a, @LTLengthOf(value = "#1", offset = "-1.5") int i) {}

    // :: error: (expression.unparsable.type.invalid)
    static void writtenBoolean(int[] a, @LTLengthOf(value = "#1", offset = "-true") int i) {}

    static void writtenString(
            // :: error: (expression.unparsable.type.invalid)
            int[] a, @LTLengthOf(value = "#1", offset = "-\"x\"") int i) {}

    // :: error: (expression.unparsable.type.invalid)
    static void writtenNull(int[] a, @LTLengthOf(value = "#1", offset = "-null") int i) {}

    // The value of an increment changes with each use.
    static void writtenIncrement(
            // :: error: (expression.unparsable.type.invalid)
            int[] a, int x, @LTLengthOf(value = "#1", offset = "#2++ - #2++") int i) {
        // :: error: (array.access.unsafe.high) :: error: (array.access.unsafe.low)
        a[i] = 1;
    }
}
