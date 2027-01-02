// @below-java10-jdk-skip-test
// Tests purity annotations of static methods in the annotated JDK. A method that only stores its
// arguments is side-effect-free, even if an argument is a callback. A method that calls a method of
// an argument is side-effect-free only if that method is.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.lang.reflect.Modifier;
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
        // The class of this constant is a subclass of Color.
        RED {},
        BLUE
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
        Duration.ofSeconds(1);
        System.nanoTime();
        Math.random();
        StrictMath.random();
    }

    // These methods return a value, because a method without one cannot be `@Pure`.

    @Pure
    double math(int i) {
        return Math.addExact(i, 1) + Math.nextDown(1.0) + StrictMath.sin(1.0);
    }

    @Pure
    boolean objects(int i, String s, @Nullable String nullable) {
        return Objects.checkIndex(i, 10) == i
                && Objects.requireNonNull(s) == s
                && Objects.requireNonNull(s, "message") == s
                && Objects.requireNonNullElse(nullable, s) == s;
    }

    @Pure
    int arrays(int[] a, String[] s) {
        return Arrays.compare(s, s) + Arrays.binarySearch(a, 1) + Arrays.binarySearch(s, "");
    }

    @Pure
    boolean modifier(int i) {
        return Modifier.isPublic(i);
    }

    @Pure
    boolean enumConstant(Color c) {
        return c.ordinal() == 0 && c.name() == c.name() && c.getDeclaringClass() == Color.class;
    }

    @Pure
    double notDeterministic() {
        // :: error: (purity.not.deterministic.call)
        double d = Math.random();
        // :: error: (purity.not.deterministic.call)
        return d + StrictMath.random();
    }

    @SideEffectFree
    void notSideEffectFree(
            String[] a,
            String[] b,
            Comparator<String> comparator,
            Collection<String> collection,
            Stream<String> stream,
            Collector<String, ?, String> collector) {
        // :: error: (purity.not.sideeffectfree.call)
        Arrays.compare(a, b, comparator);
        // :: error: (purity.not.sideeffectfree.call)
        Arrays.binarySearch(a, "", comparator);
        // :: error: (purity.not.sideeffectfree.call)
        List.copyOf(collection);
        // :: error: (purity.not.sideeffectfree.call)
        Stream.concat(stream, Stream.empty());
        // :: error: (purity.not.sideeffectfree.call)
        Collectors.collectingAndThen(collector, x -> x);
    }

    @Nullable Object field;

    void comparatorAssignsField() {
        field = "";
        Arrays.compare(
                new String[] {"a"},
                new String[] {"b"},
                (x, y) -> {
                    field = null;
                    return x.compareTo(y);
                });
        // :: error: (dereference.of.nullable)
        field.toString();
    }

    void environment() {
        if (field != null && System.getenv("HOME") != null) {
            System.getenv();
            field.toString();
            System.getenv("HOME").toString();
        }
    }

    @Pure
    static @Nullable String nullIfLarge(double d) {
        return d < 0.5 ? "small" : null;
    }

    // Two calls of `random` can return different values, so testing one does not
    // refine the other.
    void random(double d) {
        if (nullIfLarge(d) != null) {
            nullIfLarge(d).toString();
        }
        if (nullIfLarge(Math.random()) != null) {
            // :: error: (dereference.of.nullable)
            nullIfLarge(Math.random()).toString();
        }
        if (nullIfLarge(StrictMath.random()) != null) {
            // :: error: (dereference.of.nullable)
            nullIfLarge(StrictMath.random()).toString();
        }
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
