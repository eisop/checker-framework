// Test case for issue #2358: https://tinyurl.com/cfissue/#2358

import org.checkerframework.checker.nullness.qual.EnsuresKeyForIf;
import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class KeyForMultiple {

    void m1() {

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedBooks = new HashMap<>();

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedCounts1 = new HashMap<>();
        // :: error: (assignment.type.incompatible)
        Set<@KeyFor({"sharedCounts1"}) String> sharedCountsKeys1 = sharedCounts1.keySet();
    }

    void m2() {

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedBooks = new HashMap<>();

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedCounts1 = new HashMap<>();
        Set<@KeyFor({"sharedBooks", "sharedCounts1"}) String> otherChars1 = sharedCounts1.keySet();
    }

    void m3() {

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedBooks = new HashMap<>();

        Map<@KeyFor({"sharedBooks", "sharedCounts2"}) String, Integer> sharedCounts2 =
                new HashMap<>();
        // :: error: (assignment.type.incompatible)
        Set<@KeyFor({"sharedCounts2"}) String> sharedCountsKeys2 = sharedCounts2.keySet();
    }

    void m4() {

        Map<@KeyFor({"sharedBooks"}) String, Integer> sharedBooks = new HashMap<>();

        Map<@KeyFor({"sharedBooks", "sharedCounts2"}) String, Integer> sharedCounts2 =
                new HashMap<>();
        Set<@KeyFor({"sharedBooks", "sharedCounts2"}) String> otherChars2 = sharedCounts2.keySet();
    }

    final Map<String, String> map1 = new HashMap<>();
    final Map<String, String> map2 = new HashMap<>();

    @EnsuresKeyForIf(expression = "#1", map = "map2", result = true)
    boolean has2(String key) {
        return map2.containsKey(key);
    }

    // The declared type of the key already has a @KeyFor annotation.
    void declaredKey(@KeyFor("map1") String[] keys) {
        if (map2.containsKey(keys[0])) {
            map2.get(keys[0]).toString();
            map1.get(keys[0]).toString();
        } else {
            // :: error: (dereference.of.nullable)
            map2.get(keys[0]).toString();
        }
        if (has2(keys[1])) {
            map2.get(keys[1]).toString();
            map1.get(keys[1]).toString();
        }
        map2.put(keys[2], "");
        map2.get(keys[2]).toString();
        map1.get(keys[2]).toString();
    }

    @SuppressWarnings("keyfor")
    @KeyFor("map1") String key = "";

    void declaredKeyOfField(KeyForMultiple other) {
        map2.put(this.key, "");
        map2.get(this.key).toString();
        map1.get(this.key).toString();
        if (map2.containsKey(other.key)) {
            map2.get(other.key).toString();
            other.map1.get(other.key).toString();
            // :: error: (dereference.of.nullable)
            map1.get(other.key).toString();
        }
    }

    void otherArguments(Object o, char c) {
        map2.containsKey((String) o);
        map2.containsKey(String.valueOf(c));
    }
}
