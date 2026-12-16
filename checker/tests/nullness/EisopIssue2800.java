// The lower bound of a type parameter is not compared with a type argument in the KeyFor
// hierarchy: neither a captured wildcard of a JDK type nor a @KeyFor type argument is an error.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

class EisopIssue2800 {
    interface Str<T> {
        <R> Str<R> mapL(Function<? super T, List<? super R>> f);
    }

    static List<? extends Number> numbers() {
        throw new Error();
    }

    Object fromIssue(Str<String> s) {
        return s.mapL(x -> numbers());
    }

    static <U> void one(List<U> l) {}

    static <U> U first(List<U> l) {
        throw new Error();
    }

    static <U> void id(U u) {}

    void captures(List<?> l, List<? extends Number> n, EnumSet<?> e, List<? extends int[]> a) {
        one(l);
        one(n);
        one(new ArrayList<>(e));
        one(a);
        Object o = first(l);
    }

    static class Graph<N> {
        Map<N, Integer> nodes = new HashMap<>();
    }

    Graph<@KeyFor("g.nodes") String> g = new Graph<@KeyFor("g.nodes") String>();

    void explicit(Map<String, Integer> m, String s) {
        for (String k : m.keySet()) {
            EisopIssue2800.<@KeyFor("m") String>id(k);
        }
        // :: error: (argument.type.incompatible)
        EisopIssue2800.<@KeyFor("m") String>id(s);
    }

    // The upper bound is still checked.
    static Map<String, Integer> sm = new HashMap<>();

    static class OnlyKeys<@KeyForBottom K extends @KeyFor("EisopIssue2800.sm") Object> {}

    @SuppressWarnings("initialization.field.uninitialized")
    // :: error: (type.argument.type.incompatible)
    OnlyKeys<String> notKeys;

    // The Nullness Checker prevents storing null where the type argument is non-null.
    static <U> void addNull(List<U> l) {
        // :: error: (argument.type.incompatible)
        l.add(null);
    }
}
