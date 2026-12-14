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

    interface I<T extends @Nullable Object> {
        T get();
    }

    static <T extends @Nullable Object> T get(@Nullable I<T> i) {
        throw new Error();
    }

    // Cyclic bounds: the capture for X is bounded by a copy of the capture for Y, so the capture
    // for Y is annotated first, whatever the declaration order.
    static class Cyc<X extends Y, Y extends @Nullable I<X>> {
        X x;
        Y y;

        Cyc(X x, Y y) {
            this.x = x;
            this.y = y;
        }
    }

    static class ReversedCyc<Y extends @Nullable I<X>, X extends Y> {
        X x;
        Y y;

        ReversedCyc(X x, Y y) {
            this.x = x;
            this.y = y;
        }
    }

    <C extends I<C>> void cyclic(Cyc<? extends C, ? extends C> p) {}

    <C extends I<C>> void cyclicReversed(ReversedCyc<? extends C, ? extends C> p) {}

    void nullableCycle(Cyc<?, ?> p) {
        // :: error: (dereference.of.nullable)
        p.x.toString();
        // :: error: (dereference.of.nullable)
        p.y.toString();
    }

    void nonNullCycle(Cyc<?, ? extends @NonNull Object> p) {
        p.x.toString();
        p.y.toString();
    }

    void nullableCycleReversed(ReversedCyc<?, ?> p) {
        // :: error: (dereference.of.nullable)
        p.x.toString();
        // :: error: (dereference.of.nullable)
        p.y.toString();
    }

    void nonNullCycleReversed(ReversedCyc<? extends @NonNull Object, ?> p) {
        p.x.toString();
        p.y.toString();
    }

    // The capture for Y nested in the bound of the capture for X is the annotated one.
    void nestedNullable(Cyc<?, ?> p) {
        // :: error: (dereference.of.nullable)
        get(p.x).toString();
        // :: error: (dereference.of.nullable)
        get(p.y).toString();
    }

    void nestedNullableReversed(ReversedCyc<?, ?> p) {
        // :: error: (dereference.of.nullable)
        get(p.x).toString();
        // :: error: (dereference.of.nullable)
        get(p.y).toString();
    }
}
