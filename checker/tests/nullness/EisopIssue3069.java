// @below-java10-jdk-skip-test

// Tests that annotating a union type, the type of a multi-catch parameter, also annotates its
// alternatives.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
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

    void refinement() {
        try {
            refinement();
        } catch (E1 | E2 e) {
            var x = nullable(e);
            // :: error: (argument.type.incompatible)
            use(x);
            var x2 = nullable(e);
            if (x2 != null) {
                use(x2);
                use(id(x2));
            }
            var x3 = nullable(e);
            // :: error: (dereference.of.nullable)
            x3.toString();
        }
    }

    void localVariable() {
        try {
            localVariable();
        } catch (E1 | E2 e) {
            var y = e;
            use(y);
            y = nullable(e);
            // :: error: (argument.type.incompatible)
            use(y);
            y = e;
            use(y);
            for (var z : withNull(e)) {
                // :: error: (argument.type.incompatible)
                use(z);
            }
            for (RuntimeException z : withNull(e)) {
                // :: error: (dereference.of.nullable)
                z.toString();
            }
            for (RuntimeException z : List.of(e)) {
                z.toString();
            }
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
}
