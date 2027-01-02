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

    void requireNonNull() {
        Objects.requireNonNull(getName());
        getName().length();
    }

    void requireNonNullWithMessage() {
        Objects.requireNonNull(getName(), "no name");
        getName().length();
    }

    void requireNonNullWithSupplier() {
        Objects.requireNonNull(getName(), () -> "no name");
        getName().length();
    }

    void nonNull() {
        if (Objects.nonNull(getName()) || !Objects.isNull(getName())) {
            getName().length();
        }
    }
}
