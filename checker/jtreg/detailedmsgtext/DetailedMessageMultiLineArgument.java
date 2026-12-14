/*
 * @test
 * @summary Test that -Adetailedmsgtext prints an argument of several lines on one line, with " / "
 * between the lines. The unsatisfiable constraint of type.arguments.not.inferred has a history of
 * several lines.
 *
 * @compile/fail/ref=DetailedMessageMultiLineArgument.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Adetailedmsgtext DetailedMessageMultiLineArgument.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class DetailedMessageMultiLineArgument {
    static <T extends @NonNull Object> T first(List<T> list) {
        throw new Error();
    }

    Object m(List<@Nullable String> list) {
        return first(list);
    }
}
