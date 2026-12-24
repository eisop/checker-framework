// A lower bound that is @UnknownKeyFor, the default, is not compared with a type argument in the
// KeyFor hierarchy: neither a captured wildcard of a JDK type nor a @KeyFor type argument is an
// error. A lower bound that is written as @KeyFor is still checked, and type argument inference
// still uses the lower bound.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.checker.nullness.qual.UnknownKeyFor;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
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

    static class GenericConstructor {
        <V> GenericConstructor(V v) {}
    }

    void explicitSites(@KeyFor("EisopIssue2800.sm") String k) {
        new <@KeyFor("EisopIssue2800.sm") String>GenericConstructor(k);
        Consumer<@KeyFor("EisopIssue2800.sm") String> c =
                EisopIssue2800::<@KeyFor("EisopIssue2800.sm") String>id;
    }

    // Type argument inference uses the lower bound.
    void inferred(List<@KeyFor("EisopIssue2800.sm") String> ks) {
        // :: error: (type.arguments.not.inferred)
        one(ks);
        EisopIssue2800.<@KeyFor("EisopIssue2800.sm") String>one(ks);
        // :: error: (type.arguments.not.inferred)
        Graph<@KeyFor("EisopIssue2800.sm") String> g2 = new Graph<>();
    }

    // A lower bound that is written as @KeyFor is checked.
    static Map<String, Integer> sn = new HashMap<>();

    static class KeysOfSm<@KeyFor("EisopIssue2800.sm") T> {
        T widen(@KeyFor("EisopIssue2800.sm") T t) {
            return t;
        }
    }

    void writtenLowerBound(@KeyFor("EisopIssue2800.sm") String k) {
        // :: error: (type.argument.type.incompatible)
        new KeysOfSm<@KeyFor({"EisopIssue2800.sm", "EisopIssue2800.sn"}) String>().widen(k);
        new KeysOfSm<@KeyFor("EisopIssue2800.sm") String>().widen(k);
    }

    // A use of a type variable that is written as @UnknownKeyFor is the type argument at a call,
    // and
    // a downcast to a type variable is unsafe, so neither converts any value to the type argument.
    static class Weaken<T> {
        T weaken(@UnknownKeyFor T t) {
            return t;
        }

        @SuppressWarnings("unchecked")
        T cast(Object o) {
            // :: warning: (cast.unsafe)
            return (T) o;
        }

        T upcast(T t) {
            return (T) t;
        }
    }

    void unknownKeyForUse(@KeyFor("EisopIssue2800.sm") String key) {
        Weaken<@KeyFor("EisopIssue2800.sm") String> w =
                new Weaken<@KeyFor("EisopIssue2800.sm") String>();
        @KeyFor("EisopIssue2800.sm") String k = w.weaken(key);
        // :: error: (argument.type.incompatible)
        k = w.weaken("not a key");
    }

    // A use that is written as @UnknownKeyFor of a type variable whose lower bound is
    // @KeyForBottom keeps its qualifier: a value of that type need not be a value of the type
    // argument.
    static class Forget<@KeyForBottom K> {
        @UnknownKeyFor K forget(@KeyFor("EisopIssue2800.sn") K k) {
            return k;
        }

        List<@UnknownKeyFor K> forgetAll(@KeyFor("EisopIssue2800.sn") K k) {
            List<@UnknownKeyFor K> l = new ArrayList<@UnknownKeyFor K>();
            l.add(k);
            return l;
        }
    }

    void unknownKeyForUseOfKeyForBottom(@KeyFor("EisopIssue2800.sn") String key) {
        Forget<@KeyFor("EisopIssue2800.sm") String> f =
                new Forget<@KeyFor("EisopIssue2800.sm") String>();
        // :: error: (assignment.type.incompatible)
        @KeyFor("EisopIssue2800.sm") String k = f.forget(key);
        // :: error: (assignment.type.incompatible)
        List<@KeyFor("EisopIssue2800.sm") String> l = f.forgetAll(key);
    }

    // A method can override a generic JDK method, whose type parameter has a @KeyForBottom lower
    // bound, with the default @UnknownKeyFor lower bound.
    static class Strings extends AbstractList<String> {
        @Override
        public String get(int i) {
            return "";
        }

        @Override
        public int size() {
            return 0;
        }

        @Override
        public <T> @Nullable T[] toArray(@PolyNull T[] a) {
            return a;
        }
    }

    // The upper bound is still checked.
    static Map<String, Integer> sm = new HashMap<>();

    static class OnlyKeys<@KeyForBottom K extends @KeyFor("EisopIssue2800.sm") Object> {}

    @SuppressWarnings("initialization.field.uninitialized")
    // :: error: (type.argument.type.incompatible)
    OnlyKeys<String> notKeys;

    // The Nullness Checker, not the KeyFor Checker, prevents storing null where the type argument
    // is non-null.
    static <U> void addNull(List<U> l) {
        // :: error: (argument.type.incompatible)
        l.add(null);
    }
}
