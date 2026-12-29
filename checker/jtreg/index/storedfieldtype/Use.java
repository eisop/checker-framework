/*
 * @test
 * @summary The class file must not contain a qualifier that a checker derives from a written one.
 *
 * The Lower Bound Checker derives `@NonNegative` from the `@IntRange` annotation of the field. If
 * it were stored, the Value Checker would read it as a second range.
 *
 * @compile -processor org.checkerframework.checker.index.IndexChecker Declaration.java
 * @compile -processor org.checkerframework.checker.index.IndexChecker Use.java
 */

import org.checkerframework.checker.index.qual.NonNegative;

class Use {
    Object[] boxed(Declaration d) {
        return new Object[] {d.field};
    }

    void derived(Declaration d) {
        @NonNegative int i = d.field;
    }
}
