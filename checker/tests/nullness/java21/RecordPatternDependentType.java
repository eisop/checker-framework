// @below-java21-jdk-skip-test

// The expression of a dependent type annotation on a record component is only valid in the record,
// so a pattern variable does not get it.

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.Map;

public class RecordPatternDependentType {
    record KR(Map<String, Integer> map, @KeyFor("map") String key) {}

    static void unused(Object o) {
        if (o instanceof KR(var m, var k)) {}
        if (o instanceof KR(Map<String, Integer> m, String k)) {}
        switch (o) {
            case KR(var m, var k) -> {}
            default -> {}
        }
    }

    static void otherMap(Object o, Map<String, Integer> map) {
        switch (o) {
            // `k` is not a key of the parameter `map`.
            // :: error: (dereference.of.nullable)
            case KR(var m, var k) -> map.get(k).toString();
            default -> {}
        }
    }
}
