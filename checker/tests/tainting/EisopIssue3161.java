// @below-java10-jdk-skip-test

// The upper bound of the capture of `? extends B` is `B & Named`. It has the qualifier of the upper
// bound of B, and its values are values of B.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue3161 {
    interface Named {}

    interface Box<T extends Named> {
        T get();
    }

    interface UntaintedBox<T extends @Untainted Named> {
        T get();
    }

    static void untainted(@Untainted Object o) {}

    static <B> void tainted(Box<? extends B> b) {
        // :: error: (argument.type.incompatible)
        untainted(b.get());
    }

    static <B extends @Untainted Object> void untaintedTypeVariable(Box<? extends B> b) {
        untainted(b.get());
    }

    static <B> void untaintedUse(Box<? extends @Untainted B> b) {
        untainted(b.get());
    }

    static <B extends @Untainted Object> void untaintedParameter(UntaintedBox<? extends B> b) {
        untainted(b.get());
    }

    static <B> B asTypeVariable(Box<? extends B> b) {
        return b.get();
    }

    static <B> B local(Box<? extends B> b) {
        B local = b.get();
        return local;
    }

    static <T> @Tainted T taint(T t) {
        return t;
    }

    // The annotation on the return type is not lost.
    static <B> B explicit(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return taint(b.get());
    }

    static <B> B conditional(Box<? extends B> b, boolean c) {
        var v = c ? b.get() : null;
        return v;
    }

    interface Sink<T> {
        void accept(T t);
    }

    static <T extends Named> T make(Sink<? super T> s) {
        throw new Error();
    }

    static <T extends Named> T makeFrom(Sink<? super T> s, T t) {
        throw new Error();
    }

    // The inferred type argument is `B & Named`.
    static <B> B inferred(Sink<B> s) {
        s.accept(make(s));
        return make(s);
    }

    // The annotation of another checker on the bound of the type variable does not matter.
    static <B extends @Nullable Object> B inferredWithNull(Sink<B> s) {
        return makeFrom(s, null);
    }
}
