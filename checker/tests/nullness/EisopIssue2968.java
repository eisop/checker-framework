// When an inner class extends its outer class, `this.f` and `Outer.this.f` are fields of different
// objects, so a refinement of one does not apply to the other. `super.f` is `this.f`.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2968 {
    @Nullable Object f;

    class Inner extends EisopIssue2968 {
        void outerThenThis() {
            if (EisopIssue2968.this.f != null) {
                // :: error: (dereference.of.nullable)
                this.f.toString();
            }
        }

        void outerThenImplicit() {
            if (EisopIssue2968.this.f != null) {
                // :: error: (dereference.of.nullable)
                f.toString();
            }
        }

        void implicitThenOuter() {
            if (f != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2968.this.f.toString();
            }
        }

        void sameObject() {
            if (f != null) {
                this.f.toString();
                super.f.toString();
            }
            if (super.f != null) {
                f.toString();
            }
            if (EisopIssue2968.this.f != null) {
                EisopIssue2968.this.f.toString();
            }
        }

        @EnsuresNonNull("f")
        void ensThis() {
            f = new Object();
        }

        void ensThisThenOuter() {
            ensThis();
            f.toString();
            // :: error: (dereference.of.nullable)
            EisopIssue2968.this.f.toString();
        }
    }
}
