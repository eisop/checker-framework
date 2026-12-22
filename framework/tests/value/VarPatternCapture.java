// @below-java21-jdk-skip-test

// The type of a pattern variable declared using `var` whose record component type is a captured
// type variable is the upper bound of the capture, as for javac.

import java.util.List;

class VarPatternCapture {
    record R<T>(T t) {}

    void lowerBounded(R<? super Integer> r) {
        if (r instanceof R(var t)) {
            t = "s";
        }
    }

    void loop(List<? super Integer> l) {
        for (var x : l) {
            x = "s";
        }
    }
}
