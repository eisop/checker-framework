import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.HashMap;
import java.util.Map;

// Every argument of Map.get is assumed to be a key, so the result has the value type of the map.
public class AssumeKeyForGeneric {

    static <V> V typeVariable(Map<String, V> m, String k) {
        V v = m.get(k);
        return m.get(k);
    }

    static <V> void dereference(Map<String, V> m, String k) {
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
    }

    static <V extends Object> void nonNullBound(Map<String, V> m, String k) {
        m.get(k).toString();
    }

    static <V> V extendsWildcard(Map<String, ? extends V> m, String k) {
        return m.get(k);
    }

    static void superWildcard(Map<String, ? super String> m, String k) {
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
    }

    static void nonNullWildcard(Map<String, ? extends @NonNull Object> m, String k) {
        m.get(k).toString();
    }

    static class Narrow<V, W extends V> extends HashMap<String, V> {
        @Override
        public @Nullable W get(@Nullable Object key) {
            return null;
        }
    }

    static <V, W extends V> W narrow(Narrow<V, W> m, String k) {
        // :: error: (return.type.incompatible)
        return m.get(k);
    }
}
