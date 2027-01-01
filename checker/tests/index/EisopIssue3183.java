// The elements of type E are unboxed.  The primitive loop variable has qualifiers, although E has
// none, and is refined.  Its qualifiers are those of the upper bound of E.

import org.checkerframework.checker.index.qual.Positive;

import java.util.List;

public class EisopIssue3183 {
    static <E extends Integer> void m(E[] es, int[] a) {
        for (int i : es) {
            if (i >= 0 && i < a.length) {
                a[i] = 1;
            }
            // :: error: (array.access.unsafe.low) :: error: (array.access.unsafe.high)
            a[i] = 2;
        }
    }

    static <E extends @Positive Integer> void positiveBound(E[] es) {
        for (int i : es) {
            @Positive int p = i;
        }
    }

    static <E extends Integer> void positiveUse(List<@Positive E> es) {
        for (long l : es) {
            @Positive long p = l;
        }
    }

    static <E extends Integer> void otherBound(List<? extends E> es) {
        for (int i : es) {
            // :: error: (assignment.type.incompatible)
            @Positive int p = i;
        }
    }
}
