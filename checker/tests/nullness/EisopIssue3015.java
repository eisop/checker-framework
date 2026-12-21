// The `@KeyFor` annotation of the key type of the receiver of `keySet` is merged into the element
// type of the result. The receiver is viewed as a `Map`: it can be a type variable bounded by a
// map, or a subclass of a map with other type parameters.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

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
}
