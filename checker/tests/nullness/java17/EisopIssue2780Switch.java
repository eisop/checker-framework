// @below-java17-jdk-skip-test

// A standalone result expression of a switch expression argument determines the type arguments
// together with the other arguments, even if another result expression is an implicitly typed
// lambda.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2780Switch {
    static <T extends @Nullable Object, R> R app(Function<T, R> f, T t) {
        return f.apply(t);
    }

    static <U extends @Nullable Object> U id(U u) {
        return u;
    }

    String arrows(int i, Function<@Nullable String, String> s) {
        return app(
                switch (i) {
                    case 1 -> s;
                    case 2 -> id(s);
                    default -> x -> "b";
                },
                "a");
    }

    String yields(int i, Function<@Nullable String, String> s) {
        return app(
                switch (i) {
                    case 1:
                        yield x -> "b";
                    default:
                        yield s;
                },
                "a");
    }

    String lambdaParameterIsNullable(int i, Function<@Nullable String, String> s) {
        return app(
                switch (i) {
                    case 1 -> s;
                    // :: error: (dereference.of.nullable)
                    default -> x -> x.toString();
                },
                "a");
    }

    String nullableArgument(int i, Function<String, String> s, @Nullable String n) {
        // :: error: (type.arguments.not.inferred)
        return app(
                switch (i) {
                    case 1 -> s;
                    default -> x -> "b";
                },
                n);
    }
}
