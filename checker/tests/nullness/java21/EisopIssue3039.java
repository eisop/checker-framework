// @below-java21-jdk-skip-test

// A pattern variable with a type tree in a record pattern, whose Java type is a supertype of the
// type of the record component, matches the component without a test, so its type is checked
// against the type of the component.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue3039 {
    record Box(List<@Nullable String> l) {}

    record NonNullBox(List<String> l) {}

    record ObjectBox(Object o) {}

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
}
