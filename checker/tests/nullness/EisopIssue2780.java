// A standalone result expression of a conditional expression argument, or of the body of an
// explicitly typed lambda argument, determines the type arguments together with the other
// arguments, even if another result expression is an implicitly typed lambda or an inexact method
// reference.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class EisopIssue2780 {
    static <T extends @Nullable Object, R> R app(Function<T, R> f, T t) {
        return f.apply(t);
    }

    static <T extends @Nullable Object, R> R sup(Supplier<Function<T, R>> f, T t) {
        return f.get().apply(t);
    }

    static <T extends @Nullable Object, R> R array(Function<T[], R> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object, R> R list(Function<List<T>, R> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object, R> R extendsList(Function<List<? extends T>, R> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object, R> R inner(Function<Outer<T>.Inner, R> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object, R> R two(Function<T, R> f, Function<T, R> g, T t) {
        return f.apply(t);
    }

    @SafeVarargs
    static <T extends @Nullable Object, R> R varargs(T t, Function<T, R>... fs) {
        return fs[0].apply(t);
    }

    static <T extends @Nullable Object, R, F extends Function<T, R>> R bounded(F f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object, R> R wildcardSup(
            Supplier<? extends Function<T, R>> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object> T enclosing(Function<T, Outer<T>.Inner> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object> T enclosingWildcard(
            Function<T, Outer<? extends T>.Inner> f, T t) {
        throw new Error();
    }

    static <T extends @Nullable Object> T test(Predicate<? extends T> p, T t) {
        return t;
    }

    static class Outer<T extends @Nullable Object> {
        class Inner {}
    }

    static class Box<T extends @Nullable Object, R> {
        Box(Function<T, R> f, T t) {}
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

    String lambdaReturnsConditional(boolean b, Function<@Nullable String, String> s) {
        return sup(() -> b ? s : x -> "b", "a");
    }

    String lambdaReturnsInBlock(boolean b, Function<@Nullable String, String> s) {
        return sup(
                () -> {
                    if (b) {
                        return s;
                    }
                    return x -> "b";
                },
                "a");
    }

    String lambdaParameterOfLambdaResult(boolean b, Function<@Nullable String, String> s) {
        // :: error: (dereference.of.nullable)
        return sup(() -> b ? s : x -> x.toString(), "a");
    }

    String arrayTypeArgument(boolean b, Function<@Nullable String[], String> s) {
        return array(b ? s : x -> "b", "a");
    }

    String listTypeArgument(boolean b, Function<List<@Nullable String>, String> s) {
        return list(b ? s : x -> "b", "a");
    }

    String nestedWildcard(boolean b, Function<List<? extends @Nullable String>, String> s) {
        return extendsList(b ? s : x -> "b", "a");
    }

    String enclosingTypeArgument(boolean b, Function<Outer<@Nullable String>.Inner, String> s) {
        return inner(b ? s : x -> "b", "a");
    }

    String twoConditionals(boolean b, Function<@Nullable String, String> s) {
        return two(b ? s : x -> "b", b ? x -> "c" : s, "a");
    }

    String varargsConditional(boolean b, Function<@Nullable String, String> s) {
        return varargs("a", b ? s : x -> "b");
    }

    void diamond(boolean b, Function<@Nullable String, String> s) {
        new Box<>(b ? s : x -> "b", "a");
    }

    void wildcardTypeArgument(boolean b, Predicate<@Nullable String> p) {
        // False positive: p only gives T a lower bound, which would change the Java type of T:
        // javac infers Object, not String.  So p does not determine T, which is inferred from "a"
        // alone.
        // :: error: (argument.type.incompatible)
        test(b ? p : x -> true, "a");
    }

    String enclosingLambdaParameter(boolean b, Function<@Nullable String, String> s) {
        return app(f -> app(b ? f : x -> "b", "a"), s);
    }

    String standaloneNextToInvocation(boolean b, boolean c, Function<@Nullable String, String> s) {
        return app(b ? s : c ? id(s) : x -> "b", "a");
    }

    void enclosingTypeOfReturnType(boolean b, Outer<@Nullable String>.Inner in) {
        enclosing(b ? y -> in : (@Nullable String x) -> in, "a");
    }

    void enclosingWildcardOfReturnType(boolean b, Outer<@Nullable String>.Inner in) {
        // False positive: like wildcardTypeArgument, for the enclosing type of the return type.
        // :: error: (return.type.incompatible)
        enclosingWildcard(b ? y -> in : (@Nullable String x) -> in, "a");
    }

    String typeVariableParameter(boolean b, Function<@Nullable String, String> s) {
        // False positive: the parameter type F is a type variable, which a standalone expression
        // gives a lower bound.
        // :: error: (argument.type.incompatible)
        return bounded(b ? s : x -> "b", "a");
    }

    String wildcardSupplier(boolean b, Function<@Nullable String, String> s) {
        // False positive: the function type of a wildcard-parameterized target type is only known
        // when the lambda is reduced.
        // :: error: (return.type.incompatible)
        return wildcardSup(() -> b ? s : x -> "b", "a");
    }
}
