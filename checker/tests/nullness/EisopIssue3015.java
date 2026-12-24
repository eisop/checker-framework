// The `@KeyFor` annotation of the key type of the receiver of `keySet` is merged into the element
// type of the result. The receiver can be a type variable bounded by a map, or a subclass of a map
// with other type parameters, and the result can be a subclass of a set with other type parameters.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.UnknownKeyFor;

import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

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

    // `@KeyFor` is propagated to a new object also if the types are more than one step apart.
    void distantSupertypes() {
        Collection<@KeyFor("this.other") String> c = new ArrayList<String>();
    }

    static class MutableSet<@KeyForBottom E> extends HashSet<E> {}

    abstract static class MutableSetMap<@KeyForBottom K, V> extends HashMap<K, V> {
        @Override
        public abstract MutableSet<@KeyFor("this") K> keySet();
    }

    // The type of a variable is adapted to `keySet` only for a direct supertype.  Otherwise,
    // `c.add("not a key")` would be allowed in more cases.
    void variables(MutableSetMap<String, Integer> m) {
        Set<String> s = other.keySet();
        Collection<String> c1 = other.keySet();
        // :: error: (assignment.type.incompatible)
        Collection<String> c2 = m.keySet();
        // :: error: (assignment.type.incompatible)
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

// A class can pass its type parameter to its supertype with another `@KeyFor` annotation. Then the
// annotation of the type argument says nothing about the keys of the map or the elements of the
// set.
class EisopIssue3015Qualifiers {
    static final Map<String, Integer> real = new HashMap<>();
    static final Map<String, Integer> fake = new HashMap<>();

    // The keys are keys of `real`, whatever the type argument is.
    static class RealMap<V, @KeyForBottom K>
            extends HashMap<@KeyFor("EisopIssue3015Qualifiers.real") K, V> {}

    static class RealSubMap<@KeyForBottom K, V> extends RealMap<V, K> {}

    interface RealInterface<V, @KeyForBottom K>
            extends Map<@KeyFor("EisopIssue3015Qualifiers.real") K, V> {}

    abstract static class RealImpl<V, @KeyForBottom K> implements RealInterface<V, K> {}

    void overridden(RealMap<Integer, @KeyFor("EisopIssue3015Qualifiers.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void overriddenInSuperclass(
            RealSubMap<@KeyFor("EisopIssue3015Qualifiers.fake") String, Integer> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void overriddenInInterface(
            RealImpl<Integer, @KeyFor("EisopIssue3015Qualifiers.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    // The same hierarchy as RealSubMap, without a `@KeyFor` annotation.
    static class PlainMap<V, @KeyForBottom K> extends HashMap<K, V> {}

    static class PlainSubMap<@KeyForBottom K, V> extends PlainMap<V, K> {}

    void forwarded(PlainSubMap<@KeyFor("EisopIssue3015Qualifiers.fake") String, Integer> m) {
        for (String k : m.keySet()) {
            fake.get(k).toString();
        }
    }

    // An annotation in another hierarchy does not matter.
    static class NonNullMap<V, @KeyForBottom K> extends HashMap<@NonNull K, V> {}

    void otherHierarchy(NonNullMap<Integer, @KeyFor("EisopIssue3015Qualifiers.fake") String> m) {
        for (String k : m.keySet()) {
            fake.get(k).toString();
        }
    }

    // The elements are keys of `real`, but the tag need not be one.
    static class RealSet<@KeyForBottom E>
            extends HashSet<@KeyFor("EisopIssue3015Qualifiers.real") E> {
        E tag;

        RealSet(E tag) {
            this.tag = tag;
        }
    }

    abstract static class RealSetMap<@KeyForBottom K, V> extends HashMap<K, V> {
        @Override
        // :: error: (override.return.invalid)
        public abstract RealSet<@UnknownKeyFor K> keySet();
    }

    void overriddenResult(RealSetMap<@KeyFor("EisopIssue3015Qualifiers.fake") String, Integer> m) {
        // :: error: (dereference.of.nullable)
        fake.get(m.keySet().tag).toString();
    }

    static class RealList<@KeyForBottom E>
            extends ArrayList<@KeyFor("EisopIssue3015Qualifiers.real") E> {
        RealList() {}

        RealList(E notElement) {}
    }

    static class RealSubList<@KeyForBottom E> extends RealList<E> {}

    static class Twice<@KeyForBottom A> extends LinkedHashMap<A, A> {}

    void declarations() {
        // The type argument of RealList is not inferred from the variable.
        List<@KeyFor("EisopIssue3015Qualifiers.real") String> l1 =
                new RealList<String>("not a key");
        List<@KeyFor("EisopIssue3015Qualifiers.real") String> l2 = new RealSubList<String>();
        // :: error: (assignment.type.incompatible)
        List<@KeyFor("EisopIssue3015Qualifiers.fake") String> l3 = new RealSubList<String>();

        Map<
                        @KeyFor("EisopIssue3015Qualifiers.real") String,
                        @KeyFor("EisopIssue3015Qualifiers.real") String>
                t1 = new Twice<String>();
        Map<
                        @KeyFor("EisopIssue3015Qualifiers.real") String,
                        @KeyFor("EisopIssue3015Qualifiers.fake") String>
                t2 =
                        // :: error: (assignment.type.incompatible)
                        new Twice<String>();
    }

    // Throws a NullPointerException in `overridden`.
    public static void main(String[] args) {
        RealMap<Integer, @KeyFor("EisopIssue3015Qualifiers.fake") String> m = new RealMap<>();
        real.put("k", 1);
        for (String k : real.keySet()) {
            m.put(k, 1);
        }
        new EisopIssue3015Qualifiers().overridden(m);
    }
}

// A class can inherit Map or Set along several paths that annotate the type argument differently.
// The `@KeyFor` annotation of the type argument is used only if all paths keep it.
class EisopIssue3015Paths {
    static final Map<String, Integer> real = new HashMap<>();
    static final Map<String, Integer> fake = new HashMap<>();

    interface Real<@KeyForBottom K, V> extends Map<@KeyFor("EisopIssue3015Paths.real") K, V> {}

    interface RealSub<V, @KeyForBottom K> extends Real<K, V> {}

    interface Plain<@KeyForBottom K, V> extends Map<K, V> {}

    interface PlainSub<V, @KeyForBottom K> extends Plain<K, V> {}

    interface NonNullKeys<@KeyForBottom K, V> extends Map<@NonNull K, V> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class Conflict<V, @KeyForBottom K> extends HashMap<K, V> implements Real<K, V> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class ConflictSub<V, @KeyForBottom K> extends Conflict<V, K> implements Map<K, V> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class ConflictIntermediate<V, @KeyForBottom K> extends HashMap<K, V>
            implements RealSub<V, K> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    abstract static class RealFirst<V, @KeyForBottom K> implements Real<K, V>, Plain<K, V> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    abstract static class RealLast<V, @KeyForBottom K> implements Plain<K, V>, Real<K, V> {}

    static class Agree<V, @KeyForBottom K> extends HashMap<K, V>
            implements Plain<K, V>, PlainSub<V, K>, Map<K, V> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class OtherHierarchy<V, @KeyForBottom K> extends HashMap<K, V>
            implements NonNullKeys<K, V> {}

    void conflict(Conflict<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void conflictSub(ConflictSub<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void conflictIntermediate(
            ConflictIntermediate<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void realFirst(RealFirst<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void realLast(RealLast<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            // :: error: (dereference.of.nullable)
            fake.get(k).toString();
        }
    }

    void agree(Agree<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            fake.get(k).toString();
        }
    }

    void otherHierarchy(OtherHierarchy<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        for (String k : m.keySet()) {
            fake.get(k).toString();
        }
    }

    // These classes inherit Map along several paths.
    void jdk(
            LinkedHashMap<@KeyFor("EisopIssue3015Paths.fake") String, Integer> linked,
            TreeMap<@KeyFor("EisopIssue3015Paths.fake") String, Integer> tree,
            ConcurrentHashMap<@KeyFor("EisopIssue3015Paths.fake") String, Integer> concurrent) {
        for (String k : linked.keySet()) {
            fake.get(k).toString();
        }
        for (String k : tree.keySet()) {
            fake.get(k).toString();
        }
        for (String k : concurrent.keySet()) {
            fake.get(k).toString();
        }
    }

    interface RealElements<@KeyForBottom E> extends Set<@KeyFor("EisopIssue3015Paths.real") E> {}

    // The tag need not be an element.
    // :: error: (declaration.inconsistent.supertype.arguments)
    static class ConflictSet<@KeyForBottom E> extends HashSet<E> implements RealElements<E> {
        E tag;

        ConflictSet(E tag) {
            this.tag = tag;
        }
    }

    abstract static class ConflictSetMap<V, @KeyForBottom K> extends HashMap<K, V> {
        @Override
        // :: error: (override.return.invalid)
        public abstract ConflictSet<@UnknownKeyFor K> keySet();
    }

    void result(ConflictSetMap<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m) {
        // :: error: (dereference.of.nullable)
        fake.get(m.keySet().tag).toString();
    }

    void newObjects() {
        Map<@KeyFor("EisopIssue3015Paths.fake") String, Integer> m1 = new Agree<Integer, String>();
        Map<@KeyFor("EisopIssue3015Paths.fake") String, Integer> m2 =
                // :: error: (assignment.type.incompatible)
                new Conflict<Integer, String>();
        Collection<@KeyFor("EisopIssue3015Paths.fake") String> c =
                // :: error: (assignment.type.incompatible)
                new ConflictSet<String>("tag");
    }

    // Throws a NullPointerException in `conflict`.
    public static void main(String[] args) {
        Conflict<Integer, @KeyFor("EisopIssue3015Paths.fake") String> m = new Conflict<>();
        real.put("k", 1);
        Real<@KeyFor("EisopIssue3015Paths.fake") String, Integer> alias = m;
        for (String k : real.keySet()) {
            alias.put(k, 1);
        }
        new EisopIssue3015Paths().conflict(m);
    }
}
