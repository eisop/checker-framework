// A type parameter bounded by another type parameter, with wildcard arguments over the capture of a
// lower-bounded wildcard. A subtype test on the capture of Pair<? extends CAP, ? extends I>, where
// CAP is the capture of `? super Integer`, does not terminate in javac, so the Checker Framework
// does
// not capture it.

import java.util.function.Function;

public class EisopIssue2903Capture {
    static class Cell<B> {}

    interface Box<T> {}

    static class Pair<X, Y extends X> {}

    interface I {}

    static <B> Function<Box<? extends Pair<? extends B, ? extends I>>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    // The receiver check of andThen compares the type arguments through their captures.
    void receiver(Cell<? super Integer> c) {
        Function<?, ?> f = store(c).andThen(x -> x);
    }
}
