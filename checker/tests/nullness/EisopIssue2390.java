// Nested Collectors with lambdas: the type arguments of an inner collector are inferred from the
// lambdas, not resolved to Object before the lambdas are reduced.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class EisopIssue2390 {
    static <E> E first(Collection<E> c) {
        throw new Error();
    }

    static @Nullable String orNull(String s) {
        return null;
    }

    interface Arg<T> {
        T get();

        List<T> list();
    }

    void sameKey(Stream<String> s) {
        String k =
                first(
                        s.collect(Collectors.groupingBy(e -> e, Collectors.groupingBy(it -> it)))
                                .keySet());
        k.length();
    }

    void target(Stream<String> s) {
        Map<String, Map<String, List<String>>> m =
                s.collect(Collectors.groupingBy(e -> e, Collectors.groupingBy(it -> it)));
    }

    void nullableKey(Stream<String> s) {
        @Nullable String k =
                first(
                        s.collect(Collectors.groupingBy(e -> orNull(e), Collectors.toList()))
                                .keySet());
        // :: error: (dereference.of.nullable)
        k.length();
        Map<String, Map<@Nullable String, List<String>>> m =
                s.collect(Collectors.groupingBy(e -> e, Collectors.groupingBy(it -> orNull(it))));
        for (@Nullable String inner : first(m.values()).keySet()) {
            // :: error: (dereference.of.nullable)
            inner.length();
        }
    }

    void mapping(Stream<Arg<String>> args) {
        Map<List<String>, List<String>> m =
                args.collect(
                        Collectors.groupingBy(
                                a -> a.list(),
                                Collectors.mapping(a -> a.get(), Collectors.toList())));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    void rawMethodReferences(Stream<Arg> args) {
        args.collect(
                Collectors.groupingBy(
                        Arg::list, Collectors.mapping(Arg::get, Collectors.toList())));
    }
}
