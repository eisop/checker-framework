// The capture of `? extends B` has the upper bound `B & Named`, whose qualifier is that of B's
// upper
// bound. A value of that type is still a value of B.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue3161 {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    interface UntaintedBox<T extends @Untainted Named> {
        T get();
    }

    static void untainted(@Untainted Object o) {}

    static <B> void tainted(Box<? extends B> b) {
        // :: error: (argument.type.incompatible)
        untainted(b.get());
    }

    static <B extends @Untainted Object> void untaintedTypeVariable(Box<? extends B> b) {
        untainted(b.get());
    }

    static <B> void untaintedUse(Box<? extends @Untainted B> b) {
        untainted(b.get());
    }

    static <B extends @Untainted Object> void untaintedParameter(UntaintedBox<? extends B> b) {
        untainted(b.get());
    }

    static <B> B asTypeVariable(Box<? extends B> b) {
        return b.get();
    }

    static <B> B local(Box<? extends B> b) {
        B local = b.get();
        return local;
    }

    static <T> @Tainted T taint(T t) {
        return t;
    }

    // The annotation on the return type is not lost.
    static <B> B explicit(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return taint(b.get());
    }
}
