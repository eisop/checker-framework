// A contract that names `super` is about the receiver of a call, as one that names `this` is.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

class EisopIssue3042Base {
    @Nullable Object f;

    @Pure
    @Nullable Object get() {
        return f;
    }
}

public class EisopIssue3042 extends EisopIssue3042Base {
    @EnsuresNonNull("super.f")
    void ensSuper() {
        super.f = new Object();
    }

    void viaOther(EisopIssue3042 other) {
        other.ensSuper();
        // :: error: (dereference.of.nullable)
        f.toString();
        other.f.toString();
    }

    void viaThis() {
        ensSuper();
        f.toString();
        super.f.toString();
    }

    @Override
    @Pure
    @Nullable Object get() {
        return null;
    }

    // super.get() calls the method of the superclass, which other.get() does not.
    @EnsuresNonNull("super.get()")
    @SuppressWarnings("nullness:contracts.postcondition.not.satisfied")
    void ensSuperGet() {}

    void superCallViaOther(EisopIssue3042 other) {
        other.ensSuperGet();
        // :: error: (dereference.of.nullable)
        other.get().toString();
    }
}
