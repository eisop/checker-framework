// @below-java17-jdk-skip-test

// The unboxing of a possibly-null result expression of a switch expression is reported with the key
// for the switch expression: condition.nullable if it is a condition, as for a conditional
// expression.

import org.checkerframework.checker.nullness.qual.Nullable;

public class SwitchExpressionResultUnboxingKey {
    void condition(int k, @Nullable Boolean b, Boolean t) {
        if (switch (k) {
            // :: error: (condition.nullable)
            case 1 -> b;
            default -> t;
        }) {}
        while (switch (k) {
            // :: error: (condition.nullable)
            case 1 -> (b);
            default -> t;
        }) {}
    }

    void conditional(boolean c, @Nullable Boolean b, Boolean t) {
        // :: error: (condition.nullable)
        if (c ? b : t) {}
    }

    void nested(int k, int q, @Nullable Boolean b, Boolean t) {
        if (switch (k) {
            case 1 ->
                    switch (q) {
                        // :: error: (condition.nullable)
                        case 1 -> b;
                        default -> t;
                    };
            default -> t;
        }) {}
    }

}
