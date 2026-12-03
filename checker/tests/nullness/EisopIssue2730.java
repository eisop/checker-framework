// An annotation on an intersection bound that the intersection ignores gets a warning, also for a
// parameterized bound.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.Comparator;

public class EisopIssue2730 {
    // :: warning: (explicit.annotation.ignored)
    <T extends Object & @Nullable Runnable> void plain(T t) {}

    // :: warning: (explicit.annotation.ignored)
    <T extends Object & @Nullable Comparable<T>> void parameterized(T t) {}

    // :: warning: (explicit.annotation.ignored)
    <T extends Object & java.util.@Nullable List<String>> void qualified(T t) {}

    // :: warning: (explicit.annotation.ignored)
    <T extends Comparable<T> & @Nullable Comparator<T>> void bothParameterized(T t) {}

    <T extends Object & Comparable<T>> void noAnnotation(T t) {}

    Object cast(Object o) {
        // :: warning: (explicit.annotation.ignored)
        return (Serializable & @Nullable Comparable<String>) o;
    }
}
