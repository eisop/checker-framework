// Test case for https://github.com/eisop/checker-framework/issues/3176.
// The capture of `? extends B` has the upper bound `B & Named`, whose qualifier is that of `Named`.

public class EisopIssue3176 {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    static <B> void direct(Box<? extends B> b) {
        b.get().toString();
    }

    static <B> void local(Box<? extends B> b) {
        Object y = b.get();
        // TODO: This is a false positive, see
        // https://github.com/eisop/checker-framework/issues/3176.
        // Dataflow records the value as one of B, which loses the qualifier of `Named`.
        // :: error: (method.invocation.invalid)
        y.toString();
    }
}
