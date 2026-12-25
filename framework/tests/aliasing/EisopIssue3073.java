// Parentheses, casts, and conditional expressions around a @Unique reference do not hide that it is
// leaked. See EisopIssue3073Java17.java for switch expressions.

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

    static class NonLeakingBox {
        NonLeakingBox(@NonLeaked Object o) {}
    }

    static class LeakedToResultBox {
        LeakedToResultBox(@LeakedToResult Object o) {}
    }

    static void varargs(Object... o) {}

    static void nonLeakedElements(@NonLeaked Object... o) {}

    static void nonLeakedArray(Object @NonLeaked ... o) {}

    static void primitive(int i) {}

    void cast(@Unique Object u) {
        // :: error: (unique.leaked)
        Object x = (Object) u;
        Object y;
        // :: error: (unique.leaked)
        y = (Object) u;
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

    void parenthesized(@Unique Object u, @Unique Object v, boolean b) {
        // :: error: (unique.leaked) :: error: (unique.leaked)
        Object x = (b ? u : v);
        // :: error: (unique.leaked)
        Object y = ((Object) (b ? (u) : new Object()));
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

    @Unique EisopIssue3073(long l) {
        varargs();
        varargs("a", "b");
        // :: error: (unique.leaked)
        varargs((this));
        // :: error: (unique.leaked)
        varargs("a", (this));
        // :: error: (unique.leaked)
        varargs((Object) this, "b", "c");
        // :: error: (unique.leaked)
        varargs(new Object[] {"a", this});
        nonLeakedElements();
        nonLeakedElements((this));
        nonLeakedElements("a", (Object) this);
        // The array is not leaked, but its elements may be.
        // :: error: (unique.leaked)
        nonLeakedArray((this));
        // :: error: (unique.leaked)
        nonLeakedArray("a", this);
    }

    void varargsParameter(@Unique Object u) {
        // :: error: (unique.leaked)
        varargs("a", (Object) u);
        nonLeakedElements("a", (Object) u);
    }

    @Unique EisopIssue3073(char c, boolean b) {
        // :: error: (unique.leaked)
        new Box(this);
        // :: error: (unique.leaked)
        new Box((this));
        // :: error: (unique.leaked)
        new Box((Object) this);
        // :: error: (unique.leaked)
        new Box(b ? this : new Object());
        // :: error: (unique.leaked)
        new Box(this) {};
        new NonLeakingBox(this);
        new NonLeakingBox((Object) this);
        new NonLeakingBox(b ? this : new Object());
        new NonLeakingBox(this) {};
        new LeakedToResultBox((Object) this);
        // :: error: (unique.leaked)
        Object x = new LeakedToResultBox((Object) this);
    }

    // The result is not @Unique, so `this` may be leaked.
    EisopIssue3073(byte y) {
        new Box((Object) this);
        varargs("a", (this));
    }

    void unboxed(@Unique Integer i, @Unique Object o, @Unique Long l, boolean b) {
        int a = (int) i;
        int c = (int) o;
        int d = i;
        int e = b ? i : 0;
        int f;
        f = i;
        int[] g = {i, (int) o};
        int[][] h = {{i}};
        primitive(i);
        // The unboxed value is boxed again, which does not create an alias of the original object.
        Object j = (Object) (int) o;
        Object k = (Object) (@Unique Integer) (int) i;
        Object m = b ? i : 0;
        Object n = (Object) (b ? i : l);
        sink(b ? i : 0);
    }

    void notUnboxed(@Unique Integer i, boolean b) {
        // :: error: (unique.leaked)
        Object a = (Object) (Integer) i;
        // :: error: (unique.leaked)
        Integer c = b ? i : null;
        // :: error: (unique.leaked)
        Integer[] d = {i};
    }

    void freshArrays(@Unique Object u, boolean b) {
        Object a = (Object @Unique []) new Object[1];
        Object c = (Object) (Object @Unique []) new Object[] {new Object()};
        Object d = (Object @Unique []) (b ? new Object[1] : null);
        // :: error: (unique.leaked)
        Object e = (Object @Unique []) new Object[] {(Object) u};
        // :: error: (unique.leaked)
        Object[][] f = {{u}, {}};
    }

    // An enclosing instance is not the result of the constructor.
    class Inner<T> {
        @Unique Inner(boolean b) {
            Object x = EisopIssue3073.this;
            Object y = (Object) EisopIssue3073.this;
            sink(EisopIssue3073.this);
            new Box((Object) EisopIssue3073.this);

            // :: error: (unique.leaked)
            Object z = Inner.this;
            // :: error: (unique.leaked)
            sink((Object) Inner.this);
            // :: error: (unique.leaked)
            new Box(Inner.this);

            // :: error: (unique.leaked)
            Object v = b ? EisopIssue3073.this : this;
            // :: error: (unique.leaked)
            new Box(b ? EisopIssue3073.this : this);
            // :: error: (unique.leaked)
            sink(b ? Inner.this : EisopIssue3073.this);

            Object[] a =
                    new Object[] {
                        EisopIssue3073.this,
                        // :: error: (unique.leaked)
                        this,
                        (Object) EisopIssue3073.this,
                        // :: error: (unique.leaked)
                        (Object) Inner.this
                    };

            // :: error: (unique.leaked) :: warning: (cast.unsafe)
            Object w = (Object) (@Unique Object) EisopIssue3073.this;
        }

        @Unique Inner(int i) {
            new Object() {
                // The object of the anonymous class.
                Object x = this;
                // :: error: (unique.leaked)
                Object y = Inner.this;
            };
            Runnable r =
                    () -> {
                        Object x = EisopIssue3073.this;
                        // :: error: (unique.leaked)
                        Object y = this;
                    };
        }

        class Innermost {
            @Unique Innermost() {
                Object x = Inner.this;
                // :: error: (unique.leaked)
                Object y = Innermost.this;
            }
        }
    }

    // The enclosing instance has a @Unique type.
    @Unique static class UniqueOuter {
        @Unique UniqueOuter() {}

        class Inner {
            @Unique Inner() {
                // :: error: (unique.leaked)
                new Box((Object) UniqueOuter.this);
            }
        }
    }
}
