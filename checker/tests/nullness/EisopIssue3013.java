// A postcondition about an argument does not hold for the expression of the argument if the invoked
// method changes its value.  A method that is not side-effect-free can change the value of every
// method call.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3013 {
    // The result is an Integer, because a key that is boxed for the call is never a known key.
    @Pure
    static Integer sizeOf(Map<?, ?> m) {
        return m.size();
    }

    static void size(Map<Integer, Integer> m, Map<Boolean, Integer> b) {
        m.put(m.size(), 1);
        // :: error: (dereference.of.nullable)
        m.get(m.size()).toString();
        m.put(sizeOf(m), 1);
        // :: error: (dereference.of.nullable)
        m.get(sizeOf(m)).toString();
        m.putIfAbsent(sizeOf(m), 1);
        // :: error: (dereference.of.nullable)
        m.get(sizeOf(m)).toString();
        b.put(b.isEmpty(), 1);
        // :: error: (dereference.of.nullable)
        b.get(b.isEmpty()).toString();
    }

    static void sizeInVariable(Map<Integer, Integer> m) {
        Integer size = m.size();
        m.put(size, 1);
        m.get(size).toString();
    }

    static void sizeAsValue(Map<Integer, Integer> m, Integer i) {
        m.put(i, m.size());
        m.get(i).toString();
    }

    static void containsKey(Map<Integer, Integer> m) {
        // `containsKey` is side-effect-free.
        if (m.containsKey(sizeOf(m))) {
            m.get(sizeOf(m)).toString();
        }
    }

    @EnsuresKeyFor(value = "#2", map = "#1")
    static void put(Map<Integer, Integer> m, Integer k) {
        m.put(k, 1);
    }

    static void staticMethod(Map<Integer, Integer> m) {
        put(m, sizeOf(m));
        // :: error: (dereference.of.nullable)
        m.get(sizeOf(m)).toString();
    }

    // The checkers do not know that `put` does not change what a getter returns.

    String name = "";

    @Pure
    String getName() {
        return name;
    }

    void getter(Map<String, Integer> m, EisopIssue3013 other) {
        m.put(getName(), 1);
        // :: error: (dereference.of.nullable)
        m.get(getName()).toString();
        m.put(other.getName(), 1);
        // :: error: (dereference.of.nullable)
        m.get(other.getName()).toString();
        String k = getName();
        m.put(k, 1);
        m.get(k).toString();
        // `put` is assumed not to assign a field that is an argument.
        m.put(name, 1);
        m.get(name).toString();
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

    void mapGetter(Integer k) {
        getMap().put(k, 1);
        // :: error: (dereference.of.nullable)
        getMap().get(k).toString();
        Map<Integer, Integer> m = getMap();
        m.put(k, 1);
        m.get(k).toString();
    }

    @EnsuresKeyFor(value = "#1", map = "map")
    void add(Integer k) {
        map.put(k, 1);
    }

    void mapField(Integer k) {
        add(k);
        map.get(k).toString();
        add(sizeOf(map));
        // :: error: (dereference.of.nullable)
        map.get(sizeOf(map)).toString();
    }

    static class MyMap extends HashMap<Object, Integer> {
        void self(String k) {
            put(k, 1);
            get(k).toString();
            put(sizeOf(this), 1);
            // :: error: (dereference.of.nullable)
            get(sizeOf(this)).toString();
        }
    }

    // Other postconditions.

    @EnsuresNonNull("#1")
    static void check(@Nullable Object o, Object message) {
        if (o == null) {
            throw new Error(message.toString());
        }
    }

    @SideEffectFree
    @EnsuresNonNull("#1")
    static void checkWithoutSideEffects(@Nullable Object o, Object message) {
        if (o == null) {
            throw new Error();
        }
    }

    static void checkCall(Map<String, Integer> m, String k, @Nullable Object o) {
        // The postcondition does not mention the argument that contains a call.
        check(o, String.valueOf(m.get(k)));
        o.toString();
        check(m.get(k), "missing " + k);
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        checkWithoutSideEffects(m.get(k), "missing " + k + " in " + m);
        m.get(k).toString();
    }
}
