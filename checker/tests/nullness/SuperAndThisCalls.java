// `super.m()` calls the implementation of the superclass without dynamic dispatch; `this.m()`
// dispatches to an override in a subclass, if there is one. So a refinement of one applies to the
// other only if both select the same implementation: if `m` is final or private, or if the class is
// final and does not declare a method named `m`. A contract of a method called through `super` is
// about `this`, and calls in the contract dispatch dynamically.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.ArrayDeque;
import java.util.Queue;

public class SuperAndThisCalls {
    static class Base {
        @Nullable Object f;

        @Pure
        @Nullable Object m() {
            return f;
        }

        @Pure
        @Nullable Object n() {
            return f;
        }

        @EnsuresNonNullIf(result = true, expression = "m()")
        boolean hasM() {
            return m() != null;
        }

        @SideEffectFree
        @RequiresNonNull("m()")
        void needM() {}

        @EnsuresNonNull("m()")
        void setM() {
            if (m() == null) {
                throw new IllegalStateException();
            }
        }
    }

    static class Sub extends Base {
        void conditionalPostcondition() {
            if (super.hasM()) {
                m().toString();
                this.m().toString();
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
        }

        void unconditionalPostcondition() {
            super.setM();
            m().toString();
            this.m().toString();
            // :: error: (dereference.of.nullable)
            super.m().toString();
        }

        void precondition() {
            if (m() != null) {
                super.needM();
            }
            if (super.m() != null) {
                // :: error: (contracts.precondition.not.satisfied)
                super.needM();
            }
        }
    }

    // Calling `new Leaf().conditionalPostcondition()` dereferences null at `super.m()`.
    static class Leaf extends Sub {
        @Override
        @Pure
        @Nullable Object m() {
            return "non-null";
        }
    }

    // In a final class, `this.m()` and `super.m()` select the same implementation if the class does
    // not override `m`.
    static final class FinalSub extends Base {
        @Override
        @Pure
        @Nullable Object n() {
            return "non-null";
        }

        void sameImplementation() {
            if (super.m() != null) {
                this.m().toString();
                m().toString();
            }
            if (this.m() != null) {
                super.m().toString();
            }
        }

        void differentImplementation() {
            if (super.n() != null) {
                // :: error: (dereference.of.nullable)
                this.n().toString();
            }
            if (this.n() != null) {
                // :: error: (dereference.of.nullable)
                super.n().toString();
            }
        }
    }

    // A contract of Base refers to a dynamically dispatched m(), which in a final class that
    // overrides m() is not super.m(). Calling `new FinalOverride().conditional()` dereferences
    // null.
    static final class FinalOverride extends Base {
        @Override
        @Pure
        @Nullable Object m() {
            return "non-null";
        }

        void conditional() {
            if (super.hasM()) {
                // m() is safe, but FinalOverride declares a method named m, so the contract of
                // super.hasM() cannot be expressed here and refines nothing.
                // :: error: (dereference.of.nullable)
                m().toString();
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
            if (hasM()) {
                // m() is safe, but the contract refines a call of Base.m() and m() calls
                // FinalOverride.m().
                // :: error: (dereference.of.nullable)
                m().toString();
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
        }

        void unconditional() {
            super.setM();
            // :: error: (dereference.of.nullable)
            super.m().toString();
        }

        void unconditionalThis() {
            setM();
            // :: error: (dereference.of.nullable)
            super.m().toString();
        }

        void precondition() {
            if (super.m() != null) {
                // :: error: (contracts.precondition.not.satisfied)
                super.needM();
                // :: error: (contracts.precondition.not.satisfied)
                needM();
            }
        }
    }

    // A final class that inherits m() calls the same implementation through this and super.
    static final class FinalInherit extends Base {
        void conditional() {
            if (super.hasM()) {
                super.m().toString();
                m().toString();
            }
            if (hasM()) {
                super.m().toString();
                m().toString();
            }
        }

        void unconditional() {
            super.setM();
            super.m().toString();
            setM();
            super.m().toString();
        }

        void precondition() {
            if (super.m() != null) {
                super.needM();
                needM();
            }
        }
    }

    static class Mid extends Base {
        @Override
        @Pure
        @Nullable Object m() {
            return f;
        }
    }

    // In a final class below a class that overrides m(), the contract of Base refines the
    // dynamically dispatched m(). super.m() selects Mid.m(), a different method than the Base.m()
    // of the contract, so the contract does not refine it, which is sound but imprecise.
    static final class FinalBelowMid extends Mid {
        void conditional() {
            if (super.hasM()) {
                // :: error: (dereference.of.nullable)
                super.m().toString();
                m().toString();
            }
            if (super.m() != null) {
                m().toString();
            }
        }

        void precondition() {
            if (super.m() != null) {
                // :: error: (contracts.precondition.not.satisfied)
                super.needM();
            }
        }
    }

    static class Holder {
        Queue<String> q = new ArrayDeque<>();
    }

    static class HolderBase {
        final Holder h = new Holder();

        @Pure
        final Holder holder() {
            return h;
        }
    }

    // `super.holder()` and `this.holder()` are the same call of a final method, so an assignment
    // through one invalidates what is known about the other.
    static class HolderSub extends HolderBase {
        void superThenThis(Queue<String> empty) {
            if (!super.holder().q.isEmpty()) {
                this.holder().q = empty;
                // :: error: (dereference.of.nullable)
                super.holder().q.poll().toString();
            }
        }

        void thisThenSuper(Queue<String> empty) {
            if (!this.holder().q.isEmpty()) {
                super.holder().q = empty;
                // :: error: (dereference.of.nullable)
                this.holder().q.poll().toString();
            }
        }

        void noAssignment() {
            if (!super.holder().q.isEmpty()) {
                this.holder().q.poll().toString();
            }
            if (!this.holder().q.isEmpty()) {
                super.holder().q.poll().toString();
            }
        }
    }
}
