// The receiver of a call whose type has captures bounded by other captures is checked; this
// crashed with a NullPointerException.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2896 {
    static class Cell<B> {}

    interface Box<T> {}

    static class Pair<X, Y extends X> {}

    static <B> Function<Box<? extends Pair<? extends B, ? extends B>>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    void nullArgument(Cell<? super Integer> c) {
        // :: error: (argument.type.incompatible)
        store(c).apply(null);
    }

    // The capture for Y is bounded by the capture for X; each keeps its own annotations.
    static class NPair<X extends @Nullable Object, Y extends @NonNull X> {
        X x;
        Y y;

        NPair(X x, Y y) {
            this.x = x;
            this.y = y;
        }
    }

    static <B extends @Nullable Object> void use(NPair<? extends B, ? extends B> p) {
        // :: error: (dereference.of.nullable)
        p.x.toString();
        p.y.toString();
    }
}
