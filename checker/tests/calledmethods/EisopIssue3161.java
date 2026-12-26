// @below-java10-jdk-skip-test

// The type of the variable is the intersection type `B & Named`. A call does not change that its
// value is a B.

class EisopIssue3161 {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    static <B> B refined(Box<? extends B> b) {
        var v = b.get();
        v.toString();
        return v;
    }
}
