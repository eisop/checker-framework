// The greatest lower bound of the upper bounds of an inference variable is a subtype of each of
// them, also if one of them is a type variable without a primary annotation.

import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.MustCallUnknown;

public class InferenceGlbTypeVariable {
    interface Sink<X extends @MustCallUnknown Object> {
        void accept(X x);
    }

    static <R extends @MustCallUnknown Object> void plain(Sink<? super R> a, Sink<? super R> b) {}

    static <R extends @MustCallUnknown Object> R plainResult(Sink<? super R> a, Sink<? super R> b) {
        throw new Error();
    }

    static <R extends @MustCallUnknown Object> void unknown(
            Sink<? super R> a, Sink<? super @MustCallUnknown R> b) {}

    static <R extends @MustCallUnknown Object> void unknownFirst(
            Sink<? super @MustCallUnknown R> a, Sink<? super R> b) {}

    <T extends @MustCallUnknown Object, U extends T> void subVariable(
            Sink<T> t, Sink<@MustCallUnknown U> u) {
        plain(t, u);
    }

    <T extends @MustCallUnknown Object, U extends T> void subVariableFirst(
            Sink<T> t, Sink<@MustCallUnknown U> u) {
        plain(u, t);
    }

    <T extends @MustCallUnknown Object, U extends T> U subVariableResult(
            Sink<T> t, Sink<@MustCallUnknown U> u) {
        return plainResult(t, u);
    }

    <T extends @MustCallUnknown Object, U extends T> void subVariableLowered(
            Sink<T> t, Sink<@MustCall("close") U> u) {
        plain(t, u);
    }

    <T extends @MustCallUnknown Object, U extends T> void ignoredSubVariable(
            Sink<T> t, Sink<@MustCallUnknown U> u) {
        unknown(t, u);
    }

    <T extends @MustCallUnknown Object, U extends T> void ignoredSubVariableFirst(
            Sink<T> t, Sink<@MustCallUnknown U> u) {
        unknownFirst(u, t);
    }

    <T extends @MustCallUnknown Object> void sameVariable(Sink<T> t, Sink<@MustCallUnknown T> u) {
        plain(u, t);
    }

    <T extends @MustCallUnknown Object> T sameVariableResult(
            Sink<T> t, Sink<@MustCallUnknown T> u) {
        return plainResult(u, t);
    }
}
