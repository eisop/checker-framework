// @below-java10-jdk-skip-test
// A later argument that calls a side-effect-free method of the JDK does not change the value of an
// earlier argument. Examples are the factory methods for collections.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class EisopIssue3201JdkMethods {
    enum Color {
        RED,
        GREEN
    }

    String key = "";
    @Nullable Object field;

    void collections(Map<String, Object> map, List<String> list, String s) {
        map.put(this.key, List.of(s));
        map.get(this.key).toString();
        map.put(this.key, Set.copyOf(list));
        map.get(this.key).toString();
        map.put(this.key, Map.of(s, s, s, s, s, s, s, s, s, s, s, s));
        map.get(this.key).toString();
        map.put(this.key, Map.ofEntries(Map.entry(s, s)));
        map.get(this.key).toString();
        map.put(this.key, Arrays.asList(s, s));
        map.get(this.key).toString();
        map.put(this.key, Collections.singletonList(s));
        map.get(this.key).toString();
        map.put(this.key, Collections.unmodifiableList(list));
        map.get(this.key).toString();
        map.put(this.key, EnumSet.of(Color.RED));
        map.get(this.key).toString();
        map.put(this.key, create(s));
        // :: error: (dereference.of.nullable)
        map.get(this.key).toString();
    }

    void otherMethods(Map<String, Object> map, int i, String s) {
        map.put(this.key, Objects.requireNonNull(s));
        map.get(this.key).toString();
        map.put(this.key, Thread.currentThread());
        map.get(this.key).toString();
        map.put(this.key, System.nanoTime());
        map.get(this.key).toString();
        map.put(this.key, Math.addExact(i, i));
        map.get(this.key).toString();
        map.put(this.key, Duration.ofSeconds(i));
        map.get(this.key).toString();
        map.put(this.key, Comparator.comparing(String::length));
        map.get(this.key).toString();
        map.put(this.key, Stream.of(s));
        map.get(this.key).toString();
        map.put(this.key, Collectors.toList());
        map.get(this.key).toString();
    }

    // Any method might assign the field, unless it is annotated as side-effect-free.
    Collection<String> create(String s) {
        key = s;
        return List.of(s);
    }

    void refinement(String s) {
        if (field != null) {
            List.of(s);
            field.toString();
            create(s);
            // :: error: (dereference.of.nullable)
            field.toString();
        }
    }
}
