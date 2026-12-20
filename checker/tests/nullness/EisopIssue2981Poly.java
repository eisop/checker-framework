// The lower bound of the type variable that type argument inference creates for the capture of a
// wildcard whose lower bound has a polymorphic qualifier. If the polymorphic qualifier is not yet
// resolved, as when the argument for the polymorphic formal parameter is itself a generic method
// invocation, the qualifier lower bounds of the inference variable are used instead.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

import java.util.List;

class EisopIssue2981Poly {
    static class Box<E extends @Nullable Object> {
        void set(E e) {}
    }

    static <T> Box<@PolyNull ? extends @Nullable List<T>> gen(@PolyNull Object x) {
        throw new Error();
    }

    static <T> @Nullable T nullable() {
        throw new Error();
    }

    static <T> @NonNull T nonnull() {
        throw new Error();
    }

    // The lower bound of A is @Nullable, so the method may store null.
    static <@Nullable A extends @Nullable Object> void clear(Box<A> box) {
        box.set(null);
    }

    void variables(@Nullable Object n, Object nn) {
        Box<@Nullable ? extends @Nullable List<String>> p = gen(n);
        clear(p);
        Box<? extends @Nullable List<String>> q = gen(nn);
        // :: error: (type.argument.type.incompatible)
        clear(q);
    }

    void nullableArgument(@Nullable Object n) {
        clear(gen(n));
        clear(gen(EisopIssue2981Poly.<Object>nullable()));
        clear(gen(nullable()));
    }

    void nonNullArgument(Object nn) {
        // :: error: (type.argument.type.incompatible)
        clear(gen(nn));
        // :: error: (type.argument.type.incompatible)
        clear(gen(EisopIssue2981Poly.<Object>nonnull()));
        // :: error: (argument.type.incompatible)
        clear(gen(nonnull()));
    }

    // The capture of an unbounded wildcard has the lower bound of the type parameter.
    static class Pair<@Nullable E extends @Nullable Object, T> {
        void put(E e) {}
    }

    static <T> Pair<?, T> genPair() {
        throw new Error();
    }

    static <@Nullable A extends @Nullable Object, B> void clearPair(Pair<A, B> p) {
        p.put(null);
    }

    void unbounded(Pair<?, String> p) {
        clearPair(p);
        clearPair(genPair());
    }
}
