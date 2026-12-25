// @below-java17-jdk-skip-test

// Tests a switch expression that is passed to a parameter with a union type. Each result expression
// that is not a subtype of the union type is reported once: at the result expression if the
// qualifier of a type argument is wrong, and otherwise at the switch expression.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

class UnionSwitchExpression {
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

    static class Compatible extends RuntimeException implements Source<String> {
        @Override
        public String get() {
            return "";
        }
    }

    static class Incompatible extends RuntimeException implements Source<@Nullable String> {
        @Override
        public @Nullable String get() {
            return null;
        }
    }

    static <T> List<T> list(T t) {
        return new ArrayList<>();
    }

    void switchExpression(int i, @Nullable A n) {
        try {
            switchExpression(i, n);
        } catch (A | B e) {
            var l = list(e);
            l.add(
                    switch (i) {
                        case 0 -> new A();
                        case 1 -> e;
                        default -> new Compatible();
                    });
            l.add(
                    switch (i) {
                        case 0 -> new A();
                        // :: error: (switch.expression.type.incompatible)
                        default -> new Incompatible();
                    });
            l.add(
                    switch (i) {
                        case 0:
                            yield new A();
                        default:
                            {
                                // :: error: (switch.expression.type.incompatible)
                                yield new Incompatible();
                            }
                    });
            l.add(
                    // :: error: (argument.type.incompatible)
                    switch (i) {
                        case 0 -> n;
                        default -> new A();
                    });
            l.add(
                    // :: error: (argument.type.incompatible)
                    switch (i) {
                        case 0 -> null;
                        // :: error: (switch.expression.type.incompatible)
                        default -> new Incompatible();
                    });
        }
    }

    void nested(int i, boolean b) {
        try {
            nested(i, b);
        } catch (A | B e) {
            var l = list(e);
            l.add(
                    switch (i) {
                        case 0 -> b ? new A() : new Compatible();
                        default -> b ? e : new B();
                    });
            l.add(
                    switch (i) {
                        // :: error: (switch.expression.type.incompatible)
                        case 0 -> b ? new A() : new Incompatible();
                        default -> new A();
                    });
            l.add(
                    b
                            ? new A()
                            : switch (i) {
                                case 0 -> new A();
                                // :: error: (switch.expression.type.incompatible)
                                default -> new Incompatible();
                            });
            l.add(
                    switch (i) {
                        case 0 ->
                                switch (i + 1) {
                                    // :: error: (switch.expression.type.incompatible)
                                    case 1 -> new Incompatible();
                                    default -> e;
                                };
                        default -> new A();
                    });
            // :: error: (argument.type.incompatible)
            l.add(b ? new A() : (b ? new Incompatible() : e));
        }
    }

    void lambdaResult(int i) {
        try {
            lambdaResult(i);
        } catch (A | B e) {
            list(e).replaceAll(x ->
                    switch (i) {
                        case 0 -> x;
                        // :: error: (switch.expression.type.incompatible)
                        default -> new Incompatible();
                    });
        }
    }
}
