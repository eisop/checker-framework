// @below-java10-jdk-skip-test

// The type of the resource variable is the capture of `? extends B`, whose upper bound is the
// intersection type `B & Named`.  The implicit call of `close` is found through the bound of B.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue3177Var {
    interface Named {}

    interface Box<T extends @Nullable Named> {
        T get();
    }

    interface Resource extends AutoCloseable {
        @Override
        void close();
    }

    static <B extends Resource> void tryWithResources(Box<? extends B> b) {
        try (var r = b.get()) {
            r.toString();
        }
    }
}
