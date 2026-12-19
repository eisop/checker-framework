// @below-java21-jdk-skip-test

// Test case for EISOP issue #3003:
// https://github.com/eisop/checker-framework/issues/3003

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3003 {
    sealed interface S<T extends @Nullable Object> permits L, P {}

    record L<T extends @Nullable Object>(T v) implements S<T> {}

    record P<A extends @Nullable Object, B extends @Nullable Object>(A a, B b) implements S<A> {}

    static void nullableSwitch(S<@Nullable String> s) {
        switch (s) {
            // :: error: (dereference.of.nullable)
            case L(var v) -> v.length();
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

    // S does not determine the type argument for B, so the type of the pattern is that of the
    // record declaration, and the type argument @Nullable String of S is not used for A.
    static void undetermined(S<@Nullable String> s) {
        if (s instanceof P(var a, var b)) {
            a.length();
            // :: error: (dereference.of.nullable)
            b.toString();
        }
    }
}
