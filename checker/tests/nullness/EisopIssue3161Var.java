// @below-java10-jdk-skip-test

// The type of the variables is the intersection type `B & Named`.

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3161Var {
    interface Named {}

    interface Box<T extends @Nullable Named> {
        T get();
    }

    static <T extends @Nullable Object> @Nullable T makeNull(T t) {
        return null;
    }

    static <B extends @Nullable Object> B returned(Box<? extends B> b) {
        var v = b.get();
        return v;
    }

    static <B extends @Nullable Object> void dereference(Box<? extends B> b) {
        var v = b.get();
        // :: error: (dereference.of.nullable)
        v.toString();
    }

    static <B extends @Nullable Object> B explicit(Box<? extends B> b) {
        var v = makeNull(b.get());
        // :: error: (return.type.incompatible)
        return v;
    }

    static <B extends @Nullable Object> B assignNull(Box<? extends B> b) {
        var v = b.get();
        v = null;
        // :: error: (return.type.incompatible)
        return v;
    }

    static <B extends @Nullable Object> B conditional(Box<? extends B> b, boolean c) {
        var v = b.get();
        var w = c ? v : b.get();
        return w;
    }

    static <B extends @Nullable Object> B conditionalNull(Box<? extends B> b, boolean c) {
        var v = b.get();
        var w = c ? v : null;
        // :: error: (return.type.incompatible)
        return w;
    }

    static <B extends @Nullable Object> B refined(Box<? extends B> b) {
        var v = b.get();
        if (v != null) {
            v.toString();
        }
        return v;
    }

    static <T extends @Nullable Object> T choose(T a, T b) {
        return a;
    }

    static <B extends @Nullable Object> B leastUpperBound(Box<? extends B> b) {
        var v = b.get();
        var w = choose(makeNull(v), v);
        // :: error: (return.type.incompatible)
        return w;
    }
}
