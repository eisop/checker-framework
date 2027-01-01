/*
 * @test
 * @summary The Nullness Checker and the Map Key Checker share a control flow graph. Test that an
 * unsound purity assumption for one of them, from an option or a stub file, does not hide an error
 * of the other one.
 *
 * @compile/fail/ref=Default.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext SharedPurityAssumption.java
 * @compile/fail/ref=Default.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AKeyForSubchecker_assumeSideEffectFree -Anomsgtext SharedPurityAssumption.java
 * @compile/fail/ref=Assumed.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AassumeSideEffectFree -Anomsgtext SharedPurityAssumption.java
 * @compile/fail/ref=Assumed.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -ANullnessChecker_assumeSideEffectFree -Anomsgtext SharedPurityAssumption.java
 * @compile/fail/ref=Default.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AmergeStubsWithSource -AKeyForSubchecker_stubs=SharedPurityAssumption.astub -Anomsgtext SharedPurityAssumption.java
 * @compile/fail/ref=Assumed.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AmergeStubsWithSource -Astubs=SharedPurityAssumption.astub -Anomsgtext SharedPurityAssumption.java
 */

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class SharedPurityAssumption {
    static @Nullable Object field;

    static int clear() {
        field = null;
        return 0;
    }

    @SideEffectFree
    static int noSideEffects() {
        return 0;
    }

    @EnsuresNonNull("#1")
    static void ensure(@Nullable Object o, @Nullable Object other) {
        if (o == null) {
            throw new Error();
        }
    }

    static void call() {
        ensure(field, clear());
        field.toString(); // error, unless clear() is assumed to be side-effect-free
    }

    static void sideEffectFreeCall() {
        ensure(field, noSideEffects());
        field.toString();
    }

    static void assignment() {
        ensure(field, field = null);
        field.toString(); // always an error
    }
}
