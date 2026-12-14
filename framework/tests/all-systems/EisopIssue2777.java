// A lambda body that returns an invocation whose return type has a wildcard type argument, where
// the capture of that wildcard is a lower bound of a type argument of the enclosing invocation.

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2777 {
    interface Coll<T, A, R> {}

    interface Box<T> {
        T get();
    }

    interface Str<T> {
        <R> Str<R> mapColl(Function<? super T, Coll<Object, ? extends R, List<Object>>> f);
    }

    static <T> Coll<T, ?, List<T>> toList() {
        throw new Error();
    }

    static <T> Coll<T, ? extends Number, List<T>> toListExtends() {
        throw new Error();
    }

    static <T> Coll<T, ? super Integer, List<T>> toListSuper() {
        throw new Error();
    }

    Object unbounded(Str<String> s) {
        return s.mapColl(x -> toList());
    }

    Object block(Str<String> s) {
        return s.mapColl(x -> {
            return toList();
        });
    }

    Object upperBounded(Str<String> s) {
        return s.mapColl(x -> toListExtends());
    }

    Object lowerBounded(Str<String> s) {
        return s.mapColl(x -> toListSuper());
    }

    static <U> Box<? extends U> boxOfAny() {
        throw new Error();
    }

    static Box<? extends Number> numbers() {
        throw new Error();
    }

    static <T> Function<Supplier<Box<? extends T>>, T> apply(Box<T> b) {
        throw new Error();
    }

    // The capture of the argument of apply is an upper bound of the type argument of boxOfAny.
    int captureUpperBound() {
        return apply(numbers()).apply(() -> boxOfAny()).intValue();
    }

    int captureUpperBoundMethodReference() {
        return apply(numbers()).apply(EisopIssue2777::boxOfAny).intValue();
    }
}
