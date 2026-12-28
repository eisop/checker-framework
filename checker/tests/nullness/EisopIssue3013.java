// A postcondition about an argument does not hold for the expression of the argument if the invoked
// method changes its value.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3013 {
    static void size(Map<Integer, Integer> m, Map<Boolean, Integer> b, Map<String, Integer> s) {
        m.put(m.size(), 1);
        // :: error: (dereference.of.nullable)
        m.get(m.size()).toString();
        b.put(b.isEmpty(), 1);
        // :: error: (dereference.of.nullable)
        b.get(b.isEmpty()).toString();
        s.put(String.valueOf(s.size()), 1);
        // :: error: (dereference.of.nullable)
        s.get(String.valueOf(s.size())).toString();
    }

    static void sizeInVariable(Map<Integer, Integer> m) {
        int size = m.size();
        m.put(size, 1);
        m.get(size).toString();
    }

    static void sizeAsValue(Map<Integer, Integer> m, int i) {
        m.put(i, m.size());
        m.get(i).toString();
    }

    @EnsuresKeyFor(value = "#2", map = "#1")
    static void put(Map<Integer, Integer> m, Integer k) {
        m.put(k, 1);
    }

    static void staticMethod(Map<Integer, Integer> m, Map<Integer, Integer> other) {
        put(m, m.size());
        // :: error: (dereference.of.nullable)
        m.get(m.size()).toString();
    }

    // The value of the argument does not depend on the map.

    String name = "";

    @Pure
    String getName() {
        return name;
    }

    void getter(Map<String, Integer> m, EisopIssue3013 other) {
        m.put(getName(), 1);
        m.get(getName()).toString();
        m.put(other.getName(), 1);
        m.get(other.getName()).toString();
        m.put(name, 1);
        m.get(name).toString();
    }

    static void containsKey(Map<Integer, Integer> m) {
        // `containsKey` does not change the map.
        if (m.containsKey(m.size())) {
            m.get(m.size()).toString();
        }
    }

    // The map is not a variable.

    final Map<Integer, Integer> map;

    EisopIssue3013(Map<Integer, Integer> map) {
        this.map = map;
    }

    @Pure
    Map<Integer, Integer> getMap() {
        return map;
    }

    void mapGetter() {
        getMap().put(getMap().size(), 1);
        // :: error: (dereference.of.nullable)
        getMap().get(getMap().size()).toString();
    }

    @EnsuresKeyFor(value = "#1", map = "map")
    void add(Integer k) {
        map.put(k, 1);
    }

    void mapField() {
        add(map.size());
        // :: error: (dereference.of.nullable)
        map.get(map.size()).toString();
    }

    static class MyMap extends HashMap<Integer, Integer> {
        void self() {
            put(size(), 1);
            // :: error: (dereference.of.nullable)
            get(size()).toString();
        }

        void viaSuper() {
            this.put(super.size(), 1);
            // :: error: (dereference.of.nullable)
            get(super.size()).toString();
            super.put(size(), 1);
            // :: error: (dereference.of.nullable)
            get(size()).toString();
        }
    }

    static class Named {
        @Pure
        String name() {
            return "";
        }
    }

    static class Outer extends HashMap<String, Integer> {
        // The `super` of the inner class is not the map.
        class Inner extends Named {
            void inner() {
                put(super.name(), 1);
                get(super.name()).toString();
                put(name(), 1);
                get(name()).toString();
            }
        }
    }

    // The postcondition of `check` does not mention the other argument, so `check` is assumed not
    // to change the value.

    @EnsuresNonNull("#1")
    static void check(@Nullable Object o, Object message) {
        if (o == null) {
            throw new Error(message.toString());
        }
    }

    static void checkCall(Map<String, Integer> m, String k) {
        check(m.get(k), "missing " + k + " in " + m);
        m.get(k).toString();
        check(m.get(k), m);
        m.get(k).toString();
    }
}
