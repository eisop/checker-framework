/*
 * @test
 * @summary An error in type argument inference says where the types in the unsatisfiable constraint
 *     come from.
 *
 * @compile/fail/ref=InferenceMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker InferenceMessage.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.TypeUseLocation;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

class InferenceMessage {
    static <T extends @NonNull Object> void simple(List<T> list) {}

    @DefaultQualifier(value = NonNull.class, locations = TypeUseLocation.IMPLICIT_UPPER_BOUND)
    static <T> void implicit(List<T> list) {}

    static <T extends @NonNull Object & Comparable<T>> void intersection(List<T> list) {}

    interface Getter<E extends @Nullable Object> {}

    abstract static class NullableGetter implements Getter<@Nullable String> {}

    static <T extends Object & Getter<String>> void secondBound(List<T> list) {}

    static <K, T extends Object & Getter<K>> void secondInstantiated(
            List<K> keys, List<T> getters) {}

    static <T extends Comparable<T>> void fBound(List<T> list) {}

    static <K extends @NonNull Object, V extends K> void dependent(List<K> keys, List<V> values) {}

    static <K extends @NonNull Object, V extends K> void delayed(
            List<K> keys, Function<K, V> function) {}

    static <K extends @NonNull Object, V extends Comparable<K>> void delayedParameterized(
            List<K> keys, Function<K, V> function) {}

    void sameAsWritten(List<@Nullable String> nullable) {
        simple(nullable);
        implicit(nullable);
        intersection(nullable);
    }

    void secondSameAsWritten(List<NullableGetter> getters) {
        secondBound(getters);
    }

    void instantiated(
            List<String> strings, List<@Nullable String> nullable, List<NullableGetter> getters) {
        fBound(nullable);
        dependent(strings, nullable);
        secondInstantiated(strings, getters);
    }

    // The body of the lambda is only checked after K has been inferred and replaced in the bound.
    void substitutedBefore(List<String> strings, @Nullable String nullable) {
        delayed(strings, s -> nullable);
        delayedParameterized(strings, s -> nullable);
    }

    void qualifier() {
        List<String> list = Arrays.asList("a", null);
    }
}
