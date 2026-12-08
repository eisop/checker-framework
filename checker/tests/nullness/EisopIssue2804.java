// The implicitly typed lambda parameter x has the type Sub<Integer, S>.Inner, whose enclosing type
// is the superclass Super<S> of Sub, so x.t() has the type S.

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
}
