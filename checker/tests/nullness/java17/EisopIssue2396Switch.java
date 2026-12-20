// @below-java17-jdk-skip-test

// A generic method invocation in a switch expression that is an argument of a generic method
// together with a lambda is inferred against the type of the whole argument.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2396Switch {
    interface Opt<T extends @Nullable Object> {
        boolean isPresent();
    }

    interface BR<T extends @Nullable Object> {
        Opt<T> getValue();

        static <R extends @Nullable Object> BR<R> of(R r) {
            throw new Error();
        }
    }

    static <K> K just(K k) {
        return k;
    }

    static BR<@Nullable String> nullableTarget(Opt<@Nullable String> body, int i) {
        return just(
                switch (i) {
                    case 0 -> () -> body;
                    default -> BR.of(null);
                });
    }

    static BR<String> nonNullTarget(Opt<String> body, int i, String s) {
        return just(
                switch (i) {
                    case 0 -> () -> body;
                    default -> BR.of(s);
                });
    }

    static BR<String> nullableArgument(Opt<String> body, int i) {
        // :: error: (type.arguments.not.inferred)
        return just(
                switch (i) {
                    case 0 -> () -> body;
                    default -> BR.of(null);
                });
    }
}
