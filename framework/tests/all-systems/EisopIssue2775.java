// A lambda body that returns an invocation whose return type has a bounded wildcard type argument,
// where the capture of that wildcard is an upper bound of a type argument of the enclosing
// invocation.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2775 {
    interface Coll<T, A, R> {}

    interface Box<T> {
        T get();
    }

    interface Str<T> {
        <R> Str<R> mapCollSuper(Function<? super T, Coll<Object, ? super R, List<Object>>> f);
    }

    static <T> Coll<T, ? extends Number, List<T>> toListExtends() {
        throw new Error();
    }

    static <T, N extends Number> Coll<T, ? extends N, List<T>> toListExtendsTypeVariable() {
        throw new Error();
    }

    static <V extends Comparable<V>> V comparable(Box<V> b) {
        throw new Error();
    }

    static <T extends Comparable<T>> Box<? extends T> boxOf(T t) {
        throw new Error();
    }

    // The wildcard bound of the capture mentions a type parameter whose inference variable is not
    // resolved together with the capture variable.
    String recursiveBound() {
        return comparable(boxOf("x")).toString();
    }

    Object upperBounded(Str<String> s) {
        return s.mapCollSuper(x -> toListExtends());
    }

    Object block(Str<String> s) {
        return s.mapCollSuper(x -> {
            return toListExtends();
        });
    }

    Object typeVariableBound(Str<String> s) {
        return s.mapCollSuper(x -> toListExtendsTypeVariable());
    }
}
