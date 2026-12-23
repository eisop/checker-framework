/*
 * @test
 * @summary Test that the supertypes of a class from a class file get the defaults of that class, as
 * they do if the class is compiled together with its use.
 *
 * @compile Declarations.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -implicit:none SupertypeDefaults.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext Declarations.java SupertypeDefaults.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext SupertypeDefaults.java Declarations.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

public class SupertypeDefaults {
    Declarations.It<String> nonNull1(Declarations.NullableDefault d) {
        return d; // error
    }

    Declarations.It<@Nullable String> nullable1(Declarations.NullableDefault d) {
        return d;
    }

    Declarations.It<String> nonNull2(Declarations.NoDefault d) {
        return d;
    }

    Declarations.It<@Nullable String> nullable2(Declarations.NoDefault d) {
        return d; // error
    }
}
