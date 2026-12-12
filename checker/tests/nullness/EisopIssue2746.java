// A generic member class named through a simple-name qualifier, as Inner.Deep<Integer>, has the
// enclosing type that javac computes, Outer<V>.Inner, not the raw Outer, so V is substituted.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2746 {
    static class Outer<V extends @Nullable Object> {
        V field;

        Outer(V v) {
            field = v;
        }

        class Inner {
            class Deep<W> {
                V dv = field;

                void set(V v) {}
            }
        }

        void inOuter(Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            d.dv.toString();
            d.set(field);
            // :: error: (argument.type.incompatible)
            d.set(null);
        }
    }

    static class GenericSub<T extends @Nullable Object> extends Outer<T> {
        GenericSub(T t) {
            super(t);
        }

        void use(Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            d.dv.toString();
            // :: error: (argument.type.incompatible)
            d.set(null);
            T t = d.dv;
        }
    }

    static class NonNullSub extends Outer<String> {
        NonNullSub() {
            super("");
        }

        void use(Inner.Deep<Integer> d) {
            d.dv.length();
            // :: error: (argument.type.incompatible)
            d.set(null);
        }
    }
}
