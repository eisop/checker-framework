// Tests enhanced for loops over a multi-catch parameter whose alternatives are Iterable, and calls
// of its methods. The elements can be those of any alternative.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Iterator;
import java.util.List;

class EisopIssue3124 {
    interface Strings extends Iterable<String> {}

    static class A extends RuntimeException implements Iterable<String> {
        @Override
        public Iterator<String> iterator() {
            throw new Error();
        }
    }

    static class B extends RuntimeException implements Iterable<String> {
        @Override
        public Iterator<String> iterator() {
            throw new Error();
        }
    }

    static class C extends RuntimeException implements Strings {
        @Override
        public Iterator<String> iterator() {
            throw new Error();
        }
    }

    static class D extends RuntimeException implements Strings {
        @Override
        public Iterator<String> iterator() {
            throw new Error();
        }
    }

    static class N1 extends RuntimeException implements Iterable<@Nullable String> {
        @Override
        public Iterator<@Nullable String> iterator() {
            throw new Error();
        }
    }

    void sameElements() {
        try {
            sameElements();
        } catch (A | B e) {
            for (String s : e) {
                s.length();
            }
        }
        try {
            sameElements();
        } catch (A | C e) {
            for (String s : e) {
                s.length();
            }
        }
        // The least upper bound has no type arguments.
        try {
            sameElements();
        } catch (C | D e) {
            for (String s : e) {
                s.length();
            }
        }
    }

    // The order of the alternatives does not matter.
    void differentElements() {
        try {
            differentElements();
        } catch (A | N1 e) {
            // The alternatives are different types of Iterable, so iterator() cannot be called.
            // :: error: (method.invocation.invalid)
            for (String s : e) {
                // :: error: (dereference.of.nullable)
                s.length();
            }
        }
        try {
            differentElements();
        } catch (N1 | A e) {
            // The alternatives are different types of Iterable, so iterator() cannot be called.
            // :: error: (method.invocation.invalid)
            for (String s : e) {
                // :: error: (dereference.of.nullable)
                s.length();
            }
        }
    }

    static class I1 extends RuntimeException implements Iterable<Integer> {
        @Override
        public Iterator<Integer> iterator() {
            throw new Error();
        }
    }

    // The alternatives are different types of Iterable, so iterator() cannot be called, as above.
    void unrelatedElements() {
        try {
            unrelatedElements();
        } catch (A | I1 e) {
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            for (Object o : e) {
                o.toString();
            }
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            e.iterator();
            for (Object o : (Iterable<?>) e) {}
        }
        try {
            unrelatedElements();
        } catch (I1 | N1 e) {
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            for (Object o : e) {
                // :: error: (dereference.of.nullable)
                o.toString();
            }
        }
    }

    static class L1 extends RuntimeException implements Iterable<List<String>> {
        @Override
        public Iterator<List<String>> iterator() {
            throw new Error();
        }
    }

    // String has no type arguments, but List<String> has one. A comparison of the type arguments of
    // these two types must not assume that there are equally many.
    void differentNumbersOfTypeArguments() {
        try {
            differentNumbersOfTypeArguments();
        } catch (A | L1 e) {
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            e.iterator();
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            for (Object o : e) {}
            for (Object o : (Iterable<?>) e) {}
            e.getMessage();
        }
        try {
            differentNumbersOfTypeArguments();
        } catch (L1 | A e) {
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            e.iterator();
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            for (Object o : e) {}
            for (Object o : (Iterable<?>) e) {}
            e.getMessage();
        }
    }

    interface Sink<T extends @Nullable Object> {
        void put(T t);
    }

    static class S1 implements Sink<String> {
        @Override
        public void put(String s) {
            s.length();
        }
    }

    static class S2 implements Sink<@Nullable String> {
        @Override
        public void put(@Nullable String s) {}
    }

    interface Source<T> {
        T get();
    }

    static class G1 extends RuntimeException implements Source<S1> {
        @Override
        public S1 get() {
            return new S1();
        }
    }

    static class G2 extends RuntimeException implements Source<S2> {
        @Override
        public S2 get() {
            return new S2();
        }
    }

    // Source<S1> and Source<S2> are different types.
    void differentClasses() {
        try {
            throw new G1();
        } catch (G1 | G2 e) {
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (argument.type.incompatible)
            e.get().put(null);
        }
        try {
            throw new G1();
        } catch (G2 | G1 e) {
            // At run time, this is a NullPointerException in S1.put.
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            // :: error: (method.invocation.invalid)
            e.get().put(null);
        }
    }
}
