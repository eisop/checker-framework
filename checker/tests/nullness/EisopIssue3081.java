// Tests type argument inference for a method invocation whose argument is another generic method
// invocation with an annotated use of its type variable as return type.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

class EisopIssue3081 {
    static <T> @Nullable T nullable(T t) {
        return null;
    }

    static <T extends @Nullable Object> @NonNull T nonNull(T t) {
        throw new Error();
    }

    static <S extends @Nullable Object> S id(S s) {
        return s;
    }

    static <S extends Object> S idNonNull(S s) {
        return s;
    }

    static <S extends @Nullable Object> List<S> list(S s) {
        return new ArrayList<>();
    }

    static <A extends @Nullable Object, B extends A> A two(A a, B b) {
        return a;
    }

    static <T extends @Nullable Object> List<@Nullable T> nullableList(T t) {
        return new ArrayList<>();
    }

    static <T extends @Nullable Object> List<@NonNull T> nonNullList(T t) {
        return new ArrayList<>();
    }

    static <S extends @Nullable Object> S first(List<S> l) {
        return l.get(0);
    }

    static <S extends @Nullable Object> S firstOfSubtype(List<? extends S> l) {
        return l.get(0);
    }

    static <T extends @Nullable Object> @PolyNull T poly(@PolyNull T t) {
        return t;
    }

    static <T extends @Nullable Object> List<@PolyNull T> polyList(List<@PolyNull T> l) {
        return l;
    }

    static <T extends @Nullable Object> @PolyNull T poly2(@PolyNull T t1, @PolyNull T t2) {
        return t1;
    }

    static <T extends @Nullable Object> void polySuper(List<? super @PolyNull T> l) {}

    static <T extends @Nullable Object> void polySuper2(
            List<? super @PolyNull T> l, @PolyNull T t) {}

    static void use(Object o) {}

    String field = "";

    void nullableUse(String s, boolean b) {
        id(nullable(s));
        @Nullable String s1 = id(nullable(s));
        @Nullable String s2 = id(id(nullable(s)));
        @Nullable String s3 = nullable(nullable(s));
        List<@Nullable String> l = list(nullable(s));
        // :: error: (dereference.of.nullable)
        id(nullable(s)).toString();
        // :: error: (dereference.of.nullable)
        id(id(nullable(s))).toString();
        // :: error: (dereference.of.nullable)
        nullable(nullable(s)).toString();
        // :: error: (dereference.of.nullable)
        id(b ? nullable(s) : s).toString();
        // :: error: (dereference.of.nullable)
        two(nullable(s), s).toString();
        // :: error: (dereference.of.nullable)
        list(nullable(s)).get(0).toString();
        // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
        use(id(nullable(s)));
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        field = id(nullable(s));
        // :: error: (type.argument.type.incompatible)
        idNonNull(nullable(s));
        // :: error: (type.arguments.not.inferred)
        List<String> l2 = list(nullable(s));
    }

    void nonNullUse(@Nullable String n, String s) {
        nonNull(id(nullable(s))).toString();
        // :: error: (dereference.of.nullable)
        id(nullable(nonNull(n))).toString();
    }

    // The qualifier of the argument of `nonNull` is irrelevant for its result.
    void nonNullResult(@Nullable String n) {
        id(nonNull(n)).toString();
        id(id(nonNull(n))).toString();
        id(nonNull(id(n))).toString();
        list(nonNull(n)).get(0).toString();
        List<String> l = list(nonNull(n));
        use(id(nonNull(n)));
        field = id(nonNull(n));
    }

    // The variable is equal to the annotated use, not only a supertype of it.
    void typeArgument(@Nullable String n, String s) {
        @Nullable String s1 = first(nullableList(s));
        // :: error: (dereference.of.nullable)
        first(nullableList(s)).toString();
        // :: error: (dereference.of.nullable)
        firstOfSubtype(nullableList(s)).toString();
        first(nonNullList(n)).toString();
        firstOfSubtype(nonNullList(n)).toString();
    }

    <V extends @Nullable Object> void typeVariable(V v, @NonNull V w) {
        @Nullable V v1 = id(nullable(w));
        // :: error: (dereference.of.nullable)
        id(nullable(w)).toString();
        id(nonNull(v)).toString();
    }

    void polymorphic(@Nullable String n, String s) {
        @Nullable String s1 = id(poly(n));
        id(poly(s)).toString();
        // :: error: (dereference.of.nullable)
        id(poly(n)).toString();
        // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
        use(id(poly(n)));
    }

    // The argument of a parameter with a polymorphic qualifier is a poly expression, whose type is
    // inferred together with the polymorphic qualifier.
    void nestedPolymorphic(@Nullable String n, String s, boolean b) {
        id(poly(id(s))).toString();
        id(poly(poly(s))).toString();
        id(poly(id(poly(id(s))))).toString();
        id(poly(b ? s : id(s))).toString();
        id(poly(nonNull(n))).toString();
        id(poly2(id(s), poly(s))).toString();
        id(poly(Objects.requireNonNull(s))).toString();
        use(id(poly(id(s))));
        field = id(poly(id(s)));

        // :: error: (dereference.of.nullable)
        id(poly(id(n))).toString();
        // :: error: (dereference.of.nullable)
        id(poly(poly(n))).toString();
        // :: error: (dereference.of.nullable)
        id(poly(b ? s : id(n))).toString();
        // :: error: (dereference.of.nullable)
        id(poly2(id(s), id(n))).toString();
        // :: error: (dereference.of.nullable)
        id(poly2(id(n), id(s))).toString();
        // :: error: (argument.type.incompatible) :: error: (type.arguments.not.inferred)
        use(id(poly(id(n))));
    }

    // The qualifier variable for `@PolyNull` has both lower and upper bounds.
    void polymorphicTypeArgument(List<String> l, List<@Nullable String> n, String s) {
        first(polyList(l)).toString();
        // :: error: (dereference.of.nullable)
        first(polyList(n)).toString();
        first(polyList(new ArrayList<>()));
        first(polyList(Arrays.asList(id(s), s))).toString();
        first(polyList(polyList(Arrays.asList(id(s), s)))).toString();
    }

    // Nothing but the return type determines the instantiation of `@PolyNull`.
    String polymorphicFromReturnType() {
        return first(polyList(new ArrayList<>()));
    }

    void polymorphicLowerBound(@Nullable String n, String s) {
        polySuper(new ArrayList<>());
        polySuper2(new ArrayList<>(), s);
        polySuper2(new ArrayList<>(), id(n));
    }
}
