// Tests assignments to an array element whose type has a wildcard. The type of the left-hand side
// must not be captured.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

class EisopIssue3239<V extends Object> {
    void wildcards(
            List<? extends @Nullable Number>[] a,
            List<? extends @Nullable Number>[][] aa,
            List<? extends Number> l,
            List<Integer> i) {
        a[0] = l;
        (a[0]) = l;
        a[0] = i;
        aa[0][1] = l;
        aa[0][1] = a[0] = l;
        List<? extends @Nullable Number> read = a[0];
        // :: error: (assignment.type.incompatible)
        List<? extends Number> nonNull = a[0];
    }

    void typeVariable(List<? extends @Nullable V>[] a, List<? extends V> l) {
        a[0] = l;
    }

    void errors(
            List<? extends Number>[] a,
            List<? extends V>[] v,
            List<? extends @Nullable Number> l,
            List<@Nullable V> lv) {
        // :: error: (assignment.type.incompatible)
        a[0] = l;
        // :: error: (assignment.type.incompatible)
        v[0] = lv;
    }
}
