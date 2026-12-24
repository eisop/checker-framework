// @below-java10-jdk-skip-test `var` is Java 10 syntax.

// The type of a variable declared using `var` is the upper bound of a captured type variable that
// is the type of its initializer, so an assignment to the variable is checked against that bound.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue3038 {
    void capture(List<? extends List<String>> l, List<@Nullable String> o) {
        var x = l.get(0);
        // :: error: (assignment.type.incompatible)
        x = o;
        x.get(0).length();
    }

    void captureArray(List<? extends List<String>[]> l, List<@Nullable String>[] o) {
        var x = l.get(0);
        // :: error: (assignment.type.incompatible)
        x = o;
    }

    void nested(
            List<? extends List<List<String>>> l,
            List<List<@Nullable String>> o,
            List<List<String>> p) {
        var x = l.get(0);
        x = p;
        // :: error: (assignment.type.incompatible)
        x = o;
    }

    static class Arrays<X extends List<String>> {
        List<? extends X[]> l;

        Arrays(List<? extends X[]> l) {
            this.l = l;
        }
    }

    // The initializer is a capture whose upper bound is an array of another capture.
    void captureOfArrayOfCapture(Arrays<?> a, List<@Nullable String>[] o, List<String>[] p) {
        var x = a.l.get(0);
        x = p;
        // :: error: (assignment.type.incompatible)
        x = o;
    }

    void conditional(
            boolean b, List<? extends List<String>> l, List<String> p, List<@Nullable String> o) {
        var x = b ? l.get(0) : p;
        x = p;
        // :: error: (assignment.type.incompatible)
        x = o;
    }

    <T> void typeVariableBound(List<? extends T> l, T t) {
        var x = l.get(0);
        x = t;
        T y = x;
    }

    void superWildcard(List<? super String> l) {
        var x = l.get(0);
        x = new Object();
        x.toString();
    }

    void nullableBound(List<? extends @Nullable String> l) {
        var x = l.get(0);
        // :: error: (dereference.of.nullable)
        x.length();
        x = null;
    }
}
