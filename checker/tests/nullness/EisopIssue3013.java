// A postcondition about an argument does not hold for the expression of the argument if the invoked
// method changes its value.  A method that is not side-effect-free is assumed to change the value
// of every method call.
// Test case for https://github.com/eisop/checker-framework/issues/3013 and
// https://github.com/eisop/checker-framework/issues/3205 .

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class EisopIssue3013 {
    final Map<Object, String> map = new HashMap<>();

    // The result is an Integer, because a key that is boxed for the call is never a known key.
    @Pure
    static Integer sizeOf(Map<?, ?> m) {
        return m.size();
    }

    void dependsOnMap(Map<Object, String> m) {
        m.put(sizeOf(m), "");
        // :: error: (dereference.of.nullable)
        m.get(sizeOf(m)).toString();
        // Workaround: a local variable.
        Integer size = sizeOf(m);
        m.put(size, "");
        m.get(size).toString();
        // `containsKey` is side-effect-free.
        if (m.containsKey(sizeOf(m))) {
            m.get(sizeOf(m)).toString();
        }
    }

    // The expression of the argument does not show that it depends on the map.

    @Pure
    Integer count() {
        return map.size();
    }

    @Pure
    static Integer sizeOf(Collection<?> c) {
        return c.size();
    }

    void hiddenDependence() {
        map.put(count(), "");
        // :: error: (dereference.of.nullable)
        map.get(count()).toString();
        Collection<String> values = map.values();
        map.put(sizeOf(values), "");
        // :: error: (dereference.of.nullable)
        map.get(sizeOf(values)).toString();
    }

    // `register` changes a static field, which is neither its receiver nor an argument.

    static final Map<Object, String> REGISTRY = new HashMap<>();

    @EnsuresKeyFor(value = "#1", map = "REGISTRY")
    static void register(Object k) {
        REGISTRY.put(k, "");
    }

    static void staticField(String k) {
        register(sizeOf(REGISTRY));
        // :: error: (dereference.of.nullable)
        REGISTRY.get(sizeOf(REGISTRY)).toString();
        register(k);
        REGISTRY.get(k).toString();
    }

    // The checker does not know that `put` does not change what a getter returns.

    @Pure
    Map<Object, String> getMap() {
        return map;
    }

    void receiver(String k) {
        getMap().put(k, "");
        // :: error: (dereference.of.nullable)
        getMap().get(k).toString();
    }

    // The purity of the invoked method.

    @EnsuresNonNull("#1")
    static void check(@Nullable Object o, @Nullable Object message) {
        if (o == null) {
            throw new Error();
        }
    }

    @SideEffectFree
    @EnsuresNonNull("#1")
    static void checkWithoutSideEffects(@Nullable Object o) {
        if (o == null) {
            throw new Error();
        }
    }

    void purity(@Nullable Object o, Object k) {
        check(map.get(k), "");
        // :: error: (dereference.of.nullable)
        map.get(k).toString();
        checkWithoutSideEffects(map.get(k));
        map.get(k).toString();
        // The postcondition does not mention the argument that contains a call.
        check(o, map.get(k));
        o.toString();
    }

    // No method can change the value of these calls.

    enum Color {
        RED
    }

    void constantResult(Object o, Color c, Map.Entry<Object, String> entry) {
        map.put(o.getClass(), "");
        map.get(o.getClass()).toString();
        map.put(c.name(), "");
        map.get(c.name()).toString();
        map.put(c.getDeclaringClass(), "");
        map.get(c.getDeclaringClass()).toString();
        map.put(entry.getKey(), "");
        // :: error: (dereference.of.nullable)
        map.get(entry.getKey()).toString();
    }

    @EnsuresNonNull("#1[#2]")
    static void ensureElement(@Nullable Object[] a, int i) {
        a[i] = "";
    }

    static void ordinal(@Nullable Object[] a, Color c) {
        ensureElement(a, c.ordinal());
        a[c.ordinal()].toString();
    }

    // A later argument changes the receiver of such a call.
    void changedReceiver(Object o, Object p, Color c, Color d) {
        map.put(o.getClass(), "" + (o = p));
        // :: error: (dereference.of.nullable)
        map.get(o.getClass()).toString();
        map.put(c.name(), "" + (c = d));
        // :: error: (dereference.of.nullable)
        map.get(c.name()).toString();
    }
}
