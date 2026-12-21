// The type of a variable declared using `var` is the type of its initializer with flow refinement:
// r is refined to @A, so the elements of x are @A.
// @below-java10-jdk-skip-test

import java.util.List;

import viewpointtest.quals.*;

@ReceiverDependentQual class VarViewpoint {
    List<@ReceiverDependentQual Object> field;

    @SuppressWarnings({"inconsistent.constructor.type", "super.invocation.invalid"})
    VarViewpoint() {}

    void refined(@A VarViewpoint a) {
        @Top VarViewpoint r = a;
        var x = r.field;
        @A Object v = x.get(0);
    }

    // The elements of x are @Lost, which is not a subtype of itself.
    void lost(@A VarViewpoint a, @B VarViewpoint b, boolean c) {
        @Top VarViewpoint r = c ? a : b;
        var x = r.field;
        // :: error: (assignment.type.incompatible) :: error: (method.invocation.invalid)
        @A Object v = x.get(0);
    }
}
