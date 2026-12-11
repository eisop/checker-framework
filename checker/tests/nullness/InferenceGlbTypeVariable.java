// The greatest lower bound of the upper bounds of an inference variable is a subtype of each of
// them, also if one of them is a type variable without a primary annotation.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Consumer;

public class InferenceGlbTypeVariable {
    static <R> void plain(Consumer<? super R> a, Consumer<? super R> b) {}

    static <R> R plainResult(Consumer<? super R> a, Consumer<? super R> b) {
        throw new Error();
    }

    static <R> void annotated(Consumer<? super R> a, Consumer<? super @Nullable R> b) {}

    static <R> void annotatedFirst(Consumer<? super @Nullable R> a, Consumer<? super R> b) {}

    <T, U extends T> void subVariable(Consumer<T> t, Consumer<@Nullable U> u) {
        plain(t, u);
    }

    <T, U extends T> void subVariableFirst(Consumer<T> t, Consumer<@Nullable U> u) {
        plain(u, t);
    }

    <T, U extends T> U subVariableResult(Consumer<T> t, Consumer<@Nullable U> u) {
        return plainResult(t, u);
    }

    <T, U extends T> void ignoredSubVariable(Consumer<T> t, Consumer<@Nullable U> u) {
        annotated(t, u);
    }

    <T, U extends T> void ignoredSubVariableFirst(Consumer<T> t, Consumer<@Nullable U> u) {
        annotatedFirst(u, t);
    }

    <T> void sameVariable(Consumer<T> t, Consumer<@Nullable T> nullable) {
        plain(nullable, t);
    }

    <T> T sameVariableResult(Consumer<T> t, Consumer<@Nullable T> nullable) {
        return plainResult(nullable, t);
    }
}
