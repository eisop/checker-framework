// @below-java21-jdk-skip-test

// An assignment to a pattern variable is checked against the qualifier of its record component,
// unless a qualifier is written on the pattern.

import org.checkerframework.checker.index.qual.LowerBoundUnknown;
import org.checkerframework.checker.index.qual.NonNegative;

public class RecordPatternAssignment {
    record Count(@NonNegative int n) {}

    static void use(Object o, int[] array) {
        if (o instanceof Count(var n) && n < array.length) {
            array[n] = 0;
        }
    }

    static void decrement(Object o) {
        if (o instanceof Count(int n)) {
            // :: error: (unary.decrement.type.incompatible)
            n--;
        }
    }

    static void writtenTop(Object o) {
        if (o instanceof Count(@LowerBoundUnknown int n)) {
            n--;
        }
    }
}
