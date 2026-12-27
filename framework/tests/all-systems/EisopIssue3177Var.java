// @below-java10-jdk-skip-test

// The type of the resource variable is the capture of `? extends B`, whose upper bound is the
// intersection type `B & Named`.  The implicit call of `close` is found through the bound of B.

public class EisopIssue3177Var {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    static <B extends AutoCloseable> void tryWithResources(Box<? extends B> b) throws Exception {
        try (var r = b.get()) {}
    }
}
