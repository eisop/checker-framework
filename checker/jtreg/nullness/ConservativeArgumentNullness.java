/*
 * @test
 * @summary Test that a boolean option without a value means true, and that it can be turned off.
 *
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ConservativeArgumentNullness.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AconservativeArgumentNullnessAfterInvocation=false ConservativeArgumentNullness.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AconservativeArgumentNullnessAfterInvocation=off ConservativeArgumentNullness.java
 * @compile/fail/ref=ConservativeArgumentNullness.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AconservativeArgumentNullnessAfterInvocation=true ConservativeArgumentNullness.java
 * @compile/fail/ref=ConservativeArgumentNullness.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AconservativeArgumentNullnessAfterInvocation=on ConservativeArgumentNullness.java
 * @compile/fail/ref=ConservativeArgumentNullness.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext -AconservativeArgumentNullnessAfterInvocation ConservativeArgumentNullness.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

public class ConservativeArgumentNullness {
    @Nullable String name = "";

    void use(Object o) {
        name = null;
    }

    void test() {
        if (name != null) {
            use(name);
            name.length();
        }
    }
}
