// The type of the receiver `s1(c)` contains Pair<? extends B, ? extends I>, where B is the capture
// of `? super Integer`. A subtype test on the capture of that type does not terminate in javac, so
// it is not captured; the argument is still checked.

import java.util.function.Function;

public class EisopIssue2903Receiver {
    static class Cell<B> {}

    interface Box<T> {}

    static class Pair<X, Y extends X> {}

    interface I {}

    static <B> Function<Box<? extends Pair<? extends B, ? extends I>>, Cell<B>> s1(Cell<B> c) {
        throw new Error();
    }

    void r(Cell<? super Integer> c) {
        // :: error: (argument.type.incompatible)
        s1(c).apply(null);
    }
}
