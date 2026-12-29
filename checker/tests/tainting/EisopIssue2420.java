// An extends clause that passes a type variable with a narrower qualifier, as
// `Base<@Untainted X>`, constrains only that copy of X. An override whose receiver narrows X itself
// is reported.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2420 {
    static class Base<Z extends @Tainted Object> {
        void poke(Base<@Untainted Z> this) {}

        void any(Base<Z> this) {}
    }

    static class ListC<X extends @Tainted Object> extends Base<@Untainted X> {
        X elem;

        ListC(X e) {
            this.elem = e;
        }

        @Override
        // :: error: (override.receiver.invalid)
        void poke(ListC<@Untainted X> this) {
            @Untainted X e = this.elem;
        }

        @Override
        void any(ListC<X> this) {}
    }
}
