/*
 * @test
 * @summary Test case for https://github.com/eisop/checker-framework/issues/3280 : a built-in stub file
 * has an entry for a method with an exception or a parameter whose class is not on the classpath.
 *
 * @compile lib/MultipleFailuresError.java lib/Executable.java lib/Assertions.java
 * @clean org.opentest4j.MultipleFailuresError
 * @compile/fail/ref=MissingClassInSignature.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext MissingClassInSignature.java
 * @compile -processor org.checkerframework.checker.signedness.SignednessChecker MissingClassInSignature.java
 * @clean org.junit.jupiter.api.function.Executable
 * @compile/fail/ref=MissingClassInSignature.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext MissingClassInSignature.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.jupiter.api.Assertions;

public class MissingClassInSignature {
    void test(@Nullable Object o) {
        // The entries for the other methods of the class still apply.
        Assertions.assertNotNull("");
        Assertions.assertNotNull(o);
    }
}
