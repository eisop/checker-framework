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

    List<? extends @ReceiverDependentQual Object> wildcardField;

    // The type of x has a captured type variable with the bound @Lost, which is not a subtype of
    // itself.
    void lostCaptured(@A VarViewpoint a, @B VarViewpoint b, boolean c) {
        @Top VarViewpoint r = c ? a : b;
        var x = r.wildcardField;
        // :: error: (method.invocation.invalid)
        var y = x.get(0);
    }

    // The bound of the captured type variable is @A in the first pass and @Lost in the second.
    void lostCapturedInLoop(@A VarViewpoint a, @B VarViewpoint b, boolean c) {
        @Top VarViewpoint r = a;
        while (c) {
            // :: error: (assignment.type.incompatible)
            var x = r.wildcardField;
            r = b;
        }
    }

    static <T> T id(T t) {
        return t;
    }

    // Inference captures the type of the argument again. @Lost is not a subtype of itself, so the
    // arguments are rejected; the declarations are not.
    void lostInferred(@A VarViewpoint a, @B VarViewpoint b, boolean c) {
        @Top VarViewpoint r = c ? a : b;
        // :: error: (argument.type.incompatible)
        var x = id(r.wildcardField);
        // :: error: (argument.type.incompatible)
        var z = id(r.field);
    }
}
