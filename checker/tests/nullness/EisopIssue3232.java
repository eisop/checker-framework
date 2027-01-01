// Tests type argument inference for generic invocations as arguments, where the type variable of
// the outer invocation or of a supertype of the argument's type is used with an annotation.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

class EisopIssue3232 {
    static class Pair<A extends @Nullable Object> {
        Pair(List<@NonNull A> x, List<@NonNull A> y) {}
    }

    static class Mixed<A extends @Nullable Object> {
        Mixed(List<@NonNull A> x, List<@Nullable A> y) {}
    }

    static class NullableElements<A extends @Nullable Object> {
        NullableElements(List<@Nullable A> x, List<@Nullable A> y) {}
    }

    static class Box<A extends @Nullable Object> {
        Box(List<@NonNull A> x) {}
    }

    abstract static class NonNullList<E extends @Nullable Object> implements List<@NonNull E> {
        static <T extends Object> NonNullList<T> empty() {
            throw new Error();
        }

        static <T extends Object> NonNullList<T> copyOf(List<? extends T> l) {
            throw new Error();
        }
    }

    static <T extends Object> List<T> empty() {
        throw new Error();
    }

    static <T extends @Nullable Object> List<T> emptyNullable() {
        throw new Error();
    }

    static <T extends @Nullable Object> List<T> of(T t) {
        throw new Error();
    }

    static <T extends @Nullable Object> List<@Nullable T> nullableElements(T t) {
        throw new Error();
    }

    static <S extends @Nullable Object> S first(List<S> l) {
        throw new Error();
    }

    static void use(Object o) {}

    Object field = "";

    static <A extends @Nullable Object> void three(
            List<@NonNull A> x, List<@NonNull A> y, List<@NonNull A> z) {}

    <Q> void twoArguments(String s) {
        Pair<String> p1 = new Pair<>(empty(), empty());
        Pair<String> p2 = new Pair<>(emptyNullable(), emptyNullable());
        Pair<String> p3 = new Pair<>(of(s), empty());
        Pair<@Nullable String> p4 = new Pair<>(empty(), empty());
        Pair<Q> p5 = new Pair<>(empty(), empty());
        Mixed<String> m = new Mixed<>(empty(), emptyNullable());
        three(empty(), of(s), emptyNullable());
    }

    <Q extends Object> void annotatedSupertype(List<Q> l, List<String> strings) {
        Box<Q> b1 = new Box<>(NonNullList.copyOf(l));
        Box<Q> b2 = new Box<>(NonNullList.empty());
        Box<String> b3 = new Box<>(NonNullList.copyOf(strings));
        Box<String> b4 = new Box<>(NonNullList.empty());
        Pair<Q> p = new Pair<>(NonNullList.copyOf(l), NonNullList.empty());
    }

    void errors(@Nullable String s, List<@Nullable String> l) {
        // :: error: (argument.type.incompatible)
        Pair<String> p = new Pair<>(of(s), empty());
        // :: error: (type.argument.type.incompatible)
        Mixed<String> m = new Mixed<>(empty(), empty());
        // :: error: (type.argument.type.incompatible)
        NullableElements<String> n = new NullableElements<>(emptyNullable(), empty());
        // :: error: (type.arguments.not.inferred)
        Box<String> b = new Box<>(NonNullList.copyOf(l));
    }

    // The result is nullable, whatever the target type is.
    void nullableResult(String s) {
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        field = first(nullableElements(s));
        // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
        use(first(nullableElements(s)));
    }
}
