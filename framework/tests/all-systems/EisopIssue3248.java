// Test case for https://github.com/eisop/checker-framework/issues/3248 :
// the type of an argument is a type variable whose bound has a wildcard as type argument.

import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.util.stream.Stream;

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

    static <U, S extends Bar<? extends U>> Bar<U> inferredBound(Baz<S> fn) {
        throw new AssertionError();
    }

    <T> Bar<T> methodReferenceToInferredBound(Baz<? extends Bar<? extends T>> fn) {
        return inferredBound(fn::get).self();
    }

    <T> Bar<T> lambdaToInferredBound(Baz<? extends Bar<? extends T>> fn) {
        return inferredBound(() -> fn.get()).self();
    }

    interface NumberBar<T extends Number> {}

    static <U extends Number> Bar<U> numberBar(NumberBar<? extends U> bar) {
        throw new AssertionError();
    }

    // The upper bound of the wildcard is the bound of the type parameter of NumberBar.
    <B extends NumberBar<?>> Bar<Number> unboundedWildcard(B b) {
        return numberBar(b).self();
    }

    <B extends NumberBar<? super Integer>> Bar<Number> superWildcard(B b) {
        return numberBar(b).self();
    }

    // The type parameter of the raw type Enum is inferred from the bound of the type variable.
    <B extends Enum<?>> Stream<String> rawTypeOfMethodReference(
            Stream<B> declared, Stream<? extends Enum<?>> captured) {
        declared.map(Enum::name);
        return captured.map(Enum::name);
    }

    <T extends Enum<?>> Stream<String> boundedTypeArgument(Stream<Enum<? extends T>> s) {
        return s.map(Enum::name);
    }

    Stream<String> intersectionTypeArgument() {
        return Stream.of(StandardOpenOption.CREATE, LinkOption.NOFOLLOW_LINKS).map(Enum::name);
    }

    static <U extends Number> void nested(Baz<? extends NumberBar<? extends U>> fn) {}

    void nestedUnboundedWildcard(Baz<? extends NumberBar<?>> fn) {
        nested(fn);
    }
}
