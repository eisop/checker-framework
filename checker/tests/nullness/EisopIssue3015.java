// The `@KeyFor` annotation of the key type of the receiver of `keySet` is merged into the element
// type of the result. The receiver can be a type variable bounded by a map, or a subclass of a map
// with other type parameters, and the result can be a subclass of a set with other type parameters.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class EisopIssue3015<T> {

    <M extends HashMap<T, Integer>> void typeVariable(M m) {
        Set<T> s = m.keySet();
    }

    final Map<String, Object> other = new HashMap<>();

    <M extends Map<@KeyFor("this.other") String, Integer>> void typeVariableKeyFor(M m) {
        for (String k : m.keySet()) {
            other.get(k).toString();
        }
    }

    static class StrMap<@KeyForBottom V> extends HashMap<String, V> {}

    // The type argument of StrMap is the value type, not the key type.
    void subclass(StrMap<@KeyFor("this.other") String> sm) {
        for (String k : sm.keySet()) {
            // :: error: (dereference.of.nullable)
            other.get(k).toString();
        }
    }

    static class Swapped<@KeyForBottom V, @KeyForBottom K> extends HashMap<K, V> {}

    void swapped(Swapped<Integer, @KeyFor("this.other") String> m) {
        for (String k : m.keySet()) {
            other.get(k).toString();
        }
    }

    <M extends HashMap<@KeyFor("this.other") String, Integer> & Cloneable> void intersection(M m) {
        for (String k : m.keySet()) {
            other.get(k).toString();
        }
    }

    void wildcard(List<? extends Map<@KeyFor("this.other") String, Integer>> l) {
        for (String k : l.get(0).keySet()) {
            other.get(k).toString();
        }
    }

    // `this.other` in the extends clause is a field of OwnOther, not of EisopIssue3015.
    static class OwnOther extends HashMap<@KeyFor("this.other") String, Integer> {
        final Map<String, Object> other = new HashMap<>();
    }

    void extendsClause(OwnOther m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            other.get(k).toString();
        }
    }

    abstract static class TagSet<@KeyForBottom X, @KeyForBottom E> extends AbstractSet<E> {
        abstract X tag();
    }

    abstract static class TagMap<@KeyForBottom K, @KeyForBottom V> extends HashMap<K, V> {
        @Override
        public abstract TagSet<String, @KeyFor("this") K> keySet();
    }

    // The first type argument of TagSet is not the element type.
    void covariantResult(TagMap<@KeyFor("this.other") String, Integer> m) {
        // :: error: (dereference.of.nullable)
        other.get(m.keySet().tag()).toString();
        for (String k : m.keySet()) {
            other.get(k).toString();
        }
    }

    // `@KeyFor` is propagated between types that are more than one step apart in the hierarchy.
    void distantSupertypes() {
        Collection<@KeyFor("this.other") String> c = new ArrayList<String>();
        Iterable<String> i = other.keySet();
    }

    // The type arguments are swapped, and Map is more than one step away.
    void distantSwapped() {
        Map<@KeyFor("this.other") String, Integer> m = new Swapped<Integer, String>();
    }

    // Only the type of the new list is inferred from the variable, not that of its elements.
    void notKeys(List<String> strings) {
        // :: error: (argument.type.incompatible)
        Collection<@KeyFor("this.other") String> c = new ArrayList<String>(strings);
    }

    abstract static class VarMap<@KeyForBottom K, @KeyForBottom V, S extends Set<K>>
            extends HashMap<K, V> {
        @Override
        // :: error: (override.return.invalid)
        public abstract S keySet();
    }

    <S extends Set<String>> void typeVariableResult(VarMap<String, Integer, S> m) {
        Set<String> s = m.keySet();
    }

    class Inner<@KeyForBottom V> extends HashMap<String, V> {}

    void inner(Inner<@KeyFor("this.other") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            other.get(k).toString();
        }
    }

    @SuppressWarnings("rawtypes")
    void raw(HashMap m) {
        for (Object k : m.keySet()) {
            k.toString();
        }
    }
}
