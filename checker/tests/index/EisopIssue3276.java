// Test case for https://github.com/eisop/checker-framework/issues/3276 :
// two calls of a method that is not deterministic can return different arrays or strings.

import org.checkerframework.checker.index.qual.NonNegative;
import org.checkerframework.dataflow.qual.Pure;

abstract class EisopIssue3276 {
    abstract int[] getArray();

    abstract String getString();

    @Pure
    abstract int[] pureArray();

    @Pure
    abstract String pureString();

    int array(@NonNegative int i) {
        if (i < getArray().length) {
            // :: error: (array.access.unsafe.high)
            return getArray()[i];
        }
        return 0;
    }

    char string(@NonNegative int i) {
        if (i < getString().length()) {
            // :: error: (argument.type.incompatible)
            return getString().charAt(i);
        }
        return 'a';
    }

    int sameLength(int[] a, @NonNegative int i) {
        if (a.length == getArray().length && i < a.length) {
            // :: error: (array.access.unsafe.high)
            return getArray()[i];
        }
        return 0;
    }

    int pure(@NonNegative int i) {
        if (i < pureArray().length) {
            return pureArray()[i];
        }
        if (i < pureString().length()) {
            return pureString().charAt(i);
        }
        return 0;
    }

    int localVariable(@NonNegative int i) {
        int[] a = getArray();
        if (i < a.length) {
            return a[i];
        }
        return 0;
    }
}
