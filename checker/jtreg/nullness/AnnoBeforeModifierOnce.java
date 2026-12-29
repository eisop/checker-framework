/*
 * @test
 * @summary The warnings about the position of a type annotation do not depend on the checker, so a
 *     checker reports each of them once, not also from each of its subcheckers. Older versions of
 *     javac print parentheses after the name of the annotation.
 * @requires jdk.version.major >= 17
 *
 * @compile/ref=AnnoBeforeModifierOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker AnnoBeforeModifierOnce.java
 * @compile/ref=AnnoBeforeModifierOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.index.IndexChecker AnnoBeforeModifierOnce.java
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
