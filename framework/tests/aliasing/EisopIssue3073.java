// @below-java17-jdk-skip-test

// Parentheses and casts around a @Unique reference do not hide that assigning it leaks it.

import org.checkerframework.common.aliasing.qual.Unique;

public class EisopIssue3073 {
    void sink(Object o) {}

    void cast(@Unique Object u) {
        // :: error: (unique.leaked)
        Object x = (Object) u;
        Object y;
        // :: error: (unique.leaked)
        y = (Object) u;
        // :: error: (unique.leaked)
        var z = (Object) u;
        // :: error: (unique.leaked)
        sink((Object) u);
        // :: error: (unique.leaked)
        Object[] a = {(Object) u};
    }

    void parenthesized(@Unique Object u, @Unique Object v, boolean b, int k) {
        // :: error: (unique.leaked) :: error: (unique.leaked)
        Object x = (b ? u : v);
        // :: error: (unique.leaked)
        Object y = ((Object) (b ? (u) : new Object()));
        Object z =
                (switch (k) {
                    // :: error: (unique.leaked)
                    case 1 -> u;
                    // :: error: (unique.leaked)
                    default -> v;
                });
        // :: error: (unique.leaked) :: error: (unique.leaked)
        var w = (b ? u : v);
    }

    void fresh(boolean b) {
        Object x = (Object) new Object();
        Object y = (new Object());
        Object z = (b ? new Object() : new Object());
    }

    @Unique EisopIssue3073() {
        // :: error: (unique.leaked)
        Object self = (this);
        // :: error: (unique.leaked)
        Object self2 = (Object) this;
    }

    void nestedConditional(@Unique Object u, boolean b, boolean c) {
        Object x =
                (b
                        ? c
                                // :: error: (unique.leaked)
                                ? u
                                : new Object()
                        : new Object());
        // :: error: (unique.leaked)
        Object y = (Object) (b ? new Object() : c ? new Object() : u);
        // :: error: (unique.leaked)
        var z = (b ? new Object() : c ? new Object() : u);
    }
}
