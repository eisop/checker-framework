// A superclass named through a class that is declared later in the same file, as A.Inner, is raw in
// javac, so its members have their erased types.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2751 {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V v) {
            f = v;
        }

        class Inner {
            V get() {
                return f;
            }
        }
    }

    static class Y extends A.Inner {
        Y(A a) {
            a.super();
        }

        int t() {
            // :: error: (dereference.of.nullable)
            return get().hashCode();
        }
    }

    static class A extends Outer<@Nullable String> {
        A() {
            super(null);
        }
    }
}
