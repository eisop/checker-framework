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
}
