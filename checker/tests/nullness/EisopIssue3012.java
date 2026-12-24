import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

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

    // The value type can have a qualifier that is neither @NonNull nor @Nullable.
    static @PolyNull Object polyNull(Map<String, @PolyNull Object> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static Object polyNullToNonNull(Map<String, @PolyNull Object> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (return.type.incompatible)
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static <V> void polyNullTypeVariable(Map<String, @PolyNull V> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static void monotonicNonNull(Map<String, @MonotonicNonNull Object> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    // The value type is found if the map class has other type parameters.
    static class ValueFirst<V, K> extends HashMap<K, V> {}

    static <V> V subclass(ValueFirst<V, String> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static <V, M extends Map<String, V>> V typeVariableMap(M m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    // If p is null, @PolyNull is @Nullable.
    static @PolyNull Object polyNullFlow(
            @PolyNull Object p, Map<String, @Nullable Object> m, String k) {
        if (p == null && m.containsKey(k)) {
            return m.get(k);
        }
        return p;
    }

    static <V> @PolyNull Object polyNullFlowTypeVariable(
            @PolyNull Object p, Map<String, V> m, String k) {
        if (p == null && m.containsKey(k)) {
            return m.get(k);
        }
        return p;
    }

    static void superWildcard(Map<String, ? super String> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static void nonNullWildcard(Map<String, ? extends @NonNull Object> m, String k) {
        if (m.containsKey(k)) {
            m.get(k).toString();
        }
    }

    static void nullableWildcard(Map<String, ? extends @Nullable Object> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static <V> V notAKey(Map<String, V> m, String k) {
        // :: error: (return.type.incompatible)
        return m.get(k);
    }

    // W can be a non-null type although V is a nullable one.
    static class Narrow<V, W extends V> extends HashMap<String, V> {
        @Override
        public @Nullable W get(@Nullable Object key) {
            if (super.get(key) == null) {
                return null;
            }
            throw new UnsupportedOperationException();
        }
    }

    static <V, W extends V> W narrow(Narrow<V, W> m, String k) {
        if (m.containsKey(k)) {
            // :: error: (return.type.incompatible)
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static <V extends Object, W extends V> W narrowNonNull(Narrow<V, W> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    static class SameType<V> extends HashMap<String, V> {
        @Override
        public @Nullable V get(@Nullable Object key) {
            return super.get(key);
        }
    }

    static <V> V sameType(SameType<V> m, String k) {
        if (m.containsKey(k)) {
            return m.get(k);
        }
        throw new IllegalArgumentException(k);
    }

    abstract static class Stronger<V> extends HashMap<String, V> {
        @Override
        public abstract @NonNull V get(@Nullable Object key);
    }

    static <V> void stronger(Stronger<V> m, String k) {
        m.get(k).toString();
        if (m.containsKey(k)) {
            m.get(k).toString();
        }
    }

    // The value type is a type variable of an enclosing class.
    static class Outer<V> {
        class InnerMap extends HashMap<String, V> {
            @Override
            public @Nullable V get(@Nullable Object key) {
                return super.get(key);
            }
        }

        V inner(InnerMap m, String k) {
            if (m.containsKey(k)) {
                return m.get(k);
            }
            throw new IllegalArgumentException(k);
        }
    }

    static void caller() {
        HashMap<String, @Nullable Integer> m = new HashMap<>();
        m.put("a", null);
        // deref throws a NullPointerException, because the mapped value is null.
        deref(m, "a");
    }
}
