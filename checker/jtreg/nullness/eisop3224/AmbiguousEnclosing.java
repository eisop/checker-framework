/*
 * @test
 * @summary The type arguments of an enclosing type in an extends clause, if the class file does not
 *          have enough information to determine them.
 * @compile/fail/ref=AmbiguousEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker AmbiguousEnclosingLib.java AmbiguousEnclosing.java
 * @clean *
 * @compile -processor org.checkerframework.checker.nullness.NullnessChecker AmbiguousEnclosingLib.java
 * @compile/fail/ref=AmbiguousEnclosing.out -XDrawDiagnostics -Anomsgtext -processor org.checkerframework.checker.nullness.NullnessChecker AmbiguousEnclosing.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

class AmbiguousEnclosing {
    void swapped(AmbiguousEnclosingLib.Owner.Swapped e) {
        // This is an error.
        e.first().length();
        e.second().length();
    }

    AmbiguousEnclosingLib<@Nullable String, String>.Inner view(
            AmbiguousEnclosingLib.Owner.Swapped e) {
        return e;
    }

    void written(AmbiguousEnclosingLib.NullableOwner.Written e) {
        e.outer().length();
        // This is an error.
        e.mid().intValue();
    }

    void simple(AmbiguousEnclosingLib.NullableOwner.Simple e) {
        // This is an error.
        e.outer().length();
        // This is an error.
        e.mid().intValue();
    }
}
