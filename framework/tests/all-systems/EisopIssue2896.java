// A type parameter bounded by another type parameter, with wildcard arguments over the capture of a
// lower-bounded wildcard: the capture for Y is bounded by the capture for X.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2896 {
    static class Cell<B> {}

    interface Box<T> {}

    static class Pair<X, Y extends X> {}

    static <B> Function<Box<? extends Pair<? extends B, ? extends B>>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    // The receiver check of andThen compares the captures; this crashed.
    void receiver(Cell<? super Integer> c) {
        Function<?, ?> f = store(c).andThen(x -> x);
    }

    static <B> Box<? extends Pair<? extends B, ? extends B>> extPair(Cell<B> c) {
        throw new Error();
    }

    static <B>
            Function<Function<Cell<B>, Box<? extends Pair<? extends B, ? extends B>>>, Cell<B>>
                    storePair(Cell<B> c) {
        return f -> c;
    }

    static void lambda(Cell<? super Integer> c) {
        storePair(c).apply(x -> extPair(x));
    }

    static void methodReference(Cell<? super Integer> c) {
        storePair(c).apply(EisopIssue2896::extPair);
    }

    static <Q> void typeVariable(Cell<Q> c) {
        storePair(c).apply(x -> extPair(x));
    }

    // Cyclic bounds where the wildcard bound breaks the cycle: the capture for X is bounded by
    // String only, and the capture for Y by it, whatever the declaration order.
    static class CPair<Y extends X, X extends Comparable<Y>> {}

    void cyclic(CPair<?, ? extends String> p) {}

    static class ReversedCPair<X extends Comparable<Y>, Y extends X> {}

    void cyclicReversed(ReversedCPair<? extends String, ?> p) {}

    interface I<T> {}

    // The bound of the capture for X is a copy of the capture for Y, whose bound refers to the
    // capture for Z, which is bounded by a copy of the capture for X.
    static class Tri<X extends Y, Y extends I<Z>, Z extends X> {}

    void cyclicThree(List<Tri<?, ?, ?>> p) {
        Tri<?, ?, ?> t = p.get(0);
        p.add(t);
    }
}
