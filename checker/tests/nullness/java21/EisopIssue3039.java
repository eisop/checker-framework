// @below-java21-jdk-skip-test

// A pattern variable with a type tree in a record pattern, whose Java type is a supertype of the
// type of the record component, matches the component without a test, so its type is checked
// against the type of the component.

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue3039 {
    record Box(List<@Nullable String> l) {}

    record NonNullBox(List<String> l) {}

    record ObjectBox(Object o) {}

    record NullableBox(@Nullable String s) {}

    record ArrayBox(@Nullable String[] a) {}

    record GenericBox<T>(T t) {}

    record Outer(Box b) {}

    record MonotonicBox(@MonotonicNonNull String s) {}

    static void typeArgument(Object o) {
        // :: error: (assignment.type.incompatible)
        if (o instanceof Box(List<String> l)) {
            l.get(0).length();
        }
    }

    static void sameTypeArgument(Object o) {
        if (o instanceof Box(List<@Nullable String> l)) {
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
        if (o instanceof NonNullBox(List<String> l)) {
            l.get(0).length();
        }
    }

    static void wider(Object o) {
        if (o instanceof NonNullBox(Iterable<String> l)) {
            l.iterator().next().length();
        }
        // :: error: (assignment.type.incompatible)
        if (o instanceof Box(Iterable<String> l)) {
            l.iterator().next().length();
        }
    }

    // A narrowing pattern tests the component at run time, as instanceof does.
    static void narrowing(Object o) {
        if (o instanceof ObjectBox(String s)) {
            s.length();
        }
    }

    // The type arguments of the record are inferred from the type of the matched value.
    static void inferred(GenericBox<List<@Nullable String>> g) {
        // :: error: (assignment.type.incompatible)
        if (g instanceof GenericBox(List<String> l)) {
            l.get(0).length();
        }
        if (g instanceof GenericBox(List<@Nullable String> l)) {}
    }

    static void array(Object o) {
        // :: error: (assignment.type.incompatible)
        if (o instanceof ArrayBox(String[] a)) {
            a[0].length();
        }
    }

    static void nestedRecord(Object o) {
        // :: error: (assignment.type.incompatible)
        if (o instanceof Outer(Box(List<String> l))) {
            l.get(0).length();
        }
    }

    static int switchPattern(Object o) {
        return switch (o) {
            // :: error: (assignment.type.incompatible)
            case Box(List<String> l) -> l.get(0).length();
            default -> 0;
        };
    }

    // The type of a local variable without a written qualifier is refined to that of the component.
    static void primaryQualifier(Object o) {
        if (o instanceof NullableBox(String s)) {
            // :: error: (dereference.of.nullable)
            s.length();
        }
        // :: error: (assignment.type.incompatible)
        if (o instanceof NullableBox(@NonNull String s)) {
            s.length();
        }
    }

    // The written type is validated, whether or not the pattern matches without a test.
    static void invalidType(Object o) {
        // :: error: (type.invalid.conflicting.annos)
        if (o instanceof Box(List<@Nullable @NonNull String> l)) {}
        // :: error: (type.invalid.conflicting.annos)
        if (o instanceof Box(java.util.ArrayList<@Nullable @NonNull String> l)) {}
    }

    // A @MonotonicNonNull reference must not be assigned to another one. A pattern variable is
    // @MonotonicNonNull only if that is written.
    static void monotonic(Object o) {
        // :: error: (monotonic.type.incompatible)
        if (o instanceof MonotonicBox(@MonotonicNonNull String s)) {}
        if (o instanceof MonotonicBox(var s)) {
            // :: error: (dereference.of.nullable)
            s.length();
        }
        if (o instanceof MonotonicBox(String s)) {
            // :: error: (dereference.of.nullable)
            s.length();
            s = null;
        }
        if (o instanceof MonotonicBox(@Nullable String s)) {
            // :: error: (dereference.of.nullable)
            s.length();
        }
    }
}
