// The elements of type E are unboxed.  The primitive loop variable has qualifiers, although E has
// none.

import java.util.List;

public class EisopIssue3183 {
    static <E extends Integer> int array(E[] es) {
        int sum = 0;
        for (int i : es) {
            sum = i / 4 + i * 2 - 1;
        }
        return sum;
    }

    static <E extends Integer> void list(List<E> es) {
        for (int i : es) {
            long l = i;
            i = i + 1;
        }
    }

    static <E extends Integer> void wildcard(List<? extends E> es) {
        for (int i : es) {
            long l = i;
            i = i + 1;
        }
    }

    static <E extends Integer> long widening(E[] es) {
        long sum = 0;
        for (long l : es) {
            sum = l / 4 + 1;
        }
        return sum;
    }
}
