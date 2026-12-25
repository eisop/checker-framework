// @below-java17-jdk-skip-test

// Parentheses, casts, and conditional and switch expressions around a @Unique reference do not hide
// that storing it leaks it.

import org.checkerframework.common.aliasing.qual.LeakedToResult;
import org.checkerframework.common.aliasing.qual.NonLeaked;
import org.checkerframework.common.aliasing.qual.Unique;

public class EisopIssue3073 {
    static void sink(Object o) {}

    static void nonLeaked(@NonLeaked Object o) {}

    static void leakedToResult(@LeakedToResult Object o) {}

    static class Box {
        Box(Object o) {}
    }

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

    @Unique static class Data {
        @Unique Data() {}
    }

    static @Unique Object fresh() {
        return new Object();
    }

    void castToUnique(Object o, boolean b) {
        // :: error: (unique.leaked) :: warning: (cast.unsafe)
        Object x = (Data) o;
        // :: error: (unique.leaked) :: warning: (cast.unsafe)
        Object y = (Object) (Data) o;
        // :: error: (unique.leaked) :: warning: (cast.unsafe)
        Object z = (b ? null : (@Unique Object) o);
        // :: error: (unique.leaked) :: warning: (cast.unsafe)
        sink((Data) (b ? o : new Data()));
        Object v = (Data) new Data();
        Object w = (Data) fresh();
        sink((Data) null);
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

    void arguments(@Unique Object u, boolean b) {
        // :: error: (unique.leaked)
        sink(b ? u : new Object());
        // :: error: (unique.leaked)
        sink((Object) (b ? new Object() : u));
        // :: error: (unique.leaked)
        new Box((b ? u : new Object()));
        nonLeaked((Object) (b ? u : new Object()));
        leakedToResult((b ? u : new Object()));
        sink((b ? new Object() : (Object) new Object()));
    }

    void switchArgument(@Unique Object u, int k) {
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
    }

    void arrayInitializers(@Unique Object u, boolean b) {
        // :: error: (unique.leaked)
        Object[] a = {b ? u : new Object()};
        // :: error: (unique.leaked)
        Object[] c = new Object[] {new Object(), (b ? new Object() : (u))};
    }

    void thrown(@Unique RuntimeException u, RuntimeException o, int k, boolean b) {
        if (k == 0) {
            // :: error: (unique.leaked)
            throw (RuntimeException) u;
        }
        if (k == 1) {
            // :: error: (unique.leaked)
            throw b ? u : o;
        }
        throw (b ? o : (RuntimeException) o);
    }

    @Unique EisopIssue3073(int i) {
        // :: error: (unique.leaked)
        sink((this));
    }

    @Unique EisopIssue3073(boolean b) {
        // :: error: (unique.leaked)
        sink(b ? new Object() : (Object) this);
        // :: error: (unique.leaked)
        Object[] a = {this};
    }

    @Unique EisopIssue3073(String s) {
        nonLeaked((this));
    }
}
