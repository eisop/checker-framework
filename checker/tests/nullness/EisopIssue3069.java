// Tests that annotating a union type, the type of a multi-catch parameter, also annotates its
// alternatives. See EisopIssue3069Java10.java for variables declared using `var`.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

class EisopIssue3069 {
    static class E1 extends RuntimeException {}

    static class E2 extends RuntimeException {}

    static <T> List<@Nullable T> withNull(T t) {
        List<@Nullable T> result = new ArrayList<>();
        result.add(null);
        return result;
    }

    static <T> @Nullable T nullable(T t) {
        return null;
    }

    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    static void use(RuntimeException x) {
        x.toString();
    }

    static void useNullable(@Nullable RuntimeException x) {}

    RuntimeException field = new E1();

    void substitution(boolean b) {
        try {
            substitution(b);
        } catch (E1 | E2 e) {
            use(e);
            use(id(e));
            useNullable(nullable(e));
            // :: error: (argument.type.incompatible)
            use(nullable(e));
            // :: error: (argument.type.incompatible)
            use(withNull(e).get(0));
            // :: error: (argument.type.incompatible)
            use(b ? e : nullable(e));
            // :: error: (dereference.of.nullable)
            nullable(e).toString();
            // :: error: (assignment.type.incompatible)
            field = nullable(e);
            // :: error: (return.type.incompatible)
            Supplier<RuntimeException> s = () -> nullable(e);
            Supplier<@Nullable RuntimeException> s2 = () -> nullable(e);
        }
    }

    void rethrow() {
        try {
            rethrow();
        } catch (E1 | E2 e) {
            // :: error: (throwing.nullable)
            throw nullable(e);
        }
    }

    static <T, R> R apply(T t, T u, Function<? super T, ? extends R> f) {
        return f.apply(t);
    }

    interface I {}

    static class E3 extends RuntimeException implements I {}

    static class E4 extends RuntimeException implements I {}

    static class E5 extends RuntimeException implements I {}

    // The type argument of the least upper bound of the arguments is an intersection type.
    void differentAlternatives() {
        try {
            differentAlternatives();
        } catch (E3 | E4 e) {
            try {
                differentAlternatives();
            } catch (E3 | E5 f) {
                use(apply(e, f, x -> x));
                // :: error: (argument.type.incompatible)
                use(apply(e, f, x -> nullable(x)));
                // :: error: (dereference.of.nullable)
                apply(nullable(e), f, x -> x).toString();
                // :: error: (dereference.of.nullable)
                apply(e, nullable(f), x -> x).toString();
            }
        }
    }
}
