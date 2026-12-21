// When an inner class extends its outer class, `this.f` and `Outer.this.f` are fields of different
// objects, so a refinement of one does not apply to the other. `super.f` is `this.f`, not
// `Outer.this.f`, and likewise for a pure method call.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2968 {
    @Nullable Object f;

    @Pure
    @Nullable Object m() {
        return f;
    }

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

        void outerThenSuper() {
            if (EisopIssue2968.this.f != null) {
                // :: error: (dereference.of.nullable)
                super.f.toString();
            }
            if (EisopIssue2968.this.m() != null) {
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
        }

        void superThenOuter() {
            if (super.f != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2968.this.f.toString();
            }
            if (super.m() != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2968.this.m().toString();
            }
        }

        void superThenThisCall() {
            if (super.m() != null) {
                m().toString();
            }
        }

        @EnsuresNonNull("EisopIssue2968.this.f")
        void ensOuter() {
            EisopIssue2968.this.f = new Object();
        }

        void ensOuterThenThis() {
            ensOuter();
            // :: error: (dereference.of.nullable)
            this.f.toString();
        }

        void ensOuterThenImplicit() {
            this.ensOuter();
            // :: error: (dereference.of.nullable)
            f.toString();
        }

        @RequiresNonNull("EisopIssue2968.this.f")
        void reqOuter() {
            EisopIssue2968.this.f.toString();
        }

        void reqOuterAfterThis() {
            if (f != null) {
                // :: error: (contracts.precondition.not.satisfied)
                reqOuter();
            }
        }

        @EnsuresNonNullIf(result = true, expression = "EisopIssue2968.this.m()")
        boolean hasOuter() {
            return EisopIssue2968.this.m() != null;
        }

        void hasOuterThenImplicit() {
            if (hasOuter()) {
                // :: error: (dereference.of.nullable)
                m().toString();
            }
        }

        void hasOuterThenThis() {
            if (hasOuter()) {
                // :: error: (dereference.of.nullable)
                this.m().toString();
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
