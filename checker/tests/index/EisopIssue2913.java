// Operands of a type-variable type with a primary Value annotation.

import org.checkerframework.common.value.qual.IntVal;

public class EisopIssue2913 {
    <X extends Integer> void operations(@IntVal(3) X x, int[] a) {
        int b = x + 1;
        int[] d = new int[x];
        int min = Math.min(x, 2);
        boolean g = x == 3;
        boolean h = x < 4;
        // :: error: (array.access.unsafe.high.constant)
        int e = a[x];
    }
}
