// @below-java21-jdk-skip-test

// The expression of a dependent type annotation on a record component denotes other components of
// the record. At a record pattern, they are the variables that the pattern binds to them.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;

import java.util.List;
import java.util.Map;

public class RecordPatternComponentExpression {
    static final Map<String, Integer> STATIC = Map.of();

    record KR(Map<String, Integer> map, @KeyFor("map") String key) {}

    record ThisKR(Map<String, Integer> map, @KeyFor("this.map") String key) {}

    record Keys(Map<String, Integer> map, List<@KeyFor("map") String> keys) {}

    record StaticKey(@KeyFor("RecordPatternComponentExpression.STATIC") String key) {}

    record Nested(KR kr, Map<String, Integer> map) {}

    record Accessor(Map<String, Integer> map, @KeyFor("map") String key) {
        @Pure
        public Map<String, Integer> map() {
            return STATIC;
        }
    }

    static void boundToOtherName(Object o, Map<String, Integer> map) {
        if (o instanceof KR(var m, var k)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
        if (o instanceof ThisKR(var m, var k)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
    }

    static void boundToSameName(Object o) {
        if (o instanceof KR(var map, var key)) {
            map.get(key).toString();
        }
        if (o instanceof KR(Map<String, Integer> map, String key)) {
            map.get(key).toString();
        }
    }

    static void swapped(Object o, Object p) {
        if (o instanceof KR(var map, var k) && p instanceof KR(var other, var key)) {
            map.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(key).toString();
        }
    }

    static void reassigned(Object o, Map<String, Integer> other) {
        if (o instanceof KR(var m, var k)) {
            m = other;
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    static void typeArgument(Object o, Map<String, Integer> map) {
        if (o instanceof Keys(var m, var keys)) {
            for (String k : keys) {
                m.get(k).toString();
            }
        }
        if (o instanceof Keys(var m, var keys)) {
            for (String k : keys) {
                // :: error: (dereference.of.nullable)
                map.get(k).toString();
            }
        }
    }

    static void staticField(Object o) {
        if (o instanceof StaticKey(var k)) {
            STATIC.get(k).toString();
        }
    }

    static void nested(Object o, Map<String, Integer> map) {
        if (o instanceof Nested(KR(var m, var k), var n)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            n.get(k).toString();
        }
        if (o instanceof Nested(KR(var m, var k), var n)) {
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
    }

    static void explicitAccessor(Object o) {
        if (o instanceof Accessor(var m, var k)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    record KeyFirst(@KeyFor("map") String key, Map<String, Integer> map) {}

    record AccessorCall(Map<String, Integer> map, @KeyFor("map()") String key) {}

    record GenericKR<T>(Map<T, Integer> map, @KeyFor("map") T key) {}

    record AccessorKeys(Map<String, Integer> map, List<@KeyFor("map") String> keys) {
        @Pure
        public Map<String, Integer> map() {
            return STATIC;
        }
    }

    static void keyFirst(Object o, Map<String, Integer> map) {
        if (o instanceof KeyFirst(String k, Map<String, Integer> m)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
    }

    static void accessorCall(Object o, Map<String, Integer> map) {
        if (o instanceof AccessorCall(var m, var k)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
    }

    static void generic(GenericKR<String> r, Map<String, Integer> map) {
        if (r instanceof GenericKR<String>(var m, var k)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            map.get(k).toString();
        }
    }

    static void explicitAccessorTypeArgument(Object o) {
        // :: error: (expression.unparsable.type.invalid)
        if (o instanceof AccessorKeys(var m, var keys)) {}
        // A wildcard does not depend on the annotation.
        if (o instanceof AccessorKeys(var m, List<?> keys)) {}
    }

    static void caseLabel(Object o, Map<String, Integer> map) {
        switch (o) {
            case Keys(var m, var keys) -> {
                for (String k : keys) {
                    m.get(k).toString();
                    // :: error: (dereference.of.nullable)
                    map.get(k).toString();
                }
            }
            default -> {}
        }
    }
}
