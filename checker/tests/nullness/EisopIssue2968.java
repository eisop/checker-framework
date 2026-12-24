// When an inner class extends its outer class, `this.f` and `Outer.this.f` are fields of different
// objects, so a refinement of one does not apply to the other. `super.f` is `this.f`, not
// `Outer.this.f`. `super.m()` is `this.m()` only if no subclass can override `m`: `super.m()`
// calls the implementation that the class inherits, and `this.m()` that of the class of the object.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

import java.util.ArrayDeque;
import java.util.Queue;

public class EisopIssue2968 {
    @Nullable Object f;

    @Pure
    @Nullable Object m() {
        return f;
    }

    @Pure
    final @Nullable Object fm() {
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
            if (EisopIssue2968.this.fm() != null) {
                // :: error: (dereference.of.nullable)
                super.fm().toString();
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
            if (super.fm() != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2968.this.fm().toString();
            }
        }

        void superThenThisCall() {
            if (super.m() != null) {
                // :: error: (dereference.of.nullable)
                m().toString();
            }
            if (m() != null) {
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
            if (super.fm() != null) {
                fm().toString();
            }
            if (fm() != null) {
                super.fm().toString();
            }
        }

        void assignThroughSuperOrThis() {
            if (this.f != null) {
                super.f = null;
                // :: error: (dereference.of.nullable)
                this.f.toString();
            }
            if (super.f != null) {
                this.f = null;
                // :: error: (dereference.of.nullable)
                super.f.toString();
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

    // A contract on `Outer.this` of a method called through `super` is about the enclosing instance
    // of this object.
    class InnerSub extends Inner {
        void ensOuterThroughSuper() {
            super.ensOuter();
            EisopIssue2968.this.f.toString();
            // :: error: (dereference.of.nullable)
            this.f.toString();
        }

        void reqOuterThroughSuper() {
            if (EisopIssue2968.this.f != null) {
                super.reqOuter();
            }
            if (f != null) {
                // :: error: (contracts.precondition.not.satisfied)
                super.reqOuter();
            }
        }

        void hasOuterThroughSuper() {
            if (super.hasOuter()) {
                EisopIssue2968.this.m().toString();
                // :: error: (dereference.of.nullable)
                m().toString();
            }
        }
    }

    static class QueueBase {
        Queue<String> q = new ArrayDeque<>();
    }

    // An assignment through `this` or `super` invalidates what is known about the field through
    // the other.
    static class QueueSub extends QueueBase {
        void superThenThis() {
            if (!super.q.isEmpty()) {
                this.q = new ArrayDeque<>();
                // :: error: (dereference.of.nullable)
                super.q.poll().toString();
            }
        }

        void thisThenSuper() {
            if (!this.q.isEmpty()) {
                super.q = new ArrayDeque<>();
                // :: error: (dereference.of.nullable)
                q.poll().toString();
            }
        }

        void noAssignment() {
            if (!super.q.isEmpty()) {
                q.poll().toString();
            }
        }
    }
}
