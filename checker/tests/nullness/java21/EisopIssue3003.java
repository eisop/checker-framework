// @below-java21-jdk-skip-test

// Test case for EISOP issue #3003:
// https://github.com/eisop/checker-framework/issues/3003

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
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

    // The inner pattern is matched against the capture of a wildcard.
    static void nullableNestedWildcard(L<? extends S<@Nullable String>> l) {
        if (l instanceof L(L(var v))) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static <U extends S<@Nullable String>> void nullableTypeVariable(U s) {
        if (s instanceof L(var v)) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static <U extends Object & S<@Nullable String>> void nullableIntersection(U s) {
        if (s instanceof L(var v)) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static <U extends S<String>> void nonNullTypeVariable(U s) {
        if (s instanceof L(var v)) {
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

    interface Q<T extends @Nullable Object> {}

    record N<T extends @NonNull Number>(T v) implements Q<T> {}

    record NullableN<T extends @Nullable Number>(T v) implements Q<T> {}

    // javac infers N<? extends Number>, which the wildcard of Q does not describe.
    static int wideWildcard(Q<?> q) {
        return q instanceof N(var v) ? v.intValue() : 0;
    }

    // The type argument of N is within the non-null bound of its type parameter.
    static int nonNullBound(Q<? extends @Nullable Integer> q) {
        return q instanceof N(var v) ? v.intValue() : 0;
    }

    static int nullableBound(Q<? extends @Nullable Integer> q) {
        // :: error: (dereference.of.nullable)
        return q instanceof NullableN(var v) ? v.intValue() : 0;
    }

    @SuppressWarnings("rawtypes")
    static int raw(Q q) {
        return q instanceof N(var v) ? v.intValue() : 0;
    }

    record Both<T extends CharSequence & Serializable>(T v) implements Q<T> {}

    static Serializable intersectionBound(Q<? extends CharSequence> q) {
        if (q instanceof Both(var v)) {
            return v;
        }
        throw new AssertionError();
    }

    record G<T extends Comparable<String>>(T v) implements Q<T> {}

    static int parameterizedBound(Q<? extends Comparable<?>> q) {
        return q instanceof G(var v) ? v.compareTo("x") : 0;
    }

    interface Two<A extends @Nullable Object, B extends @Nullable Object> {}

    record Twice<T extends @Nullable Object>(T v) implements Two<T, T> {}

    // T is within both bounds, whatever their order.
    static void repeatedNonNullFirst(Two<? extends @NonNull Object, ? extends @Nullable Object> t) {
        if (t instanceof Twice(var v)) {
            v.toString();
        }
    }

    static void repeatedNonNullSecond(
            Two<? extends @Nullable Object, ? extends @NonNull Object> t) {
        if (t instanceof Twice(var v)) {
            v.toString();
        }
    }

    static void repeatedNullable(Two<? extends @Nullable Object, ? extends @Nullable Object> t) {
        if (t instanceof Twice(var v)) {
            // :: error: (dereference.of.nullable)
            v.toString();
        }
    }

    // The bound of the wildcard is a type variable that may be nullable.
    static <U extends @Nullable Object> void typeVariableBound(Q<? extends U> q) {
        if (q instanceof Wrap(var v)) {
            // :: error: (dereference.of.nullable)
            v.toString();
        }
    }

    record Wrap<T extends @Nullable Object>(T v) implements Q<T> {}

    sealed interface Opt<T extends @Nullable Object> permits Some, None {}

    record Some<T extends Object>(T v) implements Opt<T> {}

    record None<T extends @Nullable Object>() implements Opt<T> {}

    // No Some is an Opt<@Nullable String>, so v is non-null.
    static int outsideBound(Opt<@Nullable String> o) {
        return switch (o) {
            case Some(var v) -> v.length();
            case None() -> 0;
        };
    }

    interface IA<T extends @Nullable Object> {}

    interface IB<T extends @Nullable Object> {}

    record Duo<T extends @Nullable Object>(T v) implements IA<T>, IB<T> {}

    // T is within the bounds from both bounds of the intersection, whatever their order.
    static <U extends IA<? extends @Nullable String> & IB<? extends @NonNull String>>
            void intersectionNonNullSecond(U u) {
        if (u instanceof Duo(var v)) {
            v.length();
        }
    }

    static <U extends IB<? extends @NonNull String> & IA<? extends @Nullable String>>
            void intersectionNonNullFirst(U u) {
        if (u instanceof Duo(var v)) {
            v.length();
        }
    }

    static <U extends IA<? extends @Nullable String> & IB<? extends @Nullable String>>
            void intersectionNullable(U u) {
        if (u instanceof Duo(var v)) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    static class Outer<T extends @Nullable Object> {
        class Inner {
            T get() {
                throw new AssertionError();
            }
        }
    }

    // The bounds differ in the qualifiers of their enclosing types, so javac's type is kept.
    static <
                    U extends
                            IA<? extends Outer<? extends @Nullable String>.Inner>
                                    & IB<? extends Outer<? extends @NonNull String>.Inner>>
            void enclosingNonNullSecond(U u) {
        if (u instanceof Duo(var v)) {
            v.get().length();
        }
    }

    static <
                    U extends
                            IB<? extends Outer<? extends @NonNull String>.Inner>
                                    & IA<? extends Outer<? extends @Nullable String>.Inner>>
            void enclosingNonNullFirst(U u) {
        if (u instanceof Duo(var v)) {
            v.get().length();
        }
    }

    record NBox<T extends IA<? extends @Nullable String>>(T v) {}

    // The matched type of the inner pattern is the capture of ? extends U, whose bound is
    // U & IA<? extends @Nullable String>; the bound of U makes v non-null.
    static <U extends IB<? extends @NonNull String>> void typeVariableInIntersection(
            NBox<? extends U> b) {
        if (b instanceof NBox(Duo(var v))) {
            v.length();
        }
    }

    static <U extends IB<? extends @Nullable String>> void nullableTypeVariableInIntersection(
            NBox<? extends U> b) {
        if (b instanceof NBox(Duo(var v))) {
            // :: error: (dereference.of.nullable)
            v.length();
        }
    }

    record ListBound<T extends List<String>>(T v) implements Q<T> {}

    // No ListBound is a Q<List<@Nullable String>>, so v.get(0) is non-null.
    static void outsideBoundNested(Q<List<@Nullable String>> q) {
        if (q instanceof ListBound(var v)) {
            v.get(0).length();
        }
    }
}
