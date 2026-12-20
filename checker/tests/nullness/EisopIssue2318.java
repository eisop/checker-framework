// A variable of an enhanced for loop declared using `var` has the type arguments of the element
// type of the loop expression.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;

class EisopIssue2318 {
    static void nullableArgs(List<List<@Nullable String>> l) {
        for (var x : l) {
            x.add(null);
        }
    }

    static void nonNullArgs(List<List<String>> l) {
        for (var x : l) {
            // :: error: (argument.type.incompatible)
            x.add(null);
            x.get(0).length();
        }
    }

    static void array(List<@Nullable String>[] a) {
        for (var x : a) {
            x.add(null);
        }
    }

    static void nonNullArray(List<String>[] a) {
        for (var x : a) {
            // :: error: (argument.type.incompatible)
            x.add(null);
        }
    }

    static void entries(Map<String, @Nullable String> m) {
        for (var e : m.entrySet()) {
            e.setValue(null);
            e.getKey().length();
        }
    }

    static void nonNullEntries(Map<String, String> m) {
        for (var e : m.entrySet()) {
            // :: error: (argument.type.incompatible)
            e.setValue(null);
        }
    }

    static void wildcard(List<? extends List<@Nullable String>> l) {
        for (var x : l) {
            // :: error: (dereference.of.nullable)
            x.get(0).length();
        }
    }

    static void nullableElements(List<@Nullable String> l) {
        for (var s : l) {
            // :: error: (dereference.of.nullable)
            s.length();
        }
    }

    static void nonNullElements(List<String> l) {
        for (var s : l) {
            s.length();
        }
    }

    static <T extends List<@Nullable String>> void typeVariable(List<T> l) {
        for (var x : l) {
            x.add(null);
        }
    }

    static <T extends List<String>> void nonNullTypeVariable(List<T> l) {
        for (var x : l) {
            // :: error: (argument.type.incompatible)
            x.add(null);
        }
    }

    @SuppressWarnings("rawtypes")
    static void raw(List l) {
        for (var o : l) {
            o.toString();
        }
    }

    static void reassign(List<List<@Nullable String>> l, List<@NonNull String> other) {
        for (var x : l) {
            // :: error: (assignment.type.incompatible)
            x = other;
        }
    }

    abstract static class FBounded<E extends Comparable<E>> implements Iterable<E> {}

    // The bound of the capture mentions the capture; javac's type of x is Comparable<?>.
    static void fBounded(FBounded<?> f) {
        for (var x : f) {
            x.toString();
        }
    }

    static <T extends @Nullable Object> List<T> single(T t) {
        throw new Error();
    }

    // The element type depends on the refinement of s; the loop variable is not checked against it.
    static void refinedExpression(@Nullable String s) {
        if (s != null) {
            for (var x : single(s)) {
                @Nullable String y = x;
            }
        }
    }

    // A type argument of the element type depends on the refinement of s, which the type of x does
    // not take into account; a declaration annotation does not make the loop variable checked.
    static void refinedTypeArgument(@Nullable String s) {
        if (s != null) {
            for (var x : single(single(s))) {}
            for (@SuppressWarnings("unused") var x : single(single(s))) {}
        }
    }
}
