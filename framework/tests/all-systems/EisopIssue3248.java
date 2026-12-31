// Test case for https://github.com/eisop/checker-framework/issues/3248 :
// the type of an argument is a type variable whose bound has a wildcard as type argument.

public class EisopIssue3248 {
    interface Bar<T> {
        Bar<T> self();

        T get();
    }

    interface Baz<T> {
        T get();
    }

    static <U> Bar<U> qux(Baz<? extends Bar<? extends U>> fn) {
        throw new AssertionError();
    }

    <T> Bar<T> test(Baz<? extends Bar<? extends T>> fn) {
        return qux(fn::get).self();
    }

    <T> Bar<T> lambda(Baz<? extends Bar<? extends T>> fn) {
        return qux(() -> fn.get()).self();
    }

    <T> Bar<T> direct(Baz<? extends Bar<? extends T>> fn) {
        return qux(fn).self();
    }

    static <U> Bar<U> bar(Bar<? extends U> bar) {
        throw new AssertionError();
    }

    <T, B extends Bar<? extends T>> Bar<T> typeVariable(B b) {
        return bar(b).self();
    }

    <T, B extends Object & Bar<? extends T>> Bar<T> intersectionBound(B b) {
        return bar(b).self();
    }

    // The type of the argument is a captured type variable, whose bound is captured.
    <T> T capturedTypeVariable(Baz<? extends Bar<? extends T>> fn) {
        return bar(fn.get()).self().get();
    }
}
