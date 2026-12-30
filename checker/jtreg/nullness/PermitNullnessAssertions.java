/*
 * @test
 * @summary Test that the assertion methods in permit-nullness-assertion-exception.astub have no
 * side effects, so that their postcondition applies to an argument that contains a method call.
 *
 * @compile -processor org.checkerframework.checker.nullness.NullnessChecker -Astubs=permit-nullness-assertion-exception.astub -AstubNoWarnIfNotFound -Werror PermitNullnessAssertions.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Objects;

public class PermitNullnessAssertions {
    @Nullable String name;

    @Pure
    @Nullable String getName() {
        return name;
    }

    static void requireNonNull(PermitNullnessAssertions p) {
        Objects.requireNonNull(p.getName());
        p.getName().length();
    }

    static void requireNonNullWithMessage(PermitNullnessAssertions p) {
        Objects.requireNonNull(p.getName(), "no name");
        p.getName().length();
    }

    static void otherFact(PermitNullnessAssertions p, @Nullable Object o) {
        if (p.name != null) {
            Objects.requireNonNull(o);
            p.name.length();
        }
    }
}
