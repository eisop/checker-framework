/*
 * @test
 * @summary An error in type argument inference says where the types in the unsatisfiable constraint
 *     come from.
 *
 * @compile/fail/ref=InferenceMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker InferenceMessage.java
 */

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Arrays;
import java.util.List;

class InferenceMessage {
    static <T extends @NonNull Object> T first(List<T> list) {
        return list.get(0);
    }

    static <T extends Comparable<T>> void sort(List<T> list) {}

    void declaredBound(List<@Nullable String> nullable) {
        first(nullable);
        sort(nullable);
    }

    void qualifier() {
        List<String> list = Arrays.asList("a", null);
    }

    static <K extends @NonNull Object, V extends K> void dependent(List<K> keys, List<V> values) {}

    void dependentBound(List<String> strings, List<@Nullable String> nullable) {
        dependent(strings, nullable);
    }
}
