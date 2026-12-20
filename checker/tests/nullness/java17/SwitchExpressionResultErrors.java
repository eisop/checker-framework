// @below-java17-jdk-skip-test

// An error for a switch expression is reported at the result expression that causes it, as for
// a conditional expression.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class SwitchExpressionResultErrors {
    String f = "";

    void assignment(int k) {
        f =
                switch (k) {
                    // :: error: (assignment.type.incompatible)
                    case 1 -> null;
                    default -> "a";
                };
    }

    void assignmentNested(int k, boolean c) {
        f =
                switch (k) {
                    // :: error: (assignment.type.incompatible)
                    case 1 -> c ? "a" : null;
                    default -> "a";
                };
    }

    void assignmentConditional(boolean c) {
        // :: error: (assignment.type.incompatible)
        f = c ? null : "a";
    }

    int unboxing(int k, @Nullable Integer i, Integer j) {
        return 1
                + switch (k) {
                    case 1 -> j;
                    // :: error: (unboxing.of.nullable)
                    default -> i;
                };
    }

    int unboxingResults(int k, @Nullable Integer i, @Nullable Integer j) {
        return 1
                + switch (k) {
                    // :: error: (unboxing.of.nullable)
                    case 1 -> j;
                    // :: error: (unboxing.of.nullable)
                    default -> i;
                };
    }

    int unboxingConditional(boolean c, @Nullable Integer i, Integer j) {
        // :: error: (unboxing.of.nullable)
        return 1 + (c ? j : i);
    }

    void assignmentNestedSwitch(int k, int q) {
        f =
                switch (k) {
                    case 1 ->
                            switch (q) {
                                // :: error: (assignment.type.incompatible)
                                case 1 -> null;
                                default -> "a";
                            };
                    default -> "a";
                };
    }

    void assignmentYield(int k, int q, @Nullable String n) {
        f =
                switch (k) {
                    case 1 -> {
                        switch (q) {
                            case 1:
                                break;
                            default:
                                break;
                        }
                        // :: error: (assignment.type.incompatible)
                        yield n;
                    }
                    default -> "a";
                };
    }

    void assignmentParenthesized(int k) {
        // A parenthesized switch expression is checked as a whole.
        f =
                // :: error: (assignment.type.incompatible)
                (switch (k) {
                    case 1 -> null;
                    default -> "a";
                });
    }

    int unboxingNested(int k, int q, @Nullable Integer i, Integer j) {
        return 1
                + switch (k) {
                    case 1 ->
                            switch (q) {
                                // :: error: (unboxing.of.nullable)
                                case 1 -> i;
                                default -> j;
                            };
                    case 2 -> {
                        if (q == 2) {
                            // :: error: (unboxing.of.nullable)
                            yield i;
                        }
                        yield j;
                    }
                    default -> j;
                };
    }

    void switching(int k, @Nullable Integer i, Integer j) {
        switch (switch (k) {
            // :: error: (switching.nullable)
            case 1 -> i;
            default -> j;
        }) {
            case 1:
                break;
            default:
                break;
        }
    }

    void iterating(int k, @Nullable List<String> l, List<String> g) {
        for (String s :
                switch (k) {
                    // :: error: (iterating.over.nullable)
                    case 1 -> l;
                    default -> g;
                }) {}
    }
}
