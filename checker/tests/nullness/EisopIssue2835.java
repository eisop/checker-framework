// A refinement of a pure method call on `Outer.this` must not apply to the same call on `this`, and
// vice versa.

import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2835 {
    static class Base {
        @Nullable Object v;

        @Pure
        @Nullable Object m() {
            return v;
        }
    }

    static class Outer extends Base {
        class Inner extends Base {
            void outerThenThis() {
                if (Outer.this.m() != null) {
                    // :: error: (dereference.of.nullable)
                    this.m().toString();
                    Outer.this.m().toString();
                }
            }

            void thisThenOuter() {
                if (m() != null) {
                    // :: error: (dereference.of.nullable)
                    Outer.this.m().toString();
                    m().toString();
                    this.m().toString();
                }
            }
        }
    }

    static class Derived extends Base {
        void implicitAndExplicit() {
            if (m() != null) {
                this.m().toString();
            }
            if (this.m() != null) {
                m().toString();
            }
        }
    }

    static class Holder {
        @Nullable Object f;

        @Pure
        @Nullable Object get() {
            return f;
        }

        class Nested {
            @EnsuresNonNullIf(result = true, expression = "get()")
            boolean hasGet() {
                return get() != null;
            }

            void use() {
                if (hasGet()) {
                    get().toString();
                    Holder.this.get().toString();
                }
            }
        }
    }
}
