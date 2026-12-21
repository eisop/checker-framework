// A variable of an enhanced for loop declared using `var` has the type arguments of the element
// type of the loop expression.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.TypeUseLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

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

    // The element type depends on the refinement of s, and so does the type of x.
    static void refinedExpression(@Nullable String s) {
        if (s != null) {
            for (var x : single(s)) {
                String y = x;
            }
        }
    }

    // A type argument of the element type depends on the refinement of s, and so does the type of
    // x, also with a declaration annotation.
    static void refinedTypeArgument(@Nullable String s) {
        if (s != null) {
            for (var x : single(single(s))) {
                List<String> y = x;
            }
            for (@SuppressWarnings("unused") var x : single(single(s))) {
                List<String> y = x;
            }
        }
    }

    // In the second pass over the loop, s is null. The type of x is computed in the first pass,
    // and the element type of the second pass is checked against it.
    static void refinedInLoop(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (enhancedfor.type.incompatible)
            for (var x : single(single(s))) {
                List<String> y = x;
            }
            s = null;
        }
    }

    // A variable declared using `var` gets the default qualifier for local variables, which is
    // checked against the element type or the initializer.
    @DefaultQualifier(value = NonNull.class, locations = TypeUseLocation.LOCAL_VARIABLE)
    static void nonNullLocals(List<@Nullable String> l, @Nullable String[] a, @Nullable String s) {
        // :: error: (enhancedfor.type.incompatible)
        for (var x : l) {}
        // :: error: (enhancedfor.type.incompatible)
        for (var x : a) {}
        // :: error: (assignment.type.incompatible)
        var y = s;
    }

    interface Bound<A extends @Nullable Object, E> {
        A get();
    }

    abstract static class FBoundedNullable<E extends Bound<@Nullable String, E>>
            implements Iterable<E> {}

    // The element type is a captured type variable whose bound mentions it. javac projects the type
    // of x to Bound<String, ?>, but the type of x keeps the annotations of the element type.
    static void fBoundedNullable(FBoundedNullable<?> f) {
        for (var x : f) {
            @Nullable String s = x.get();
            // :: error: (dereference.of.nullable)
            x.get().length();
        }
    }

    abstract static class Lists<T extends @Nullable Object> implements Iterable<List<T>> {}

    static void lowerBounded(Lists<? super String> f) {
        for (var x : f) {
            x.add("s");
            // :: error: (argument.type.incompatible)
            x.add(null);
        }
    }

    static void nullableLowerBound(Lists<? super @Nullable String> f) {
        for (var x : f) {
            x.add(null);
            // :: error: (dereference.of.nullable)
            x.get(0).toString();
        }
    }

    abstract static class CharSequenceLists<T extends @Nullable CharSequence>
            implements Iterable<List<T>> {}

    static void reassignCaptured(CharSequenceLists<?> g) {
        for (var x : g) {
            List<@Nullable String> s = new ArrayList<>();
            x = s;
        }
    }

    static <T extends @Nullable Object> T call(Supplier<T> s) {
        return s.get();
    }

    // The lambda is analyzed again when its result type changes, and the type of x is computed
    // again.
    static String inLambda() {
        return call(() -> {
            String s = "a";
            for (var x : single(single(s))) {
                return x.get(0);
            }
            return "b";
        });
    }

    static void inLambdaNullable(@Nullable String n) {
        call(() -> {
            for (var x : single(single(n))) {
                // :: error: (dereference.of.nullable)
                return x.get(0).length();
            }
            return 0;
        });
    }

    static void conditional(boolean b, @Nullable String s, @Nullable String t) {
        if (s != null && t != null) {
            for (var x : b ? single(single(s)) : single(single(t))) {
                x.get(0).length();
            }
        }
        for (var x : b ? single(single(s)) : single(single(t))) {
            // :: error: (dereference.of.nullable)
            x.get(0).length();
        }
    }

    // The type of x is the upper bound of the captured element type, List<String>, against which an
    // assignment is checked.
    static void reassignCapture(
            List<? extends List<String>> l, List<@Nullable String> o, boolean b) {
        for (var x : l) {
            if (b) {
                // :: error: (assignment.type.incompatible)
                x = o;
            }
            x.get(0).length();
        }
    }

    // The rules of an assignment other than subtyping apply to a `var` variable as to a variable
    // with an explicit type.
    @DefaultQualifier(value = MonotonicNonNull.class, locations = TypeUseLocation.LOCAL_VARIABLE)
    static void monotonic(List<@MonotonicNonNull String> l, @MonotonicNonNull String m) {
        // :: error: (monotonic.type.incompatible)
        for (var x : l) {}
        // :: error: (monotonic.type.incompatible)
        for (String x : l) {}
        // :: error: (monotonic.type.incompatible)
        var y = m;
        // :: error: (monotonic.type.incompatible)
        String z = m;
    }
}
