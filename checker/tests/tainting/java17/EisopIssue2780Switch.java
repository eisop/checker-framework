// @below-java17-jdk-skip-test

// A standalone result expression of a switch expression argument determines the type arguments
// together with the other arguments, even if another result expression is an implicitly typed
// lambda.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;

public class EisopIssue2780Switch {
    static <T, R> R app(Function<T, R> f, T t) {
        return f.apply(t);
    }

    static <U> U id(U u) {
        return u;
    }

    String arrows(int i, Function<@Tainted String, @Tainted String> s) {
        return app(
                switch (i) {
                    case 1 -> s;
                    case 2 -> id(s);
                    default -> x -> x;
                },
                "a");
    }

    String taintedArgument(
            int i, Function<@Untainted String, @Untainted String> s, @Tainted String t) {
        // :: error: (type.arguments.not.inferred)
        return app(
                switch (i) {
                    case 1 -> s;
                    default -> x -> x;
                },
                t);
    }
}
