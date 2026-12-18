// A @KeyFor value may be null. A map that permits a null argument to get, such as HashMap, returns
// null for it if null is not a key, so the result of get is non-null only for a non-null key.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

class MapGetNullKey {
    static HashMap<String, Integer> hm = new HashMap<>();

    void poll(Deque<@KeyFor("MapGetNullKey.hm") String> dq) {
        // :: error: (dereference.of.nullable)
        hm.get(dq.poll()).intValue();
        @KeyFor("MapGetNullKey.hm") String k = dq.poll();
        if (k != null) {
            hm.get(k).intValue();
        }
    }

    void nullableElement(@Nullable @KeyFor("MapGetNullKey.hm") String[] a) {
        // :: error: (dereference.of.nullable)
        hm.get(a[0]).intValue();
    }

    void nonNull(@KeyFor("MapGetNullKey.hm") String k) {
        hm.get(k).intValue();
    }

    <T extends @NonNull Object> void nonNullTypeVariable(HashMap<T, Integer> m, @KeyFor("#1") T k) {
        m.get(k).intValue();
    }

    <T> void nullableTypeVariable(HashMap<T, Integer> m, @KeyFor("#1") T k) {
        // :: error: (dereference.of.nullable)
        m.get(k).intValue();
    }

    void mapGet(Map<String, Integer> m, @Nullable @KeyFor("#1") String k) {
        // Map.get does not permit a null argument.
        // :: error: (argument.type.incompatible)
        m.get(k).intValue();
    }
}
