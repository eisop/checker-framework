// The elements of type E are unboxed.  The primitive loop variable has qualifiers, although E has
// none, and is refined.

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
}
