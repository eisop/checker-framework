/*
 * @test
 * @summary Test that -Adetailedmsgtext prints an argument of several lines on one line, with " / "
 * between the lines. The type.arguments.not.inferred error here is a false positive whose
 * unsatisfiable constraint has a history of several lines; if inference succeeds, choose another
 * error with such an argument.
 *
 * @compile/fail/ref=DetailedMessageMultiLineArgument.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Adetailedmsgtext DetailedMessageMultiLineArgument.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class DetailedMessageMultiLineArgument {
    class Outer<T extends @Nullable Object> {
        class Plain {
            T t() {
                throw new Error();
            }
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    void m(Outer<@Nullable String>.Plain plain) {
        app(plain, Outer<@Nullable String>.Plain::t);
    }
}
