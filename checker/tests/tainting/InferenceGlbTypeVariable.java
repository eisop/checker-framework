// The greatest lower bound of the upper bounds of an inference variable is a subtype of each of
// them, also if one of them is a type variable without a primary annotation.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Consumer;

public class InferenceGlbTypeVariable {
    static <R> void plain(Consumer<? super R> a, Consumer<? super R> b) {}

    static <R> R plainResult(Consumer<? super R> a, Consumer<? super R> b) {
        throw new Error();
    }

    static <R> void tainted(Consumer<? super R> a, Consumer<? super @Tainted R> b) {}

    static <R> void taintedFirst(Consumer<? super @Tainted R> a, Consumer<? super R> b) {}

    static <R> void untainted(Consumer<? super R> a, Consumer<? super @Untainted R> b) {}

    <T, U extends T> void subVariable(Consumer<T> t, Consumer<@Tainted U> u) {
        plain(t, u);
    }

    <T, U extends T> void subVariableFirst(Consumer<T> t, Consumer<@Tainted U> u) {
        plain(u, t);
    }

    <T, U extends T> U subVariableResult(Consumer<T> t, Consumer<@Tainted U> u) {
        return plainResult(t, u);
    }

    <T, U extends T> void ignoredSubVariable(Consumer<T> t, Consumer<@Tainted U> u) {
        tainted(t, u);
    }

    <T, U extends T> void ignoredSubVariableFirst(Consumer<T> t, Consumer<@Tainted U> u) {
        taintedFirst(u, t);
    }

    <T, U extends T> void ignoredUntainted(Consumer<T> t, Consumer<@Untainted U> u) {
        untainted(t, u);
    }

    <T> void sameVariable(Consumer<T> t, Consumer<@Tainted T> tainted) {
        plain(tainted, t);
    }

    <T> T sameVariableResult(Consumer<T> t, Consumer<@Tainted T> tainted) {
        return plainResult(tainted, t);
    }
}
