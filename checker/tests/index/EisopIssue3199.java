// Test case for https://github.com/eisop/checker-framework/issues/3199 :
// two calls of a method that is not deterministic can return different values, so an offset must
// not mention the method.

import org.checkerframework.checker.index.qual.NonNegative;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

abstract class EisopIssue3199 {
    abstract @NonNegative int next();

    @SideEffectFree
    abstract @NonNegative int random();

    @Pure
    abstract @NonNegative int offset();

    int unannotated(int[] a, @NonNegative int i) {
        if (i + next() < a.length) {
            // :: error: (array.access.unsafe.high)
            return a[i + next()];
        }
        return 0;
    }

    int nondeterministic(int[] a, @NonNegative int i) {
        if (i + random() < a.length) {
            // :: error: (array.access.unsafe.high)
            return a[i + random()];
        }
        return 0;
    }

    int subtraction(int[] a, @NonNegative int i) {
        if (i < a.length - random()) {
            // :: error: (array.access.unsafe.high)
            return a[i + random()];
        }
        return 0;
    }

    int sameValue(int[] a, @NonNegative int i) {
        int next = next();
        if (i + next < a.length) {
            return a[i + next];
        }
        return 0;
    }

    int pure(int[] a, @NonNegative int i) {
        if (i + offset() < a.length) {
            return a[i + offset()];
        }
        return 0;
    }
}
