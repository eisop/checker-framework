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

    static class Tri<X, Z extends X, Y extends Z> {}

    static <B> Tri<? extends B, ?, ? extends B> ext3(Cell<B> c) {
        throw new Error();
    }

    static class ComparablePair<X extends Comparable<X>, Y extends X> {}

    static <B extends Comparable<B>> ComparablePair<? extends B, ? extends B> cmp(Cell<B> c) {
        throw new Error();
    }

    static <T> T id(T t) {
        return t;
    }

    static <A> A first(Pair<? extends A, ? extends A> p) {
        return p.x;
    }

    static <T> void take(T t) {}

    static void use(Cell<? super Integer> c) {
        Object o = first(ext2(c));
        take(ext2(c));
        List<?> l = Arrays.asList(ext2(c));
        // The bound of Y is the bound of Z, which is the capture of `? extends B`.
        take(ext3(c));
        Object[] a =
                Arrays.asList(ext2(c)).stream().map(Pair::getY).map(EisopIssue2903::id).toArray();
    }

    static <B extends Comparable<B>> void comparable(Cell<B> c) {
        Object o = id(cmp(c));
    }
}
