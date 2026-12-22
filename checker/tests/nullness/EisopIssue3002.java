// Test case for EISOP issue #3002:
// https://github.com/eisop/checker-framework/issues/3002

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

class EisopIssue3002 {
    static <T> List<? super List<T>> sup() {
        throw new Error();
    }

    static <A extends @Nullable Object> A lsetOr(List<A> b, A d) {
        b.add(d);
        return d;
    }

    void t() {
        // This is a regression test for a crash. The call must be rejected, because the list may
        // be a List<@NonNull Object>, to which null must not be added. The error is reported for
        // `sup()` rather than for `null` because the checker infers a different type argument
        // than javac, which is #3004; with a non-null argument, that gives a false positive.
        // :: error: (argument.type.incompatible)
        lsetOr(sup(), null);
    }
}
