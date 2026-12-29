// @below-java10-jdk-skip-test

// The least upper bound of `@Nullable B` and `B` is `@Nullable B`.

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3173 {
    static <T extends @Nullable Object> @Nullable T makeNull(T t) {
        return null;
    }

    static <T extends @Nullable Object> T choose(T a, T b) {
        return a;
    }

    static <B extends @Nullable Object> B nullableFirst(B b) {
        B n = makeNull(b);
        var v = choose(n, b);
        // :: error: (return.type.incompatible)
        return v;
    }

    static <B extends @Nullable Object> B nullableSecond(B b) {
        B n = makeNull(b);
        var v = choose(b, n);
        // :: error: (return.type.incompatible)
        return v;
    }

    static <B extends @Nullable Object> B unannotated(B b) {
        var v = choose(b, b);
        return v;
    }
}
