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
        // The list may be a List<@NonNull Object>, to which null must not be added.
        // :: error: (argument.type.incompatible)
        lsetOr(sup(), null);
    }
}
