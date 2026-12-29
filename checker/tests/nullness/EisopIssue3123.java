// @below-java10-jdk-skip-test

// Two type arguments that are union types are the same type only if the least upper bounds of their
// alternatives are, including the qualifiers on the type arguments of their supertypes.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

class EisopIssue3123 {
    interface Source<T extends @Nullable Object> {
        T get();
    }

    static class A extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class B extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class C extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class N1 extends RuntimeException implements Source<@Nullable String> {
        @Override
        public @Nullable String get() {
            return null;
        }
    }

    static class N2 extends RuntimeException implements Source<@Nullable String> {
        @Override
        public @Nullable String get() {
            return null;
        }
    }

    static class E1 extends RuntimeException {}

    static class E2 extends RuntimeException {}

    static class E3 extends RuntimeException {}

    static <T> List<T> list(T t) {
        List<T> result = new ArrayList<>();
        result.add(t);
        return result;
    }

    void incompatible() {
        try {
            incompatible();
        } catch (A | B e) {
            var list = list(e);
            try {
                incompatible();
            } catch (N1 | N2 f) {
                // :: error: (type.arguments.not.inferred)
                list = list(f);
                var other = list(f);
                // :: error: (assignment.type.incompatible)
                list = other;
                list.get(0).get().length();
            }
        }
    }

    void compatible() {
        try {
            compatible();
        } catch (A | B e) {
            var list = list(e);
            try {
                compatible();
            } catch (B | C f) {
                var other = list(f);
                list = other;
            }
        }
    }

    void noTypeArguments() {
        try {
            noTypeArguments();
        } catch (E1 | E2 e) {
            var list = list(e);
            try {
                noTypeArguments();
            } catch (E2 | E3 f) {
                var other = list(f);
                list = other;
            }
        }
    }
}
