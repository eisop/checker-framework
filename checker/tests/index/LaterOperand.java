// If evaluating a later operand changes the value of an earlier one, then a fact about the
// earlier operand is not about the new value.

import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.NonNegative;

class LaterOperand {
    void comparison(int[] a, int j) {
        int i = 0;
        if (i < (j = a.length)) {
            a[i] = 0;
        }
        if (i < (i = a.length)) {
            // :: error: (array.access.unsafe.high)
            a[i] = 0;
        }
    }

    void assignmentInComparison(int[] a, @NonNegative int k) {
        int i;
        if ((i = k) < (i = a.length)) {
            // :: error: (array.access.unsafe.high)
            a[i] = 0;
        }
    }

    void arrayDimension(@NonNegative int m) {
        int n = m;
        int[][] a = new int[n][m];
        if (n > 0) {
            a[n - 1] = null;
        }
        int[][] b = new int[n][n = 100];
        if (n > 0) {
            // :: error: (array.access.unsafe.high.constant)
            b[n - 1] = null;
        }
    }

    @NonNegative @LTLengthOf("#1") int last(int[] a) {
        throw new Error();
    }

    void arrayAccess(int[] a, int[] b) {
        a[(b = a) == null ? last(a) : last(a)] = 0;
        // :: error: (array.access.unsafe.high)
        a[(a = b) == null ? last(a) : last(a)] = 0;
    }

    void indexOf(String s, String other) {
        int i = s.indexOf((other = s) == null ? "a" : "b");
        if (i >= 0) {
            s.charAt(i);
        }
        int j = s.indexOf((s = other) == null ? "a" : "b");
        if (j >= 0) {
            // :: error: (argument.type.incompatible)
            s.charAt(j);
        }
    }
}
