// @below-java10-jdk-skip-test `var` is Java 10 syntax.

// Assigning a @Unique reference to a variable declared using `var` leaks it, as it does for a
// variable with an explicit type.

import org.checkerframework.common.aliasing.qual.Unique;

public class EisopIssue3040 {
    void local(@Unique Object u) {
        // :: error: (unique.leaked)
        var y = u;
        // :: error: (unique.leaked)
        Object z = u;
    }

    void conditional(@Unique Object u, @Unique Object v, boolean b, boolean c) {
        // :: error: (unique.leaked)
        var x = b ? u : new Object();
        // :: error: (unique.leaked)
        var y = b ? new Object() : c ? v : null;
    }

    void bothBranches(@Unique Object u, @Unique Object v, boolean b) {
        var x =
                b
                        // :: error: (unique.leaked)
                        ? u
                        // :: error: (unique.leaked)
                        : v;
    }

    void freshConditional(boolean b) {
        var x = b ? new Object() : new Object();
    }

    void fresh() {
        var y = new Object();
        Object z = new Object();
    }

    static class UniqueCtor {
        @Unique UniqueCtor() {
            // :: error: (unique.leaked)
            var self = this;
        }

        @Unique UniqueCtor(boolean b) {
            // :: error: (unique.leaked)
            var self = b ? this : null;
        }
    }
}
