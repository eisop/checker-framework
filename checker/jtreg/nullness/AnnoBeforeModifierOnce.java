/*
 * @test
 * @summary The warnings about the position of a type annotation do not depend on the checker, so the
 *     Nullness Checker reports each of them once, not also from each of its subcheckers.
 *
 * @compile/ref=AnnoBeforeModifierOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker AnnoBeforeModifierOnce.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class AnnoBeforeModifierOnce {
    @Nullable public Object field;

    @NonNull public Object method(@Nullable final Object parameter) {
        return "";
    }

    @Nullable @Deprecated Object declarationAnnotation;
}
