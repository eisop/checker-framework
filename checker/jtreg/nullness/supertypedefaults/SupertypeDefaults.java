/*
 * @test
 * @summary Test that the supertypes of a class from a class file get the defaults of that class, as
 * they do if the class is compiled together with its use. The stub file repeats a supertype of a
 * class that is compiled from source, and its annotations must be used.
 *
 * @compile Declarations.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -implicit:none SupertypeDefaults.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext Declarations.java SupertypeDefaults.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext SupertypeDefaults.java Declarations.java
 * @compile/fail/ref=SupertypeDefaults.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AatfDoNotCache SupertypeDefaults.java Declarations.java
 * @compile/fail/ref=SupertypeDefaultsStub.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -Astubs=Declarations.astub -AmergeStubsWithSource SupertypeDefaults.java Declarations.java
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

    void qualifiedName(Declarations.QualifiedName q) {
        q.set(null);
        Declarations.Outer<String>.Inner i = q; // error
    }

    void fromStub(Declarations.NoDefault d) {
        d.fromStub().toString(); // error only with the stub file
    }
}
