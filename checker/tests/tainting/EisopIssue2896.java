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
}
