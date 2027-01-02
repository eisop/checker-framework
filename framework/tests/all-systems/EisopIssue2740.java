// A captured wildcard type argument of the return type of a generic method keeps the bound of the
// wildcard when the invocation is an argument of another generic method.

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2740 {
    interface Coll<T, A, R> {}

    interface Str<T> {
        <R, A> A collectA(Coll<? super T, A, R> c);
    }

    static <T> Coll<T, ? extends List<T>, List<T>> toListB() {
        throw new Error();
    }

    static <K, V> Map.Entry<K, ? extends V> entryF(Supplier<K> k, Function<K, V> v) {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    Object upper(Str<String> s) {
        return s.collectA(toListB()).get(0);
    }

    int entry() {
        return id(entryF(() -> "a", k -> k.length())).getValue().intValue();
    }
}
