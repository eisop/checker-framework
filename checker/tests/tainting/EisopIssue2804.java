// The type tree that javac writes for the implicitly typed lambda parameter x names
// Super<...>.Inner
// without annotations; the type arguments of Super are validated with those of x's type.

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
