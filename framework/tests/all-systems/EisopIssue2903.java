// Inference and lub for the capture of `? extends B`, where B is the capture of `? super Integer`,
// as the type argument of a type parameter bounded by another type parameter.

import java.util.Arrays;
import java.util.List;

@SuppressWarnings("all") // Only check for crashes.
public class EisopIssue2903 {
    static class Cell<B> {}

    static class Pair<X, Y extends X> {
        X x;
        Y y;

        Pair(X x, Y y) {
            this.x = x;
            this.y = y;
        }

        Y getY() {
            return y;
        }
    }

    static <B> Pair<? extends B, ? extends B> ext2(Cell<B> c) {
        throw new Error();
    }

    static <A> A first(Pair<? extends A, ? extends A> p) {
        return p.x;
    }

    static <T> void take(T t) {}

    static void use(Cell<? super Integer> c) {
        Object o = first(ext2(c));
        take(ext2(c));
        List<?> l = Arrays.asList(ext2(c));
    }
}
