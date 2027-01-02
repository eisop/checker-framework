// Test case for https://github.com/eisop/checker-framework/issues/3197 :
// a bound on the operands of an arithmetic operation is not a bound on its result.

import org.checkerframework.checker.index.qual.IndexOrHigh;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.NegativeIndexFor;
import org.checkerframework.checker.index.qual.NonNegative;
import org.checkerframework.checker.index.qual.Positive;
import org.checkerframework.checker.index.qual.SearchIndexFor;
import org.checkerframework.checker.index.qual.SubstringIndexFor;

public class EisopIssue3197 {
    void lowerBound(@Positive int p, @NonNegative int n) {
        // :: error: (assignment.type.incompatible)
        @Positive int minus = -p;
        // :: error: (assignment.type.incompatible)
        @NonNegative int complement = ~n;

        @NonNegative int ok1 = +n;
        @NonNegative int ok2 = -(-1);
        @NonNegative int ok3 = ~(-1);
    }

    int access(int[] a, @NonNegative int x) {
        int i = -x;
        if (i < a.length) {
            // :: error: (array.access.unsafe.low)
            return a[i];
        }
        return 0;
    }

    void upperBound(int[] a, @LTLengthOf("#1") int x, @LTLengthOf("#1") int y) {
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int minus = -x;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int or = x | y;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int xor = x ^ y;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int leftShift = x << y;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int unsignedRightShift = x >>> y;

        @LTLengthOf("a") int ok = +x;
    }

    void lessThan(@LessThan("#3") int x, @LessThan("#3") int y, int z) {
        // :: error: (assignment.type.incompatible)
        @LessThan("z") int minus = -x;
        // :: error: (assignment.type.incompatible)
        @LessThan("z") int complement = ~x;
        // :: error: (assignment.type.incompatible)
        @LessThan("z") int plus = x + y;
        // :: error: (assignment.type.incompatible)
        @LessThan("z") int times = x * y;
        // :: error: (assignment.type.incompatible)
        @LessThan("z") int difference = x - y;

        @LessThan("z") int ok1 = +x;
        @LessThan("z") int ok2 = x - 1;
    }

    void searchIndex(int[] a, @SearchIndexFor("#1") int s, @NegativeIndexFor("#1") int n) {
        // :: error: (assignment.type.incompatible)
        @SearchIndexFor("a") int minus = -s;
        // :: error: (assignment.type.incompatible)
        @NonNegative int twice = ~~n;

        @IndexOrHigh("a") int ok = ~n;
    }

    void compoundAssignments(
            @NonNegative int n,
            @Positive int p,
            @LessThan("#5") int x,
            @LessThan("#5") int y,
            int z) {
        // :: error: (compound.assignment.type.incompatible)
        n -= p;
        // :: error: (compound.assignment.type.incompatible)
        x += y;
        // :: error: (compound.assignment.type.incompatible)
        x *= y;

        p += 1;
        y -= 1;
    }

    void nonNegativeOperands(@NonNegative int n, @NonNegative int m, int i) {
        @NonNegative int or = n | 1;
        @NonNegative int xor = n ^ m;
        @NonNegative int remainder = n % 3;
        n |= m;
        n ^= 1;
        n %= 3;

        // :: error: (assignment.type.incompatible)
        @NonNegative int orUnknown = n | i;
        // :: error: (assignment.type.incompatible)
        @NonNegative int xorUnknown = i ^ n;
        // :: error: (assignment.type.incompatible)
        @NonNegative int remainderUnknown = i % 3;
        // A bit that is shifted into the sign bit makes the result negative.
        // :: error: (compound.assignment.type.incompatible)
        n <<= 1;
    }

    void increments(@LessThan("#2") int x, int z, @NonNegative Integer boxed) {
        @LessThan("z") int decrement = --x;
        // :: error: (assignment.type.incompatible)
        @NonNegative int minus = -boxed;
        // :: error: (unary.increment.type.incompatible)
        ++x;
    }

    void upperBoundCompound(int[] a, @LTLengthOf("#1") int x, @LTLengthOf("#1") int y) {
        // :: error: (compound.assignment.type.incompatible)
        x |= y;
        // :: error: (compound.assignment.type.incompatible)
        y <<= 1;
    }

    // Suppress the error of the Lower Bound Checker.
    @SuppressWarnings("lowerbound")
    void substringIndex(String s, @SubstringIndexFor(value = "#1", offset = "0") int x) {
        // :: error: (assignment.type.incompatible)
        @SubstringIndexFor(value = "s", offset = "0") int minus = -x;
    }
}
