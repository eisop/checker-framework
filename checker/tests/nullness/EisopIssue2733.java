// Each operand of a poly conditional expression is checked against the target type, so a lambda
// operand gets the target type, also as an argument or a returned expression.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2733 {
    static <T> T id(T t) {
        return t;
    }

    static <E> List<E> list() {
        return new ArrayList<>();
    }

    static List<String> nonNulls() {
        return new ArrayList<>();
    }

    static void take(Supplier<List<@Nullable String>> s) {}

    void argument(boolean b) {
        take(b ? () -> list() : () -> list());
        take(b ? () -> new ArrayList<>() : ArrayList::new);
        take((b ? () -> list() : () -> list()));
    }

    void genericArgument(boolean b) {
        Supplier<List<@Nullable String>> s = id(b ? () -> list() : () -> list());
    }

    Supplier<List<@Nullable String>> returned(boolean b) {
        return b ? () -> list() : ArrayList::new;
    }

    void wrongOperand(boolean b, Supplier<List<String>> nonNull) {
        // :: error: (argument.type.incompatible)
        take(b ? nonNull : () -> list());
    }

    void wrongLambda(boolean b) {
        // :: error: (return.type.incompatible)
        take(b ? () -> nonNulls() : () -> list());
    }

    interface Opt<T> {}

    interface Holder<T> {
        Opt<T> get();
    }

    static <T> Holder<? extends T> wildcardTarget(Opt<T> body, boolean b) {
        return id(b ? () -> body : () -> body);
    }
}
