// A lambda body that returns an invocation whose return type has a wildcard type argument, where
// the capture of that wildcard is a lower bound of a type argument of the enclosing invocation.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2777 {
    interface Coll<T, A, R> {}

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
}
