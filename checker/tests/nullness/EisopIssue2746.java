// A member class named through a simple-name qualifier, as Inner.Deep<Integer>, or by its simple
// name in a subclass, as Inner, has the enclosing type that javac computes, not the raw Outer, with
// the annotations of the type arguments of the superclass, as Outer<@Nullable String>.Inner.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2746 {
    static class Outer<V extends @Nullable Object> {
        V field;

        Outer(V v) {
            field = v;
        }

        class Inner {
            V iv = field;

            class Deep<W> {
                V dv = field;

                void set(V v) {}
            }

            class Plain {
                V pv = field;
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

        void useValue(Inner.Deep<Integer> d, T value) {
            d.set(value);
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

    static class NullableSub extends Outer<@Nullable String> {
        NullableSub() {
            super(null);
        }

        int unsafe(Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            return d.dv.length();
        }

        int safe(Inner.Deep<Integer> d) {
            return d.dv == null ? 0 : d.dv.length();
        }

        void acceptsNull(Inner.Deep<Integer> d) {
            d.set(null);
        }

        int explicitUnsafe(Outer<@Nullable String>.Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            return d.dv.length();
        }

        void explicitAcceptsNull(Outer<@Nullable String>.Inner.Deep<Integer> d) {
            d.set(null);
        }

        int local(Inner.Deep<Integer> p) {
            Inner.Deep<Integer> d = p;
            // :: error: (dereference.of.nullable)
            return d.dv.length();
        }

        int subclassQualified(NullableSub.Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            return d.dv.length();
        }

        int plain(Inner.Plain p) {
            // :: error: (dereference.of.nullable)
            return p.pv.length();
        }

        int inner(Inner i) {
            // :: error: (dereference.of.nullable)
            return i.iv.length();
        }

        void pass(Inner.Deep<Integer> d, Inner i) {
            unsafe(d);
            inner(i);
            unsafe(new Inner().new Deep<Integer>());
            Inner a = new Inner();
            NullableSub.Inner b = new Inner();
            Outer<@Nullable String>.Inner c = new Inner();
        }
    }

    static class Mid<X extends @Nullable Object> extends Outer<X> {
        Mid(X value) {
            super(value);
        }
    }

    static class NullableLeaf extends Mid<@Nullable String> {
        NullableLeaf() {
            super(null);
        }

        int unsafe(Inner.Deep<Integer> d) {
            // :: error: (dereference.of.nullable)
            return d.dv.length();
        }

        void acceptsNull(Inner.Deep<Integer> d) {
            d.set(null);
        }
    }
}
