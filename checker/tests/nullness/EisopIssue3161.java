// The capture of `? extends B` has the upper bound `B & Named`, whose nullness is that of the upper
// bound of B. A value of that type is still a value of B.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Supplier;

class EisopIssue3161 {
    interface Named {}

    interface Box<T extends @Nullable Named> {
        T get();

        List<T> list();
    }

    interface NonNullBox<T extends @NonNull Named> {
        T get();
    }

    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    static <T extends @Nullable Object> T choose(T a, T b) {
        return a;
    }

    static <T extends @Nullable Object> T unbox(Box<? extends T> b) {
        return b.get();
    }

    static <B extends @Nullable Object> void dereference(Box<? extends B> b) {
        // :: error: (dereference.of.nullable)
        b.get().toString();
        // :: error: (dereference.of.nullable)
        b.list().get(0).toString();
        // :: error: (dereference.of.nullable)
        id(b.get()).toString();
        // :: error: (dereference.of.nullable)
        unbox(b).toString();
        B local = b.get();
        // :: error: (dereference.of.nullable)
        local.toString();
    }

    static <B extends @Nullable Object> Named asOtherBound(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return b.get();
    }

    static <B extends @Nullable Object> List<? extends @NonNull Named> list(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return b.list();
    }

    static <B extends @Nullable Object> B nullable(Box<? extends @Nullable B> b) {
        // :: error: (return.type.incompatible)
        return b.get();
    }

    static <B extends @Nullable Object> Supplier<@NonNull Object> lambda(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return () -> b.get();
    }

    // A value of the captured type is a value of B and of @Nullable Named.

    static <B extends @Nullable Object> B asTypeVariable(Box<? extends B> b) {
        return b.get();
    }

    static <B extends @Nullable Object> @Nullable Named asNullable(Box<? extends B> b) {
        return b.get();
    }

    static <B extends @Nullable Object> B local(Box<? extends B> b) {
        B local = b.get();
        return local;
    }

    static <B extends @Nullable Object> B refined(Box<? extends B> b) {
        B local = b.get();
        if (local == null) {
            return local;
        }
        local.toString();
        return local;
    }

    static <B extends @Nullable Object> B inferred(Box<? extends B> b) {
        return id(b.get());
    }

    static <B extends @Nullable Object> B leastUpperBound(Box<? extends B> b, B other) {
        return choose(b.get(), choose(other, choose(b.get(), b.get())));
    }

    static <B extends @Nullable Object> B conditional(Box<? extends B> b, B other, boolean c) {
        return c ? b.get() : other;
    }

    static <B extends @Nullable Object> List<? extends B> listOfTypeVariable(Box<? extends B> b) {
        return b.list();
    }

    static <B extends @Nullable Object> Supplier<B> methodReference(Box<? extends B> b) {
        return b::get;
    }

    static <B extends @Nullable Object, C extends B> B subtype(Box<? extends C> b) {
        return b.get();
    }

    // The bounds that are not nullable make the captured type non-null.

    static <B extends @NonNull Object> void nonNullTypeVariable(Box<? extends B> b) {
        b.get().toString();
        @NonNull Named n = b.get();
    }

    static <B extends @Nullable Object> B nonNullUse(Box<? extends @NonNull B> b) {
        b.get().toString();
        return b.get();
    }

    static <B extends @Nullable Object> void nonNullParameter(NonNullBox<? extends B> b) {
        b.get().toString();
        Named n = b.get();
        n.toString();
    }

    static <B extends @Nullable Object> B nonNullParameterAsTypeVariable(
            NonNullBox<? extends B> b) {
        return b.get();
    }

    // An annotation that is written on a use of a type parameter is not lost.

    interface Sink<T extends @Nullable Object> {
        void accept(T t);
    }

    static <T extends @Nullable Object> @Nullable T makeNull(T t) {
        return null;
    }

    static <T extends @Nullable Named> @Nullable T nullFor(Sink<? super T> s) {
        return null;
    }

    static <T extends @Nullable Named> void feed(Sink<? super T> s, T t) {
        s.accept(t);
    }

    static <B extends @Nullable Object> B explicit(Box<? extends B> b) {
        // :: error: (return.type.incompatible)
        return makeNull(b.get());
    }

    static <B extends @Nullable Object> B explicitLocal(Box<? extends B> b) {
        B local = makeNull(b.get());
        // :: error: (return.type.incompatible)
        return local;
    }

    static <B extends @Nullable Object> void explicitGreatestLowerBound(Sink<B> s) {
        // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
        s.accept(nullFor(s));
    }

    // null is not a value of `B & Named`.
    static <B extends @Nullable Object> void nullArgument(Sink<B> s) {
        // :: error: (argument.type.incompatible)
        feed(s, null);
    }
}
