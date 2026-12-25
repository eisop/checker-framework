// @below-java10-jdk-skip-test

// Like EisopIssue3069.java, for variables declared using `var`.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

class EisopIssue3069Java10 {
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

    // A RuntimeException is not a subclass of E1 or E2. javac accepts it as an element of the list,
    // because the type argument is the least upper bound of E1 and E2.
    void superclassOfAlternatives(RuntimeException r, @Nullable RuntimeException n) {
        try {
            superclassOfAlternatives(r, n);
        } catch (E1 | E2 e) {
            var l = list(e);
            l.add(e);
            l.add(r);
            // :: error: (argument.type.incompatible)
            l.add(n);
        }
    }

    static <T> List<T> list(T t) {
        return new ArrayList<>();
    }
}
