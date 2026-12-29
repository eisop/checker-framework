// An extends clause that passes a nullable type variable with a narrower qualifier, as
// `Base<@NonNull X>`, constrains only that copy of X. An override whose receiver narrows X itself
// is reported.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

public class EisopIssue2420 {
    static class Data {
        int f;
    }

    static class Base<Z extends @Nullable Object> {
        void poke(Base<@NonNull Z> this) {}

        void any(Base<Z> this) {}
    }

    static class ListC<X extends @Nullable Data> extends Base<@NonNull X> {
        X elem;

        ListC(X e) {
            this.elem = e;
        }

        @Override
        // :: error: (override.receiver.invalid)
        void poke(ListC<@NonNull X> this) {
            @NonNull X e = this.elem;
            e.f++;
        }

        @Override
        void any(ListC<X> this) {}
    }

    static void use(ListC<@Nullable Data> l) {
        Base<@NonNull Data> b = l;
        b.poke();
    }

    abstract static class PB<Z extends @Nullable Object> {
        abstract @PolyNull Object get(PB<@PolyNull Z> this);
    }

    static class PC<X extends @Nullable Object> extends PB<@NonNull X> {
        X elem;

        PC(X elem) {
            this.elem = elem;
        }

        @Override
        // :: error: (override.receiver.invalid)
        @PolyNull Object get(PC<@PolyNull X> this) {
            return this.elem;
        }
    }

    // X is passed both unqualified and qualified; the unqualified position pins it.
    static class Base2<Z1 extends @Nullable Object, Z2 extends @Nullable Object> {
        void poke(Base2<@NonNull Z1, Z2> this) {}
    }

    static class Both<X extends @Nullable Object> extends Base2<X, @NonNull X> {
        @Override
        void poke(Both<@NonNull X> this) {}
    }

    static class BothWrong<X extends @Nullable Object> extends Base2<@NonNull X, X> {
        @Override
        // :: error: (override.receiver.invalid)
        void poke(BothWrong<@NonNull X> this) {}
    }

    // Through a class in between.
    static class Mid<Y extends @Nullable Object> extends Base<@NonNull Y> {}

    static class Leaf<X extends @Nullable Object> extends Mid<X> {
        @Override
        // :: error: (override.receiver.invalid)
        void poke(Leaf<@NonNull X> this) {}
    }

    static class Mid2<Y extends @Nullable Object> extends Base<Y> {}

    static class Leaf2<X extends @Nullable Object> extends Mid2<@NonNull X> {
        @Override
        // :: error: (override.receiver.invalid)
        void poke(Leaf2<@NonNull X> this) {}
    }

    static class Leaf3<X extends @Nullable Object> extends Mid2<X> {
        @Override
        void poke(Leaf3<@NonNull X> this) {}
    }

    // Through an implements clause.
    interface I<Z extends @Nullable Object> {
        void poke(I<@NonNull Z> this);
    }

    static class Impl<X extends @Nullable Object> implements I<@NonNull X> {
        @Override
        // :: error: (override.receiver.invalid)
        public void poke(Impl<@NonNull X> this) {}
    }

    // For a non-null X, `@NonNull X` is X as in the type of this, so it pins X.
    static class NonNullBound<X extends Object> extends Base<@NonNull X> {
        @Override
        void poke(NonNullBound<@NonNull X> this) {}
    }

    // A wider qualifier in the clause does not pin X either: a call through Base<@Nullable Data>
    // reaches a Widen<@NonNull Data>, whose field must not become null.
    static class WideBase<Z extends @Nullable Object> {
        void wide(WideBase<@Nullable Z> this) {}
    }

    static class Widen<X extends @Nullable Object> extends WideBase<@Nullable X> {
        X elem;

        Widen(X elem) {
            this.elem = elem;
        }

        @Override
        // :: error: (override.receiver.invalid)
        void wide(Widen<@Nullable X> this) {
            this.elem = null;
        }
    }

    static class WidenOk<X extends @Nullable Object> extends WideBase<X> {
        @Override
        void wide(WidenOk<@Nullable X> this) {}
    }

    // A generic inner class: the receiver's own type arguments are checked the same way.
    static class Outer<T extends @Nullable Object> {
        class A<Z extends @Nullable Object> {
            void m(Outer<T>.A<@NonNull Z> this) {}
        }

        class B<X extends @Nullable Object> extends A<@NonNull X> {
            @Override
            // :: error: (override.receiver.invalid)
            void m(Outer<T>.B<@NonNull X> this) {}
        }

        class B2<X extends @Nullable Object> extends A<X> {
            @Override
            void m(Outer<T>.B2<@NonNull X> this) {}
        }
    }
}
