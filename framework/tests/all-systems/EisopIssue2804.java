// The implicitly typed lambda parameter x has the type Sub<Integer, String>.Inner, whose enclosing
// type is the superclass Super<String> of Sub.

import java.util.function.Function;

public class EisopIssue2804 {
    static class Super<T> {
        class Inner {
            T t() {
                throw new Error();
            }
        }
    }

    static class Sub<A, B> extends Super<B> {}

    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    void implicitlyTyped(Sub<Integer, String>.Inner i) {
        app(i, x -> x.t());
    }

    void explicitlyTyped(Sub<Integer, String>.Inner i) {
        app(i, (Sub<Integer, String>.Inner x) -> x.t());
    }

    void var(Sub<Integer, String>.Inner i) {
        Super<String>.Inner s = i;
    }
}
