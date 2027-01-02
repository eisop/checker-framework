// @below-java17-jdk-skip-test

// A @Unique reference that is a result expression of an assigned switch expression is leaked, as
// for a conditional expression.

import org.checkerframework.common.aliasing.qual.Unique;

public class SwitchExpressionLeak {
    Object f = new Object();

    void leak(int k) {
        @Unique Object u = new Object();
        @Unique Object v = new Object();
        Object o =
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> u;
                    // :: error: (unique.leaked)
                    default -> v;
                };
    }

    void leakVar(@Unique Object u, @Unique Object v, int k) {
        var o =
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> u;
                    // :: error: (unique.leaked)
                    default -> v;
                };
    }

    void leakConditional(boolean c) {
        @Unique Object u = new Object();
        // :: error: (unique.leaked)
        Object o = c ? u : new Object();
    }

    @Unique SwitchExpressionLeak(int k) {
        f =
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> this;
                    default -> new Object();
                };
    }
}
