// The value of an argument depends on what the invoked method changes, but the expression of the
// argument does not show it.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class EisopIssue3205 {
    final Map<Object, String> names = new HashMap<>();

    @Pure
    Integer count() {
        return names.size();
    }

    // The dependence is in the body of a method.
    void indirect() {
        names.put(count(), "a");
        // :: error: (dereference.of.nullable)
        names.get(count()).toString();
    }

    // The result is an Integer, because a key that is boxed for the call is never a known key.
    @Pure
    static Integer sizeOf(Collection<?> c) {
        return c.size();
    }

    @Pure
    static Integer sizeOf(Map<?, ?> m) {
        return m.size();
    }

    // The dependence is through a view of the map.
    void view() {
        Collection<String> values = names.values();
        names.put(sizeOf(values), "a");
        // :: error: (dereference.of.nullable)
        names.get(sizeOf(values)).toString();
    }

    // The dependence is on a static field that the contract mentions.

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
}
