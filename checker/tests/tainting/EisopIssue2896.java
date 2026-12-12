// The capture for Y, which is bounded by the capture for X, keeps the qualifier of the declared
// bound of Y, and the capture for X keeps its own.

import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2896 {
    static class UPair<X, Y extends @Untainted X> {
        X x;
        Y y;

        UPair(X x, Y y) {
            this.x = x;
            this.y = y;
        }
    }

    <B> void use(UPair<? extends B, ? extends B> p) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object x = p.x;
        @Untainted Object y = p.y;
    }

    interface I<T> {
        T get();
    }

    // Cyclic bounds: the capture for X is bounded by a copy of the capture for Y, so the capture
    // for Y is annotated first, whatever the declaration order.
    static class Cyc<X extends Y, Y extends I<X>> {
        X x;
        Y y;

        Cyc(X x, Y y) {
            this.x = x;
            this.y = y;
        }
    }

    static class ReversedCyc<Y extends I<X>, X extends Y> {}

    // :: error: (type.argument.type.incompatible)
    <C extends I<C>> void cyclic(Cyc<? extends C, ? extends C> p) {}

    // :: error: (type.argument.type.incompatible)
    <C extends I<C>> void cyclicReversed(ReversedCyc<? extends C, ? extends C> p) {}

    void taintedCycle(Cyc<?, ?> p) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object x = p.x;
        // :: error: (assignment.type.incompatible)
        @Untainted Object y = p.y;
    }

    void untaintedCycle(Cyc<?, ? extends @Untainted Object> p) {
        @Untainted Object x = p.x;
        @Untainted Object y = p.y;
        // The capture for X nested in the bound of the capture for X is the annotated one.
        @Untainted Object xx = p.x.get();
        @Untainted Object yx = p.y.get();
    }
}
