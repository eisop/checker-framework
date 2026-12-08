// A standalone result expression of a conditional expression argument, or of the body of an
// explicitly typed lambda argument, determines the type arguments together with the other
// arguments,
// even if another result expression is an implicitly typed lambda.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2780 {
    static <T, R> R app(Function<T, R> f, T t) {
        return f.apply(t);
    }

    static <T, R> R sup(Supplier<Function<T, R>> f, T t) {
        return f.get().apply(t);
    }

    static <T, R> R array(Function<T[], R> f, T t) {
        throw new Error();
    }

    static <T, R> R list(Function<List<T>, R> f, T t) {
        throw new Error();
    }

    static <T, R> R two(Function<T, R> f, Function<T, R> g, T t) {
        return f.apply(t);
    }

    static <U> U id(U u) {
        return u;
    }

    String plain(Function<@Tainted String, @Tainted String> s) {
        return app(s, "a");
    }

    String lambdaSecond(boolean b, Function<@Tainted String, @Tainted String> s) {
        return app(b ? s : x -> x, "a");
    }

    String lambdaFirst(boolean b, Function<@Tainted String, @Tainted String> s) {
        return app(b ? x -> x : s, "a");
    }

    String invocation(boolean b, Function<@Tainted String, @Tainted String> s) {
        // False positive: a result expression that needs type argument inference itself does not
        // determine T, which is inferred from "a" alone.
        // :: error: (type.arguments.not.inferred)
        return app(b ? id(s) : x -> x, "a");
    }

    @Untainted String untaintedResult(boolean b, Function<@Tainted String, @Untainted String> s) {
        return app(b ? s : x -> "b", "a");
    }

    @Untainted String lambdaParameterIsTainted(boolean b, Function<@Tainted String, @Untainted String> s) {
        // :: error: (return.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        return app(b ? s : x -> x, "a");
    }

    String taintedArgument(
            boolean b, Function<@Untainted String, @Untainted String> s, @Tainted String t) {
        // :: error: (type.arguments.not.inferred)
        return app(b ? s : x -> x, t);
    }

    String taintedArgumentPlain(
            Function<@Untainted String, @Untainted String> s, @Tainted String t) {
        // :: error: (type.arguments.not.inferred)
        return app(s, t);
    }

    String lambdaReturnsConditional(boolean b, Function<@Tainted String, @Tainted String> s) {
        return sup(() -> b ? s : x -> x, "a");
    }

    String arrayTypeArgument(boolean b, Function<@Tainted String[], @Tainted String> s) {
        return array(b ? s : x -> "b", "a");
    }

    String listTypeArgument(boolean b, Function<List<@Tainted String>, @Tainted String> s) {
        return list(b ? s : x -> "b", "a");
    }

    String twoConditionals(boolean b, Function<@Tainted String, @Tainted String> s) {
        return two(b ? s : x -> x, b ? x -> x : s, "a");
    }

    String enclosingLambdaParameter(boolean b, Function<@Tainted String, @Tainted String> s) {
        return app(f -> app(b ? f : x -> x, "a"), s);
    }
}
