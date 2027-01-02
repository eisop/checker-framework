/*
 * @test
 * @summary Test case for https://github.com/eisop/checker-framework/issues/3280 : a stub file has an
 * entry for a method that the class inherits, and the class of the exception of that method is not on
 * the classpath.
 *
 * @compile libinherited/MultipleFailuresError.java libinherited/AssertionsBase.java libinherited/Assertions.java
 * @clean org.opentest4j.MultipleFailuresError
 * @compile -processor org.checkerframework.checker.nullness.NullnessChecker MissingClassInInheritedSignature.java
 * @compile -processor org.checkerframework.checker.signedness.SignednessChecker -Astubs=MissingClassInInheritedSignature.astub MissingClassInInheritedSignature.java
 */

import org.junit.jupiter.api.Assertions;

public class MissingClassInInheritedSignature {
    void test() {
        Assertions.assertTrue(true);
    }
}
