// @below-java17-jdk-skip-test

// Like EisopIssue3073.java, for switch expressions and variables declared using `var`.

import org.checkerframework.common.aliasing.qual.LeakedToResult;
import org.checkerframework.common.aliasing.qual.NonLeaked;
import org.checkerframework.common.aliasing.qual.Unique;

public class EisopIssue3073Java17 {
    static void sink(Object o) {}

    static void nonLeaked(@NonLeaked Object o) {}

    static void leakedToResult(@LeakedToResult Object o) {}

    void var(@Unique Object u, @Unique Object v, boolean b, boolean c) {
        // :: error: (unique.leaked)
        var x = (Object) u;
        // :: error: (unique.leaked) :: error: (unique.leaked)
        var y = (b ? u : v);
        // :: error: (unique.leaked)
        var z = (b ? new Object() : c ? new Object() : u);
    }

    void assigned(@Unique Object u, @Unique Object v, int k) {
        Object x =
                (switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> u;
                    // :: error: (unique.leaked)
                    default -> v;
                });
    }

    void arguments(@Unique Object u, int k) {
        sink(
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> (u);
                    default -> new Object();
                });
        nonLeaked(
                switch (k) {
                    case 1 -> u;
                    default -> new Object();
                });
        leakedToResult(
                (Object)
                        switch (k) {
                            case 1 -> u;
                            default -> new Object();
                        });
    }

    @Unique EisopIssue3073Java17(int k) {
        sink(
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> (Object) this;
                    default -> new Object();
                });
    }

    void unboxed(@Unique Integer i, int k) {
        int x =
                switch (k) {
                    case 1 -> i;
                    default -> 0;
                };
        // The switch expression has type Object, so `i` is not unboxed.
        Object y =
                switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> i;
                    default -> 0;
                };
    }
}
