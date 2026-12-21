// @below-java21-jdk-skip-test

// The type of a variable declared using `var` without an initializer has the qualifiers of the
// type arguments of the type that it is computed from.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

class VarTypesTainting {
    record Clean(List<@Untainted String> values) {}

    record Dirty(List<@Tainted String> values) {}

    void sink(@Untainted String s) {}

    void pattern(Object o) {
        if (o instanceof Clean(var xs)) {
            sink(xs.get(0));
        }
        if (o instanceof Dirty(var xs)) {
            // :: error: (argument.type.incompatible)
            sink(xs.get(0));
        }
    }

    void loop(List<List<@Untainted String>> clean, List<List<@Tainted String>> dirty) {
        for (var xs : clean) {
            sink(xs.get(0));
        }
        for (var xs : dirty) {
            // :: error: (argument.type.incompatible)
            sink(xs.get(0));
        }
    }
}
