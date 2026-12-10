// A method reference to clone of an array type, as an argument of a generic method. The lambda
// a -> a.clone() is rejected in the same cases, though with other message keys.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2823<T> {
    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    void nonNull(int[] ints, String[] strings, T[] ts, @Nullable String[] elts) {
        int[] i = app(ints, int[]::clone);
        String[] s = app(strings, String[]::clone);
        T[] t = app(ts, T[]::clone);
        String[] s2 = app(strings, a -> a.clone());
        @Nullable String[] e = app(elts, a -> a.clone());
    }

    void nullableArray(String @Nullable [] strings) {
        // :: error: (type.arguments.not.inferred)
        Object o = app(strings, String[]::clone);
        // :: error: (dereference.of.nullable)
        Object o2 = app(strings, a -> a.clone());
    }

    void nullableElements(@Nullable String[] elts) {
        // The clone has the array type as written, String[].
        // :: error: (type.arguments.not.inferred)
        String[] s = app(elts, String[]::clone);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        String[] s2 = app(elts, a -> a.clone());
    }
}
