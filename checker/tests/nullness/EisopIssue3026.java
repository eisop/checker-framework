// @below-java10-jdk-skip-test

// Tests comparisons of union types, which are the types of multi-catch parameters. They can be
// inferred as type arguments.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

import java.util.ArrayList;
import java.util.List;

class EisopIssue3026 {
    static class E1 extends RuntimeException {}

    static class E2 extends RuntimeException {}

    static class E3 extends RuntimeException {}

    static <T> List<T> single(T t) {
        List<T> result = new ArrayList<>();
        result.add(t);
        return result;
    }

    static <T> List<@Nullable T> withNull(T t) {
        List<@Nullable T> result = new ArrayList<>();
        result.add(null);
        return result;
    }

    static <T> @Nullable T nullable(T t) {
        return null;
    }

    static <T> @PolyNull T poly(T t, @PolyNull Object o) {
        throw new Error();
    }

    static void use(RuntimeException e) {}

    void typeArguments() {
        try {
            typeArguments();
        } catch (E1 | E2 e) {
            var nonNull = single(e);
            var nonNull2 = single(e);
            var nullable = withNull(e);
            var nullable2 = withNull(e);
            nonNull = nonNull2;
            nullable = nullable2;
            // :: error: (assignment.type.incompatible)
            nonNull = nullable2;
            // :: error: (assignment.type.incompatible)
            nullable = nonNull2;
        }
    }

    // javac considers the type arguments to be the same type in each of these assignments.
    void otherAlternatives() {
        try {
            otherAlternatives();
        } catch (E1 | E2 e) {
            var list = single(e);
            var nullableList = withNull(e);
            try {
                otherAlternatives();
            } catch (E2 | E1 reordered) {
                var other = single(reordered);
                list = other;
                // :: error: (assignment.type.incompatible)
                nullableList = other;
            }
            try {
                otherAlternatives();
            } catch (E3 | E1 different) {
                var other = single(different);
                list = other;
                // :: error: (assignment.type.incompatible)
                nullableList = other;
            }
            try {
                otherAlternatives();
            } catch (E1 | E2 | E3 more) {
                var other = single(more);
                list = other;
                // :: error: (assignment.type.incompatible)
                nullableList = other;
            }
        }
    }

    void subtypes() {
        try {
            subtypes();
        } catch (E1 | E2 e) {
            use(e);
            use(single(e).get(0));
            // :: error: (argument.type.incompatible)
            use(nullable(e));
            // :: error: (argument.type.incompatible)
            use(withNull(e).get(0));
            use(poly(e, "not null"));
            // :: error: (argument.type.incompatible)
            use(poly(e, null));
        }
    }
}
