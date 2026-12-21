// @below-java21-jdk-skip-test

// The type of a variable declared using `var` without an initializer has the qualifiers of the
// type arguments of the type that it is computed from.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

class VarTypesTainting {
    record Clean(List<@Untainted String> values) {}

    record Dirty(List<@Tainted String> values) {}

    void sink(@Untainted String s) {}

    void pattern(Object o) {
        if (o instanceof Clean(var xs)) {
            sink(xs.get(0));
        }
        if (o instanceof Dirty(var xs)) {
            // :: error: (argument.type.incompatible)
            sink(xs.get(0));
        }
    }

    void loop(List<List<@Untainted String>> clean, List<List<@Tainted String>> dirty) {
        for (var xs : clean) {
            sink(xs.get(0));
        }
        for (var xs : dirty) {
            // :: error: (argument.type.incompatible)
            sink(xs.get(0));
        }
    }

    record Arrays<T extends CharSequence>(T[] a) {}

    abstract static class ArrayIterable<T extends CharSequence> implements Iterable<T[]> {}

    // The type of a is CharSequence[], as for javac, rather than an array of a captured type.
    void capturedArray(Arrays<?> r, ArrayIterable<?> i) {
        if (r instanceof Arrays(var a)) {
            a = new String[0];
        }
        for (var a : i) {
            a = new String[0];
        }
    }

    record Matrix<T extends CharSequence>(T[][] a) {}

    void capturedMatrix(Matrix<?> m) {
        if (m instanceof Matrix(var a)) {
            a = new String[0][];
            a[0] = new String[0];
        }
    }

    record UntaintedArrays<T extends @Untainted CharSequence>(T[] a) {}

    void sinkCharSequence(@Untainted CharSequence s) {}

    // The component type of a is the bound of the capture, with its qualifier.
    void capturedArrayQualifier(UntaintedArrays<?> u, CharSequence[] tainted) {
        if (u instanceof UntaintedArrays(var a)) {
            sinkCharSequence(a[0]);
            // :: error: (assignment.type.incompatible)
            a = tainted;
        }
    }
}
