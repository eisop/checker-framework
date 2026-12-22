// @below-java21-jdk-skip-test

// Test case for EISOP issue #3003:
// https://github.com/eisop/checker-framework/issues/3003

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

class EisopIssue3003 {
    sealed interface S<T extends @Nullable Object> permits L, P, R {}

    record L<T extends @Nullable Object>(T v) implements S<T> {}

    record R<T extends @Nullable Object>(List<T> v) implements S<T> {}

    record P<A extends @Nullable Object, B extends @Nullable Object>(A a, B b) implements S<A> {}

    static void nullableSwitch(S<@Nullable String> s) {
        switch (s) {
            // :: error: (dereference.of.nullable)
            case L(var v) -> v.length();
            default -> {}
        }
    }

    static void nullableList(S<@Nullable String> s) {
        switch (s) {
            // :: error: (dereference.of.nullable)
            case R(var v) -> v.get(0).length();
            default -> {}
        }
    }

    static void nullableInstanceOf(S<@Nullable String> s) {
        if (s instanceof L(var v)) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static void nullableNested(L<S<@Nullable String>> l) {
        if (l instanceof L(L(var v))) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static void nullableWildcard(S<? extends @Nullable String> s) {
        if (s instanceof L(var v)) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static void nonNull(S<String> s) {
        switch (s) {
            case L(var v) -> v.length();
            default -> {}
        }
        if (s instanceof L(var v)) {
            v.length();
        }
    }

    static void nonNullWildcard(S<? extends String> s) {
        if (s instanceof L(var v)) {
            v.length();
        }
    }

    // S determines the type argument for A but not the one for B, which is the one that javac
    // infers.
    static void undetermined(S<@Nullable String> s) {
        if (s instanceof P(var a, var b)) {
            // :: error: (dereference.of.nullable)
            a.length();
            // :: error: (dereference.of.nullable)
            b.toString();
        }
    }

    static void undeterminedNonNull(S<String> s) {
        if (s instanceof P(var a, var b)) {
            a.length();
        }
    }

    sealed interface Q<T extends @Nullable Object> permits N {}

    record N<T extends Number>(T v) implements Q<T> {}

    // The bound of the capture of `?` is not within the bound of T, so the capture does not
    // determine the type argument of N.
    static int wideWildcard(Q<?> q) {
        return q instanceof N(var v) ? v.intValue() : 0;
    }

    static int nullableNarrowWildcard(Q<? extends @Nullable Integer> q) {
        // :: error: (dereference.of.nullable)
        return q instanceof N(var v) ? v.intValue() : 0;
    }
}
