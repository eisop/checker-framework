// An @IntRange on a type-variable type is validated and defaulted using the Java type of its bound.

import org.checkerframework.common.value.qual.IntRange;

public class EisopIssue2941 {
    // :: error: (from.greater.than.to)
    <X extends Integer> void typeVariable(@IntRange(from = 5, to = 1) X x) {}

    // :: error: (from.greater.than.to)
    void bound(@IntRange(from = 5, to = 1) Integer x) {}

    <X extends Short> void oneSided(@IntRange(from = 1) X x) {}
}
