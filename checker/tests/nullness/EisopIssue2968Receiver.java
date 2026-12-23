// A contract that names the `this` of an enclosing class, such as `Outer.this.f`, is about the
// enclosing instance of the receiver of a call. If the receiver is not a `this` reference, but for
// example a local variable `i`, that enclosing instance cannot be named. Then the contract must not
// be applied to the receiver itself.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2968Receiver {
    @Nullable Object f;

    @Pure
    @Nullable Object m() {
        return f;
    }

    class Inner extends EisopIssue2968Receiver {
        @EnsuresNonNull("EisopIssue2968Receiver.this.f")
        void ensOuter() {
            EisopIssue2968Receiver.this.f = new Object();
        }

        @RequiresNonNull("EisopIssue2968Receiver.this.f")
        void reqOuter() {
            EisopIssue2968Receiver.this.f.toString();
        }

        @EnsuresNonNullIf(result = true, expression = "EisopIssue2968Receiver.this.m()")
        boolean hasOuter() {
            return EisopIssue2968Receiver.this.m() != null;
        }

        @EnsuresNonNull("f")
        void ensThis() {
            f = new Object();
        }

        @RequiresNonNull("f")
        void reqThis() {
            f.toString();
        }
    }

    static class Holder {
        final Inner in;

        Holder(Inner in) {
            this.in = in;
        }
    }

    static void ensOuterLocal(Inner i) {
        i.ensOuter();
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void ensOuterField(Holder h) {
        h.in.ensOuter();
        // :: error: (dereference.of.nullable)
        h.in.f.toString();
    }

    static void reqOuterLocal(Inner i) {
        if (i.f != null) {
            // :: error: (contracts.precondition.not.satisfied)
            i.reqOuter();
        }
    }

    static void hasOuterLocal(Inner i) {
        if (i.hasOuter()) {
            // :: error: (dereference.of.nullable)
            i.m().toString();
        }
    }

    // A contract that names the `this` of the class of the receiver is still applied to the
    // receiver.
    static void ensThisLocal(Inner i) {
        i.ensThis();
        i.f.toString();
    }

    static void reqThisLocal(Inner i) {
        if (i.f != null) {
            i.reqThis();
        }
    }

    static <T extends Inner> void typeVariable(T i) {
        i.ensThis();
        i.f.toString();
        i.ensOuter();
        i.reqThis();
        // :: error: (contracts.precondition.not.satisfied)
        i.reqOuter();
    }

    static <T extends Cloneable & HasContract> void intersection(T t) {
        t.ensGet();
        t.get().toString();
    }

    interface HasContract {
        @Pure
        @Nullable Object get();

        @EnsuresNonNull("get()")
        void ensGet();
    }
}
