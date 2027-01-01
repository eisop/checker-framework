// @below-java10-jdk-skip-test

// The type of the variable is the intersection type `B & Named`.

public class EisopIssue3161Var {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    static <B> void unused(Box<? extends B> b) {
        var v = b.get();
    }
}
