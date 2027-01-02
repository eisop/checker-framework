// The capture of `? extends T` has the upper bound `T & Comparable<capture>`.

public class EisopIssue3135 {
    interface Box<T extends Comparable<T>> {}

    static <T extends Comparable<T>> Box<? extends T> box() {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static <B> B unbox(Box<? extends B> b) {
        throw new Error();
    }

    void captured() {
        Object o = id(box());
    }

    void inferred() {
        Object o = unbox(box());
    }
}
