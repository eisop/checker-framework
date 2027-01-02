// The type arguments in an extends clause get the defaults of the class that declares the clause,
// also if the name of the inner class is annotated.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.DefaultQualifier;

class EisopIssue3021 {
    static class Outer<T> {
        class Inner {}
    }

    static class Bounded<T extends @Untainted Object> {
        class Inner {}

        @DefaultQualifier(Untainted.class)
        class UntaintedInner {}
    }

    @DefaultQualifier(Untainted.class)
    static class Sub extends Outer<String>.@Tainted Inner {
        @Tainted Sub(@Tainted Outer<@Untainted String> outer) {
            outer.super();
        }
    }

    Outer<@Untainted String>.Inner untainted(Sub s) {
        return s;
    }

    Outer<@Tainted String>.Inner tainted(Sub s) {
        // :: error: (return.type.incompatible)
        return s;
    }

    @DefaultQualifier(Untainted.class)
    static class WithinBound extends Bounded<String>.@Tainted Inner {
        @Tainted WithinBound(@Tainted Bounded<@Untainted String> outer) {
            outer.super();
        }
    }

    // The default of UntaintedInner does not apply to String.
    static class OutsideBound
            // :: error: (type.argument.type.incompatible)
            extends Bounded<String>.@Tainted UntaintedInner {
        OutsideBound(Bounded<@Untainted String> outer) {
            // :: error: (enclosingexpr.type.incompatible)
            outer.super();
        }
    }
}
