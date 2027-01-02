// Test case for https://github.com/eisop/checker-framework/issues/3190 :
// with invariant arrays, the qualifiers of the component types must be the same, but the classes of
// the component types can differ.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public class EisopIssue3190 {
    Object[] newArray = new List<?>[1];

    void differentTypeArguments(
            Integer[] ints, Map<String, String>[] maps, @Nullable Map<String, String>[] nullable) {
        Comparable<?>[] comparables = ints;
        Object[] objects = maps;
        // :: error: (assignment.type.incompatible)
        objects = nullable;
        // :: error: (assignment.type.incompatible)
        @Nullable Object[] nullableObjects = maps;
        nullableObjects = nullable;
    }

    void typeArguments(List<String>[] lists, List<@Nullable String>[] nullableElements) {
        Collection<String>[] c1 = lists;
        // :: error: (assignment.type.incompatible)
        Collection<String>[] c2 = nullableElements;
        Collection<@Nullable String>[] c3 = nullableElements;
    }

    // If `l2[0] = new ArrayList<@Nullable String>()` were permitted, `lists[0]` could contain null.
    <T> void sameClass(List<T>[] variable, List<String>[] lists, List<?>[] wildcards) {
        List<? extends T>[] l1 = variable;
        // :: error: (assignment.type.incompatible)
        List<?>[] l2 = lists;
        List<?>[] l3 = wildcards;
    }

    void sameQualifiers(List<String>[] lists, Map<String, ?>[] maps) {
        List<? extends String>[] l1 = lists;
        List<? extends CharSequence>[] l2 = lists;
        Map<? extends String, ?>[] m = maps;
        // :: error: (assignment.type.incompatible)
        List<? extends @Nullable String>[] l3 = lists;
        // :: error: (assignment.type.incompatible)
        List<? super String>[] l4 = lists;
    }

    void superBound(List<@Nullable Object>[] nullable, List<Object>[] nonNull) {
        // :: error: (assignment.type.incompatible)
        List<? super String>[] l1 = nullable;
        List<? super @Nullable String>[] l2 = nullable;
        // :: error: (assignment.type.incompatible)
        List<? super String>[] l3 = nonNull;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    void raw(List<String>[] lists) {
        List<String>[] l1 = new List[1];
        List[] l2 = lists;
    }

    <T extends Comparable<T>> void recursiveBound(List<T>[] lists) {
        List<? extends Comparable<?>>[] l = lists;
    }

    void wildcardBounds(
            List<? extends Object>[] nonNull, List<? extends @Nullable Object>[] nullable) {
        // :: error: (assignment.type.incompatible)
        List<? extends @Nullable Object>[] l1 = nonNull;
        // :: error: (assignment.type.incompatible)
        List<? extends Object>[] l2 = nullable;
    }

    void nested(String[][] strings, @Nullable String[][] nullableStrings) {
        Object[][] o1 = strings;
        Object[] o2 = strings;
        // :: error: (assignment.type.incompatible)
        Object[][] o3 = nullableStrings;
        Object[] o4 = nullableStrings;
    }

    <T extends Object, E extends List<String>> void nonNullBound(T[] ts, E[] es) {
        Object[] o1 = ts;
        Collection<String>[] o2 = es;
        // :: error: (assignment.type.incompatible)
        @Nullable Object[] o3 = ts;
    }

    // `null` must not be stored in `ts`, because `T` can be a @NonNull type.
    <T extends @Nullable Object, S extends T> void nullableBound(T[] ts, S[] ss, @Nullable T[] ns) {
        // :: error: (assignment.type.incompatible)
        @Nullable Object[] o1 = ts;
        T[] o2 = ts;
        // :: error: (assignment.type.incompatible)
        T[] o3 = ss;
        @Nullable Object[] o4 = ns;
        // :: error: (assignment.type.incompatible)
        Object[] o5 = ns;
    }
}
