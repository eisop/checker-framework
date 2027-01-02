// null is not a key of a map whose key type is non-null, such as HashMap<String, Integer>. A null
// can have a @KeyFor type without being a key, as the result of Deque.poll or a field that is not
// initialized, and HashMap.get returns null for it. So for such a map, the result of get is
// non-null only if the @KeyFor argument is also non-null.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

class MapGetNullKey {
    static final HashMap<String, Integer> hm = new HashMap<>();

    void poll(Deque<@KeyFor("MapGetNullKey.hm") String> dq) {
        // :: error: (dereference.of.nullable)
        hm.get(dq.poll()).intValue();
        @KeyFor("MapGetNullKey.hm") String k = dq.poll();
        if (k != null) {
            hm.get(k).intValue();
        }
        while (!dq.isEmpty()) {
            hm.get(dq.remove()).intValue();
        }
    }

    void mapValue(Map<String, @KeyFor("MapGetNullKey.hm") String> m) {
        // :: error: (dereference.of.nullable)
        hm.get(m.get("x")).intValue();
    }

    void nullableElement(@Nullable @KeyFor("MapGetNullKey.hm") String[] a) {
        // :: error: (dereference.of.nullable)
        hm.get(a[0]).intValue();
    }

    @Nullable @KeyFor("MapGetNullKey.hm") String nullableField;

    @MonotonicNonNull @KeyFor("MapGetNullKey.hm") String monotonicField;

    void fields() {
        // :: error: (dereference.of.nullable)
        hm.get(nullableField).intValue();
        // :: error: (dereference.of.nullable)
        hm.get(monotonicField).intValue();
    }

    void atomicReference() {
        AtomicReference<@Nullable @KeyFor("MapGetNullKey.hm") String> r = new AtomicReference<>();
        // :: error: (dereference.of.nullable)
        hm.get(r.get()).intValue();
    }

    void nonNull(@KeyFor("MapGetNullKey.hm") String k) {
        hm.get(k).intValue();
    }

    <T extends @NonNull Object> void nonNullTypeVariable(HashMap<T, Integer> m, @KeyFor("#1") T k) {
        m.get(k).intValue();
    }

    // null may be a key of a HashMap<T, Integer>, so the @KeyFor type is trusted.
    <T> void nullableTypeVariable(HashMap<T, Integer> m, @KeyFor("#1") T k) {
        m.get(k).intValue();
    }

    void containsKey(@Nullable String k) {
        if (hm.containsKey(k)) {
            k.length();
            hm.get(k).intValue();
        }
        // :: error: (dereference.of.nullable)
        k.length();
    }

    static class StringMap extends HashMap<String, Integer> {}

    static StringMap sm = new StringMap();

    void subclass(Deque<@KeyFor("MapGetNullKey.sm") String> dq, @Nullable String k) {
        // :: error: (dereference.of.nullable)
        sm.get(dq.poll()).intValue();
        if (sm.containsKey(k)) {
            k.length();
        }
    }

    <M extends HashMap<String, Integer>> void typeVariableReceiver(
            M m, Deque<@KeyFor("#1") String> dq) {
        // :: error: (dereference.of.nullable)
        m.get(dq.poll()).intValue();
    }

    static HashMap<@Nullable String, Integer> nullKeys = new HashMap<>();

    void nullKeyContainsKey(@Nullable String k) {
        if (nullKeys.containsKey(k)) {
            nullKeys.get(k).intValue();
            // null may be a key of nullKeys.
            // :: error: (dereference.of.nullable)
            k.length();
        }
    }

    void nullKeyKeySet() {
        for (@Nullable String k : nullKeys.keySet()) {
            nullKeys.get(k).intValue();
        }
    }

    static HashMap<String, @Nullable Integer> nullValues = new HashMap<>();

    void nullValue(String k) {
        if (nullValues.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            nullValues.get(k).intValue();
        }
    }

    static class Generic<T> {
        final HashMap<T, Integer> g = new HashMap<>();

        void containsKey(T k) {
            if (g.containsKey(k)) {
                g.get(k).intValue();
            }
        }

        void notContained(T k) {
            if (!g.containsKey(k)) {
                // :: error: (dereference.of.nullable)
                g.get(k).intValue();
            }
        }

        void put(T k) {
            g.put(k, 1);
            g.get(k).intValue();
        }

        void keySet() {
            for (T k : g.keySet()) {
                g.get(k).intValue();
            }
        }

        void otherKey(T k, T k2) {
            if (g.containsKey(k)) {
                // :: error: (dereference.of.nullable)
                g.get(k2).intValue();
            }
        }
    }

    void mapGet(Map<String, Integer> m, @Nullable @KeyFor("#1") String k) {
        // Map.get does not permit a null argument.
        // :: error: (argument.type.incompatible)
        m.get(k).intValue();
    }
}
