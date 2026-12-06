// @below-java17-jdk-skip-test

// Each result expression of a poly switch expression is checked against the target type, so a
// lambda result gets the target type.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2733Switch {
    static <E> List<E> list() {
        return new ArrayList<>();
    }

    static List<String> nonNulls() {
        return new ArrayList<>();
    }

    static void take(Supplier<List<@Nullable String>> s) {}

    void assignment(int k) {
        Supplier<List<@Nullable String>> s =
                switch (k) {
                    case 1 -> () -> list();
                    default -> ArrayList::new;
                };
    }

    void argument(int k) {
        take(
                switch (k) {
                    case 1 -> () -> list();
                    default -> {
                        yield () -> list();
                    }
                });
    }

    Supplier<List<@Nullable String>> returned(int k) {
        return switch (k) {
            case 1 -> () -> list();
            default -> ArrayList::new;
        };
    }

    void wrongResult(int k, Supplier<List<String>> nonNull) {
        take(
                switch (k) {
                    case 1 -> () -> list();
                    // :: error: (argument.type.incompatible)
                    default -> nonNull;
                });
    }

    void wrongLambda(int k) {
        take(
                switch (k) {
                    // :: error: (return.type.incompatible)
                    case 1 -> () -> nonNulls();
                    default -> () -> list();
                });
    }

    void nested(boolean b, int k) {
        take(
                b
                        ? switch (k) {
                            case 1 -> () -> list();
                            default -> ArrayList::new;
                        }
                        : () -> list());
        take(
                switch (k) {
                    case 1 -> b ? () -> list() : ArrayList::new;
                    default -> () -> list();
                });
    }

    void wrongNonFunctionalResult(int k, Supplier<List<String>> nn) {
        Supplier<List<@Nullable String>> s =
                switch (k) {
                    // :: error: (assignment.type.incompatible)
                    case 1 -> nn;
                    default -> () -> list();
                };
        take(
                switch (k) {
                    case 3 ->
                            switch (k) {
                                // :: error: (argument.type.incompatible)
                                case 5 -> nn;
                                default -> () -> list();
                            };
                    default -> () -> list();
                });
    }
}
