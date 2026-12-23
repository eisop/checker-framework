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

    void nullableBound(List<? extends @Nullable String> l) {
        var x = l.get(0);
        // :: error: (dereference.of.nullable)
        x.length();
        x = null;
    }
}
