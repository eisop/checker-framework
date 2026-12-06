// A standalone result expression of a conditional expression argument determines the type
// arguments together with the other arguments, even if another result expression is an implicitly
// typed lambda or an inexact method reference.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2780 {
    static <T extends @Nullable Object, R> R app(Function<T, R> f, T t) {
        return f.apply(t);
    }

    static <U extends @Nullable Object> U id(U u) {
        return u;
    }

    String plain(Function<@Nullable String, String> s) {
        return app(s, "a");
    }

    String lambdaSecond(boolean b, Function<@Nullable String, String> s) {
        return app(b ? s : x -> "b", "a");
    }

    String lambdaFirst(boolean b, Function<@Nullable String, String> s) {
        return app(b ? x -> "b" : s, "a");
    }

    String parenthesized(boolean b, Function<@Nullable String, String> s) {
        return app((b ? (s) : (x -> "b")), "a");
    }

    String nestedConditional(boolean b, Function<@Nullable String, String> s) {
        return app(b ? x -> "b" : b ? s : x -> "c", "a");
    }

    String invocation(boolean b, Function<@Nullable String, String> s) {
        // False positive: a result expression that needs type argument inference itself does not
        // determine T, which is inferred from "a" alone.
        // :: error: (type.arguments.not.inferred)
        return app(b ? id(s) : x -> "b", "a");
    }

    String methodReference(boolean b, Function<@Nullable String, String> s) {
        return app(b ? s : String::valueOf, "a");
    }

    String lambdaParameterIsNullable(boolean b, Function<@Nullable String, String> s) {
        // :: error: (dereference.of.nullable)
        return app(b ? s : x -> x.toString(), "a");
    }

    String nullableArgument(boolean b, Function<String, String> s, @Nullable String n) {
        // :: error: (type.arguments.not.inferred)
        return app(b ? s : x -> "b", n);
    }

    String nullableArgumentPlain(Function<String, String> s, @Nullable String n) {
        // :: error: (type.arguments.not.inferred)
        return app(s, n);
    }

    String nullableResult(boolean b, Function<@Nullable String, @Nullable String> s) {
        // :: error: (return.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        return app(b ? s : x -> "b", "a");
    }
}
