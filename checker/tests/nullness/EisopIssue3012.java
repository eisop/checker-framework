import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3012 {
    static <V> void deref(HashMap<String, V> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static <V> V getOrFail(Map<String, V> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static <V> V local(Map<String, V> m, String k) {
        if (m.containsKey(k)) {
            V v = m.get(k);
            return v;
        }
        throw new IllegalArgumentException(k);
    }

    static <V> void checked(Map<String, V> m, String k) {
        if (m.containsKey(k) && m.get(k) != null) {
            m.get(k).toString();
        }
    }

    static <V extends Object> void nonNullBound(Map<String, V> m, String k) {
        if (m.containsKey(k)) {
            m.get(k).toString();
        }
    }

    static <V> void nonNullTypeArgument(Map<String, @NonNull V> m, String k) {
        if (m.containsKey(k)) {
            m.get(k).toString();
        }
    }

    static <V> void nullableTypeArgument(Map<String, @Nullable V> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    // The values of a Map<String, ?> may be null.
    static void wildcard(Map<String, ?> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static <V> void extendsWildcard(Map<String, ? extends V> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static <V> @Nullable V wildcardResult(Map<String, ? extends V> m, String k) {
        if (m.containsKey(k)) {
            V v = m.get(k);
            return v;
        }
        return null;
    }

    static void caller() {
        HashMap<String, @Nullable Integer> m = new HashMap<>();
        m.put("a", null);
        // deref would throw a NullPointerException if m.get(k) were non-null.
        deref(m, "a");
    }
}
