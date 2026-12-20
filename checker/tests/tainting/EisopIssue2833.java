// A type variable whose bounds are a capture of `? super Integer` and a type below the lower bound
// of the capture is inferred from that lower bound.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.Comparator;
import java.util.List;

public class EisopIssue2833 {
    static <T> T pick(List<? super T> l) {
        throw new Error();
    }

    static <T> Comparator<T> comparator(Comparator<? super T> c) {
        throw new Error();
    }

    static Integer field = 1;

    static void take(Integer i) {}

    static Integer superCapture(List<? super Integer> l, Comparator<? super Integer> c) {
        Integer i = pick(l);
        field = pick(l);
        take(pick(l));
        Comparator<? extends Integer> ce = comparator(c);
        return pick(l);
    }

    static void untaintedLowerBound(List<? super @Untainted Integer> l) {
        @Untainted Integer i = pick(l);
        Integer j = pick(l);
    }
}
