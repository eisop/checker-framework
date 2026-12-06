// A lambda or method reference operand of a poly conditional expression gets the target type of
// the conditional expression, and each operand of such a conditional expression is checked against
// the target type, also as an argument or a returned expression.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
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

    static void takeFunction(Function<@Nullable String, String> f) {}

    static void takeConsumer(Consumer<? super String> c) {}

    @SuppressWarnings("rawtypes")
    static void takeRaw(Supplier s) {}

    EisopIssue2733(Supplier<String> s) {}

    EisopIssue2733(boolean b) {
        // :: error: (return.type.incompatible)
        this(b ? () -> null : () -> "");
    }

    void lambdaBodies(boolean b) {
        // :: error: (dereference.of.nullable)
        takeFunction(b ? x -> x.toString() : x -> "a");
        // :: error: (methodref.receiver.invalid)
        Function<@Nullable String, Integer> f = b ? String::length : s -> 1;
        // :: error: (return.type.incompatible)
        BiFunction<String, @Nullable String, String> g = b ? (x, y) -> x : (x, y) -> y;
    }

    void nested(boolean b, boolean c) {
        take(b ? (c ? () -> list() : () -> list()) : () -> list());
    }

    void nullOperand(boolean b) {
        // :: error: (argument.type.incompatible)
        take(b ? null : () -> list());
    }

    void otherTargets(boolean b) {
        takeRaw(b ? () -> list() : () -> "");
        takeConsumer(b ? x -> {} : x -> {});
    }

    void parenthesized(boolean b) {
        take((() -> list()));
        take(b ? (() -> list()) : (ArrayList::new));
        Supplier<List<@Nullable String>> s = (b ? (() -> list()) : (ArrayList::new));
    }

    @SafeVarargs
    static void varargs(Supplier<String>... s) {}

    void mixed(boolean b, boolean c, Supplier<List<String>> nn) {
        // An inner conditional expression without a lambda or method reference result is checked
        // as a whole.
        // :: error: (argument.type.incompatible)
        take(b ? (c ? nn : nn) : () -> list());
        // :: error: (assignment.type.incompatible)
        Supplier<List<@Nullable String>> s = (b ? nn : () -> list());
        // :: error: (assignment.type.incompatible)
        Supplier<List<@Nullable String>> u = b ? (c ? nn : () -> list()) : () -> list();
        // :: error: (return.type.incompatible)
        varargs(b ? () -> null : () -> "");
        // :: error: (return.type.incompatible)
        Supplier<Supplier<String>> l = () -> b ? () -> null : () -> "";
        Runnable[] a = {b ? () -> {} : () -> {}};
        Supplier<List<@Nullable String>> g = id(b ? ArrayList::new : () -> list());
    }

    <T extends Runnable> void typeVariable(T t, boolean b) {
        Runnable r = b ? t : () -> {};
    }
}
