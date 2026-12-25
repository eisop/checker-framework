// Tests an enhanced for loop over a multi-catch parameter whose alternatives are Iterable. The
// elements can be those of any alternative.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Iterator;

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
}
