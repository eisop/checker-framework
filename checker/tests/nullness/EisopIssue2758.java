// A generic method invocation with an argument in a conditional expression that is an argument of
// a generic method together with a lambda is inferred against the type of the whole argument.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Supplier;

public class EisopIssue2758 {
    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    Supplier<String> nonNull(boolean b, Supplier<String> s) {
        return id(b ? id(s) : () -> "a");
    }

    Supplier<@Nullable String> nullable(boolean b, Supplier<@Nullable String> s) {
        return id(b ? id(s) : () -> null);
    }

    Supplier<@Nullable String> nullableLambdaFirst(boolean b, Supplier<@Nullable String> s) {
        return id(b ? () -> null : id(s));
    }

    Supplier<String> nullableSupplier(boolean b, Supplier<@Nullable String> s) {
        // :: error: (type.arguments.not.inferred)
        return id(b ? id(s) : () -> "a");
    }

    Supplier<String> nullableLambdaResult(boolean b, Supplier<String> s) {
        // :: error: (return.type.incompatible)
        return id(b ? id(s) : () -> null);
    }
}
