// @below-java17-jdk-skip-test

// A result expression of a switch expression that is an argument of a generic method is inferred
// together with that method, against its target type.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2395 {

    static <T> T id(T t) {
        return t;
    }

    static <E> List<E> list() {
        return new ArrayList<>();
    }

    static List<@Nullable String> nullables() {
        return new ArrayList<>();
    }

    void arrow(int k) {
        List<@Nullable String> l =
                id(
                        switch (k) {
                            case 1 -> new ArrayList<>();
                            default -> list();
                        });
        l.add(null);
    }

    void arrowMismatch(int k) {
        List<@NonNull String> l =
                // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
                id(
                        switch (k) {
                            case 1 -> new ArrayList<>();
                            default -> nullables();
                        });
    }

    void yieldInBlock(int k) {
        List<@Nullable String> l =
                id(
                        switch (k) {
                            case 1 -> {
                                if (k > 2) {
                                    yield new ArrayList<>();
                                }
                                yield list();
                            }
                            default -> new ArrayList<>();
                        });
        l.add(null);
    }

    void yieldInStatementGroup(int k) {
        List<@Nullable String> l =
                id(
                        switch (k) {
                            case 1:
                                yield new ArrayList<>();
                            default:
                                yield list();
                        });
        l.add(null);
    }

    void lambdaInNestedSwitchStatement(int k, int j) {
        Function<String, Integer> f =
                id(
                        switch (k) {
                            default -> {
                                switch (j) {
                                    case 1:
                                        yield s -> s.length();
                                    default:
                                        // :: error: (return.type.incompatible)
                                        yield s -> null;
                                }
                            }
                        });
    }

    void constructorReference(int k, boolean b) {
        Supplier<List<String>> s1 =
                id(
                        switch (k) {
                            case 1 -> ArrayList::new;
                            default -> () -> list();
                        });
        Supplier<List<String>> s2 = id(b ? ArrayList::new : () -> list());
    }
}
