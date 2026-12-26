// The capture of `? extends B` has the upper bound `B & Named`, whose qualifier is that of the
// upper
// bound of B. A value of that type is still a value of B.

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
}
