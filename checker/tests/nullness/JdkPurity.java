// @below-java10-jdk-skip-test
// Tests purity annotations of static methods in the annotated JDK. A method that only stores its
// arguments is side-effect-free, even if an argument is a callback. A method that calls a method of
// an argument is side-effect-free only if that method is.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class JdkPurity {
    enum Color {
        RED
    }

    @SideEffectFree
    void sideEffectFree(String s, List<String> list, Function<String, String> f) {
        List.of(s);
        Map.of("a", s, "b", s);
        EnumSet.of(Color.RED);
        Collections.unmodifiableList(list);
        Comparator.comparing(f);
        Stream.iterate(s, x -> x);
        Collectors.groupingBy(f);
        Objects.requireNonNull(s);
        Duration.ofSeconds(1);
        System.nanoTime();
    }

    @Pure
    boolean pure(int i, int[] a, String[] s) {
        return Math.addExact(i, 1) > 0 && Arrays.mismatch(a, a) < 0 && Arrays.compare(s, s) == 0;
    }

    @SideEffectFree
    void notSideEffectFree(
            String[] a,
            Comparator<String> comparator,
            Collection<String> collection,
            Stream<String> stream,
            Collector<String, ?, String> collector) {
        // :: error: (purity.not.sideeffectfree.call)
        Arrays.compare(a, a, comparator);
        // :: error: (purity.not.sideeffectfree.call)
        List.copyOf(collection);
        // :: error: (purity.not.sideeffectfree.call)
        Stream.concat(stream, stream);
        // :: error: (purity.not.sideeffectfree.call)
        Collectors.collectingAndThen(collector, x -> x);
    }

    @Nullable Object field;

    void comparatorAssignsField(String[] a) {
        field = "";
        Arrays.compare(
                a,
                a,
                (x, y) -> {
                    field = null;
                    return 0;
                });
        // :: error: (dereference.of.nullable)
        field.toString();
    }

    String key = "";

    void laterArgument(Map<String, List<String>> map, Collection<String> collection) {
        map.put(this.key, List.of(""));
        map.get(this.key).toString();
        // The iterator of the collection might assign the field.
        map.put(this.key, List.copyOf(collection));
        // :: error: (dereference.of.nullable)
        map.get(this.key).toString();
    }
}
