// An ill-formed range on a non-integral type is reported and does not crash the Index Checker.

import org.checkerframework.common.value.qual.IntRange;

public class EisopIssue2907 {
    // :: error: (from.greater.than.to)
    <X> void unbounded(@IntRange(from = 5, to = 1) X x) {}

    // :: error: (from.greater.than.to)
    <X extends Number> void number(@IntRange(from = 5, to = 1) X x) {}

    // :: error: (from.greater.than.to)
    void plainNumber(@IntRange(from = 5, to = 1) Number x) {}

    // :: error: (from.greater.than.to)
    void plainObject(@IntRange(from = 5, to = 1) Object x) {}

    void wellFormed(@IntRange(from = 1, to = 5) Object x) {}
}
