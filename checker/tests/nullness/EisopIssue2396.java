// A generic method invocation in a conditional expression that is an argument of a generic method
// together with a lambda is inferred against the type of the whole argument.

import org.checkerframework.checker.nullness.qual.Nullable;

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
}
