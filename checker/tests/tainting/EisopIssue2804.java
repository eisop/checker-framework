// javac writes the type tree of the implicitly typed lambda parameter x as Super<...>.Inner,
// without annotations. The type arguments of Super are validated as those of x's type viewed as
// Super, so a valid one is not reported.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;

public class EisopIssue2804 {
    static class Super<T extends @Untainted Object> {
        class Inner {}
    }

    static class Sub<A, B extends @Untainted Object> extends Super<B> {}

    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    <S extends @Untainted String> void implicitlyTyped(Sub<Integer, S>.Inner i) {
        app(i, x -> x);
    }

    void direct(Super<@Untainted String>.Inner i) {
        app(i, x -> x);
    }
}
