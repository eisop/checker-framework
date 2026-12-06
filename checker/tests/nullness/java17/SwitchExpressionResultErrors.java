// @below-java17-jdk-skip-test

// An error for a switch expression is reported at the result expression that causes it, as for
// a conditional expression.

import org.checkerframework.checker.nullness.qual.Nullable;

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
}
