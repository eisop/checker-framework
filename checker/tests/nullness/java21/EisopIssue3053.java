// @below-java21-jdk-skip-test

// The variable of a record pattern whose component type is the capture of `? extends U` has the
// type `U`, not `@Nullable U`.

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3053 {
    interface S<T extends @Nullable Object> {}

    record L<T extends @Nullable Object>(T v) implements S<T> {}

    record LNull<T extends @Nullable Object>(@Nullable T v) {}

    record LMonotonic<T extends @Nullable Object>(@MonotonicNonNull T v) {}

    record Box<T extends @Nullable Object>(L<T> l) {}

    static <U extends @Nullable Object> U explicitArgs(S<? extends U> s) {
        if (s instanceof L<? extends U>(var v)) {
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U explicitType(S<? extends U> s) {
        if (s instanceof L<? extends U>(U v)) {
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U inferredArgs(S<? extends U> s) {
        if (s instanceof L(var v)) {
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U typePattern(S<? extends U> s) {
        if (s instanceof L<? extends U> l) {
            return l.v();
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U inSwitch(S<? extends U> s) {
        return switch (s) {
            case L(var v) -> v;
            default -> throw new AssertionError();
        };
    }

    static <U extends @Nullable Object> U nested(Box<? extends U> b) {
        if (b instanceof Box<? extends U>(L<? extends U>(var v))) {
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> void dereference(S<? extends U> s) {
        if (s instanceof L<? extends U>(var v)) {
            // :: error: (dereference.of.nullable)
            v.toString();
        }
        switch (s) {
            // :: error: (dereference.of.nullable)
            case L(var v) -> v.toString();
            default -> {}
        }
    }

    static <U extends @Nullable Object> void nonNullBound(S<? extends @NonNull U> s) {
        switch (s) {
            case L(var v) -> v.toString();
            default -> {}
        }
    }

    static void nullableString(S<? extends @Nullable String> s) {
        switch (s) {
            // :: error: (dereference.of.nullable)
            case L(var v) -> v.length();
            default -> {}
        }
    }

    static <U extends @Nullable Object> @NonNull U toNonNull(S<? extends U> s) {
        if (s instanceof L(var v)) {
            // :: error: (return.type.incompatible)
            return v;
        }
        throw new AssertionError();
    }

    // `@Nullable U` is not a subtype of `U`, so the variable has the type `@Nullable U`.
    static <U extends Object> void nullableBound(S<? extends @Nullable U> s) {
        if (s instanceof L(var v) && v != null) {
            v.toString();
        }
        if (s instanceof L(var v)) {
            // :: error: (dereference.of.nullable)
            v.toString();
        }
    }

    static <T extends @Nullable Object> T sameVariable(L<T> l) {
        if (l instanceof L<T>(T t)) {
            return t;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U nullableBoundReturn(S<? extends @Nullable U> s) {
        if (s instanceof L(var v)) {
            // :: error: (return.type.incompatible)
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object, V extends U> U subTypeVariable(S<? extends V> s) {
        if (s instanceof L<? extends V>(U v)) {
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object, V extends @Nullable U> U subTypeVariableNullable(L<V> l) {
        if (l instanceof L<V>(U v)) {
            // :: error: (return.type.incompatible)
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U explicitNullableComponent(LNull<? extends U> l) {
        if (l instanceof LNull(var v)) {
            // :: error: (return.type.incompatible)
            return v;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U monotonicComponent(LMonotonic<? extends U> l) {
        if (l instanceof LMonotonic(var v)) {
            // :: error: (return.type.incompatible)
            return v;
        }
        throw new AssertionError();
    }
}
