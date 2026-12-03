// Test case for EISOP issue #2390:
// https://github.com/eisop/checker-framework/issues/2390

import java.util.Collection;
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

    // Returns an element of c; it avoids Iterator.next, which some checkers restrict.
    static <E> E first(Collection<E> c) {
        throw new Error();
    }

    // The invocations of collect are receivers, so they have no target type, and the type of the
    // key of the map is only known from the lambdas.

    static StringBuilder nested(Str<String> s) {
        return first(s.collect(gb(e -> new StringBuilder(e), gb(it -> it))).keySet());
    }

    static String nestedInner(Str<String> s) {
        return first(
                first(s.collect(gb(e -> new StringBuilder(e), gb(it -> it))).values()).keySet());
    }

    static Integer nestedTwice(Str<String> s) {
        return first(
                first(
                                first(
                                                s.collect(
                                                                gb(
                                                                        e -> new StringBuilder(e),
                                                                        gb(
                                                                                e -> e,
                                                                                gb(it ->
                                                                                        it
                                                                                                .length()))))
                                                        .values())
                                        .values())
                        .keySet());
    }

    static StringBuilder collectors(Stream<String> s) {
        return first(
                s.collect(
                                Collectors.groupingBy(
                                        e -> new StringBuilder(e), Collectors.groupingBy(it -> it)))
                        .keySet());
    }

    static String collectorsSameKey(Stream<String> s) {
        return first(
                s.collect(Collectors.groupingBy(e -> e, Collectors.groupingBy(it -> it))).keySet());
    }

    // A type parameter with an F-bound and a target type.
    static <T extends Comparable<T>> Coll<T, ?, List<T>> fBounded() {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static Object fBoundedTarget() {
        Object o = fBounded();
        return id(fBounded());
    }
}
