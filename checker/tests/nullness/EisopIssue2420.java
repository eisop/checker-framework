// An extends clause that passes a type variable with a written qualifier, as `Base<@NonNull X>`,
// constrains only that copy of X. An override whose receiver narrows X itself is reported.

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
}
