// A static member of a generic class is referred to without the type parameters of the class.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EisopIssue3065<K> {
    static final Map<String, Integer> map = new HashMap<>();
    static final Map<String, Integer> other = new HashMap<>();

    @Pure
    static Map<String, Integer> getMap() {
        return map;
    }

    static class Keys extends ArrayList<@KeyFor("EisopIssue3065.map") String> {}

    void sameField(Keys keys) {
        List<@KeyFor("EisopIssue3065.map") String> l = keys;
        // :: error: (assignment.type.incompatible)
        List<@KeyFor("EisopIssue3065.other") String> l2 = keys;
    }

    void lambda() {
        map.keySet().removeIf(s -> map.get(s).intValue() == 0);
        map.keySet().forEach(s -> map.get(s).toString());
        // :: error: (dereference.of.nullable)
        map.keySet().forEach(s -> other.get(s).toString());
    }

    void method() {
        getMap().keySet().forEach(s -> getMap().get(s).toString());
    }

    interface Constants<T> {
        Map<String, Integer> map = new HashMap<>();

        default void m() {
            map.keySet().forEach(s -> Constants.map.get(s).toString());
            // :: error: (dereference.of.nullable)
            map.keySet().forEach(s -> EisopIssue3065.map.get(s).toString());
        }
    }

    static class Nested<T> {
        static final Map<String, Integer> map = new HashMap<>();

        void m() {
            map.keySet().forEach(s -> EisopIssue3065.Nested.map.get(s).toString());
            // :: error: (dereference.of.nullable)
            map.keySet().forEach(s -> EisopIssue3065.map.get(s).toString());
        }
    }

    void nullableValue(Map<String, @Nullable Integer> m) {
        for (String s : map.keySet()) {
            map.get(s).toString();
            // :: error: (dereference.of.nullable)
            m.get(s).toString();
        }
    }
}
