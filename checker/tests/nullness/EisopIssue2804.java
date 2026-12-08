// The implicitly typed lambda parameter x has the type Sub<Integer, S>.Inner, and javac writes its
// type tree as Super<S>.Inner, so x.t() has the type S. The type arguments of Super are validated
// at x as those of Sub's view as Super, so a type argument of Sub that is not passed to Super, as
// the @Nullable N below, is not checked against the bounds of Super.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2804 {
    static class Super<T extends @Nullable Object> {
        class Inner {
            T t() {
                throw new Error();
            }
        }
    }

    static class Sub<A extends @NonNull Object, B extends @Nullable Object> extends Super<B> {}

    static <X extends @Nullable Object, R extends @Nullable Object> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    <S extends @Nullable String> void implicitlyTyped(Sub<Integer, S>.Inner i) {
        // :: error: (dereference.of.nullable)
        app(i, x -> x.t().length());
    }

    void nonNull(Sub<Integer, String>.Inner i) {
        app(i, x -> x.t().length());
    }

    static class SuperNonNull<T extends @NonNull Object> {
        class Inner {}
    }

    static class SubNonNull<A extends @NonNull Object, B extends @Nullable Object>
            extends SuperNonNull<A> {}

    <N extends @Nullable Integer> void validForSuper(SubNonNull<String, N>.Inner i) {
        app(i, x -> x);
    }
}
