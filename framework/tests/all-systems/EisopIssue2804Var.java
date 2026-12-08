// @below-java11-jdk-skip-test

// A lambda parameter declared with var has the type Sub<Integer, String>.Inner, while the type
// tree that javac writes for it names the superclass that declares Inner: Super<String>.Inner.

import java.util.function.Function;

public class EisopIssue2804Var {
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

    void varParameter(Sub<Integer, String>.Inner i) {
        app(i, (var x) -> x.t());
    }
}
