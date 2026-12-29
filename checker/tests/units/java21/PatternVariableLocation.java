// @below-java21-jdk-skip-test

// A qualifier that is not permitted on a local variable is reported on a pattern variable.

import org.checkerframework.checker.units.qual.UnitsBottom;
import org.checkerframework.checker.units.qual.m;

public class PatternVariableLocation {
    record Box<T>(T t) {}

    static void test(Object o, Box<Integer> b, Box<@m Integer> meters) {
        // :: error: (type.invalid.annotations.on.location)
        // :: warning: (instanceof.pattern.unsafe)
        if (o instanceof @UnitsBottom Integer i) {}
        // :: error: (type.invalid.annotations.on.location)
        // :: error: (assignment.type.incompatible)
        if (b instanceof Box<Integer>(@UnitsBottom Integer t)) {}
        if (meters instanceof Box(Integer t)) {
            @m Integer x = t;
        }
        if (meters instanceof Box(var t)) {
            @m Integer x = t;
        }
    }
}
