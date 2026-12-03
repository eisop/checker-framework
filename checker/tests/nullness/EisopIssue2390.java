// Nested Collectors with lambdas: the type arguments of an inner collector are inferred from the
// lambdas, not resolved to Object before the lambdas are reduced.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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

    static class P {
        String name() {
            return "";
        }

        int age() {
            return 0;
        }

        @Nullable String nick() {
            return null;
        }
    }

    void reducing(Stream<Optional<P>> so) {
        so.collect(
                        Collectors.groupingBy(
                                x -> x.map(p -> p.name()).orElse("a"),
                                Collectors.reducing(0, x -> 1, Integer::sum)))
                .forEach((k, v) -> k.length());
    }

    void collectingAndThen(Stream<P> s) {
        s.collect(
                        Collectors.collectingAndThen(
                                Collectors.mapping(p -> p.name(), Collectors.toList()),
                                l -> l.get(0)))
                .length();
    }

    void partitioningBy(Stream<P> s) {
        Map<Boolean, java.util.Set<String>> m =
                s.collect(
                        Collectors.partitioningBy(
                                p -> p.age() > 3,
                                Collectors.mapping(p -> p.name(), Collectors.toSet())));
        first(first(m.values())).length();
    }

    void mapSupplier(Stream<P> s) {
        for (@Nullable String k :
                s.collect(Collectors.groupingBy(p -> p.nick(), TreeMap::new, Collectors.counting()))
                        .keySet()) {
            // :: error: (dereference.of.nullable)
            k.length();
        }
    }
}
