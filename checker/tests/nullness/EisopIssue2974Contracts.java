// The contracts of a method or constructor of an inner class that extends its enclosing class: an
// unqualified use
// of a private member of the enclosing class in a contract denotes the enclosing instance, as at
// the invocation, and is not replaced by the receiver.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue2974Contracts {
    @Nullable Object f;

    @Pure
    private @Nullable Object pm() {
        return f;
    }

    @Pure
    public @Nullable Object pub() {
        return f;
    }

    // The `this` of this class is the receiver of an invocation, also in an inner class that
    // inherits this method.
    @SideEffectFree
    @RequiresNonNull("pm()")
    void needOwn() {}

    @SideEffectFree
    @RequiresNonNull("pub()")
    void needPub() {}

    class Inner extends EisopIssue2974Contracts {
        @SideEffectFree
        @RequiresNonNull("pm()")
        void need() {
            pm().toString();
        }

        @SideEffectFree
        @RequiresNonNull("EisopIssue2974Contracts.this.pm()")
        void needExplicit() {
            pm().toString();
        }

        @EnsuresNonNull("pm()")
        void ensure() {
            if (pm() == null) {
                throw new IllegalStateException();
            }
        }

        @EnsuresNonNull("EisopIssue2974Contracts.this.pm()")
        void ensureExplicit() {
            if (pm() == null) {
                throw new IllegalStateException();
            }
        }

        @Pure
        @EnsuresNonNullIf(expression = "pm()", result = true)
        boolean check() {
            return pm() != null;
        }

        void preconditions() {
            if (pm() != null) {
                need();
                needExplicit();
            }
            if (EisopIssue2974Contracts.this.pm() != null) {
                need();
                needExplicit();
            }
            // :: error: (contracts.precondition.not.satisfied)
            need();
        }

        void postcondition() {
            ensure();
            pm().toString();
            EisopIssue2974Contracts.this.pm().toString();
        }

        void postconditionExplicit() {
            ensureExplicit();
            pm().toString();
        }

        void conditionalPostcondition() {
            if (check()) {
                pm().toString();
                EisopIssue2974Contracts.this.pm().toString();
            }
            // :: error: (dereference.of.nullable)
            pm().toString();
        }

        void inherited() {
            if (pub() != null) {
                needPub();
            }
            // The precondition of needOwn is about its receiver, the `this` of Inner, not about
            // the enclosing instance that the unqualified call of pm() here uses.
            if (pm() != null) {
                // :: error: (contracts.precondition.not.satisfied)
                needOwn();
            }
        }
    }

    class CtorInner extends EisopIssue2974Contracts {
        @EnsuresNonNull("pm()")
        CtorInner() {
            if (pm() == null) {
                throw new IllegalStateException();
            }
        }
    }

    void constructorPostcondition() {
        new CtorInner();
        pm().toString();
    }
}
