// @below-java21-jdk-skip-test

// The type of a pattern variable or loop variable declared using `var` has type arguments that are
// @Lost, which is not a subtype of itself. The declaration is not rejected for that.

import java.util.List;

import viewpointtest.quals.*;

@ReceiverDependentQual class VarPatternViewpoint {
    record G<T>(T t) {}

    G<List<@ReceiverDependentQual Object>> g;

    List<List<@ReceiverDependentQual Object>> ll;

    @SuppressWarnings({"inconsistent.constructor.type", "super.invocation.invalid"})
    VarPatternViewpoint() {}

    void lost(@A VarPatternViewpoint a, @B VarPatternViewpoint b, boolean c) {
        @Top VarPatternViewpoint r = c ? a : b;
        if (r.g instanceof G(var t)) {}
        switch (r.g) {
            case G(var t) -> {}
        }
        // :: error: (method.invocation.invalid)
        for (var x : r.ll) {}
    }
}
