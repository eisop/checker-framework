// Test case for EISOP issue #2390:
// https://github.com/eisop/checker-framework/issues/2390

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class EisopIssue2390 {

    interface Coll<T, A, R> {}

    interface Str<T> {
        <R, A> R collect(Coll<? super T, A, R> c);
    }

    static <T, K> Coll<T, ?, Map<K, List<T>>> gb(Function<? super T, ? extends K> f) {
        throw new Error();
    }

    static <T, K, A, D> Coll<T, ?, Map<K, D>> gb(
            Function<? super T, ? extends K> f, Coll<? super T, A, D> d) {
        throw new Error();
    }

    // The invocations of collect have no target type, so the type of the key of the map is only
    // known from the lambdas.

    static StringBuilder nested(Str<String> s) {
        return s.collect(gb(e -> new StringBuilder(e), gb(it -> it))).keySet().iterator().next();
    }

    static String nestedInner(Str<String> s) {
        Map<String, List<String>> inner =
                s.collect(gb(e -> new StringBuilder(e), gb(it -> it))).values().iterator().next();
        return inner.keySet().iterator().next();
    }

    static Integer nestedTwice(Str<String> s) {
        return s.collect(gb(e -> new StringBuilder(e), gb(e -> e, gb(it -> it.length()))))
                .values()
                .iterator()
                .next()
                .values()
                .iterator()
                .next()
                .keySet()
                .iterator()
                .next();
    }

    static StringBuilder collectors(Stream<String> s) {
        return s.collect(
                        Collectors.groupingBy(
                                e -> new StringBuilder(e), Collectors.groupingBy(it -> it)))
                .keySet()
                .iterator()
                .next();
    }

    static String collectorsSameKey(Stream<String> s) {
        return s.collect(Collectors.groupingBy(e -> e, Collectors.groupingBy(it -> it)))
                .keySet()
                .iterator()
                .next();
    }
}
