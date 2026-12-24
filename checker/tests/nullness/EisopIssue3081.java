// Tests type argument inference for a method invocation whose argument is another generic method
// invocation with an annotated use of its type variable as return type.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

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
        // :: error: (type.arguments.not.inferred)
        idNonNull(nullable(s));
        // :: error: (type.arguments.not.inferred)
        List<String> l2 = list(nullable(s));
    }

    void nonNullUse(@Nullable String n, String s) {
        nonNull(id(nullable(s))).toString();
        // :: error: (dereference.of.nullable)
        id(nullable(nonNull(n))).toString();
    }
}
