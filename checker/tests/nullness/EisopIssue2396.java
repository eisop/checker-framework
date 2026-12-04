// A generic method invocation in a conditional expression that is an argument of a generic method
// together with a lambda is inferred against the type of the whole argument.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2396 {
    interface Opt<T extends @Nullable Object> {
        boolean isPresent();
    }

    interface BR<T extends @Nullable Object> {
        Opt<T> getValue();

        static <R extends @Nullable Object> BR<R> unsatisfied() {
            throw new Error();
        }

        static <R extends @Nullable Object> BR<R> of(R r) {
            throw new Error();
        }

        @SafeVarargs
        static <R extends @Nullable Object> BR<R> ofAll(R... rs) {
            throw new Error();
        }

        static <R extends @Nullable Object> BR<R> ofFn(Function<String, R> f) {
            throw new Error();
        }

        static <R extends @Nullable Object, S extends @Nullable Object> BR<R> ofFn2(
                Function<S, R> f, S s) {
            throw new Error();
        }
    }

    static <K> K just(K k) {
        return k;
    }

    static <T> BR<T> lambdaFirst(Opt<T> body) {
        return just(body.isPresent() ? () -> body : BR.unsatisfied());
    }

    static <T> BR<T> lambdaSecond(Opt<T> body) {
        return just(body.isPresent() ? BR.unsatisfied() : () -> body);
    }

    static BR<@Nullable String> nullableTarget(Opt<@Nullable String> body, boolean b) {
        return just(b ? () -> body : BR.of(null));
    }

    static BR<String> nonNullTarget(Opt<String> body, boolean b) {
        // :: error: (type.arguments.not.inferred)
        return just(b ? () -> body : BR.of(null));
    }

    static class Impl<T extends @Nullable Object> implements BR<T> {
        Impl(T t) {}

        public Opt<T> getValue() {
            throw new Error();
        }
    }

    static <U extends @Nullable Object> U id(U u) {
        return u;
    }

    static <K> K just2(K a, K b) {
        return a;
    }

    static BR<String> constructor(Opt<String> body, boolean b, String s) {
        return just(b ? new Impl<>(s) : () -> body);
    }

    static BR<String> nullableConstructorArgument(Opt<String> body, boolean b, @Nullable String s) {
        // :: error: (type.arguments.not.inferred)
        return just(b ? new Impl<>(s) : () -> body);
    }

    static BR<String> lambdaArgument(Opt<String> body, boolean b) {
        return just(b ? () -> body : BR.ofFn(x -> x.trim()));
    }

    static BR<@Nullable String> nullableLambdaArgument(Opt<@Nullable String> body, boolean b) {
        return just(b ? () -> body : BR.ofFn(x -> null));
    }

    static BR<String> nonNullLambdaArgument(Opt<String> body, boolean b) {
        // :: error: (return.type.incompatible)
        return just(b ? () -> body : BR.ofFn(x -> null));
    }

    static BR<String> twoTypeArguments(Opt<String> body, boolean b) {
        return just(b ? () -> body : BR.ofFn2(x -> x.toString(), 1));
    }

    static BR<String> doublyNested(Opt<String> body, boolean b, String s) {
        return just(b ? () -> body : BR.of(id(s)));
    }

    static BR<String> nullableDoublyNested(Opt<String> body, boolean b, @Nullable String s) {
        // :: error: (type.arguments.not.inferred)
        return just(b ? () -> body : BR.of(id(s)));
    }

    static BR<String> twoArguments(Opt<String> body, boolean b) {
        return just2(b ? () -> body : BR.unsatisfied(), b ? BR.unsatisfied() : () -> body);
    }

    static BR<String> varargs(Opt<String> body, boolean b, String s) {
        return just(b ? () -> body : BR.ofAll(s, s));
    }
}
