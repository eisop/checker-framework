// A contract that names `super` is about the receiver of a call, as one that names `this` is.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

import java.util.HashMap;
import java.util.Map;

class EisopIssue3042Base {
    @Nullable Object f;
    final Map<String, String> map = new HashMap<>();
    final Map<String, String> hidden = new HashMap<>();

    void useThis(@KeyFor("this.hidden") String k) {
        this.hidden.get(k).toString();
    }

    @Pure
    @Nullable Object get() {
        return f;
    }
}

public class EisopIssue3042 extends EisopIssue3042Base {
    final Map<String, String> hidden = new HashMap<>();

    EisopIssue3042() {}

    // The new object is not the `this` of the caller.
    @EnsuresNonNull("super.f")
    EisopIssue3042(int i) {
        super.f = new Object();
    }

    void constructor() {
        this.f = null;
        new EisopIssue3042(1);
        // :: error: (dereference.of.nullable)
        this.f.toString();
    }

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

    void superCallViaThis() {
        ensSuperGet();
        super.get().toString();
        // :: error: (dereference.of.nullable)
        get().toString();
    }

    @RequiresNonNull("super.f")
    void reqSuper() {
        super.f.toString();
    }

    void precondition(EisopIssue3042 other) {
        if (other.f != null) {
            other.reqSuper();
        }
        if (f != null) {
            reqSuper();
            // :: error: (contracts.precondition.not.satisfied)
            other.reqSuper();
        }
    }

    @EnsuresNonNullIf(result = true, expression = "super.f")
    boolean hasSuper() {
        return super.f != null;
    }

    void conditionalPostcondition(EisopIssue3042 other) {
        if (other.hasSuper()) {
            other.f.toString();
            // :: error: (dereference.of.nullable)
            f.toString();
        }
    }

    void useSuper(@KeyFor("super.map") String k) {
        super.map.get(k).toString();
    }

    void dependentType(EisopIssue3042 other, String k) {
        if (other.map.containsKey(k)) {
            other.useSuper(k);
        }
        if (super.map.containsKey(k)) {
            useSuper(k);
            // :: error: (argument.type.incompatible)
            other.useSuper(k);
        }
    }

    void useSuperHidden(@KeyFor("super.hidden") String k) {
        super.hidden.get(k).toString();
    }

    // `other.hidden` is the field of this class, not that of the superclass.
    void hiddenField(EisopIssue3042 other, String k) {
        if (super.hidden.containsKey(k)) {
            useSuperHidden(k);
        }
        if (other.hidden.containsKey(k)) {
            // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
            other.useSuperHidden(k);
            // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
            other.useThis(k);
        }
    }
}

class EisopIssue3042Sub extends EisopIssue3042 {
    void inheritedViaThis() {
        ensSuper();
        f.toString();
        super.f.toString();
    }

    void inheritedViaSuper() {
        super.ensSuper();
        f.toString();
    }

    // The postcondition is about the method of EisopIssue3042Base, `super.get()` here is that of
    // EisopIssue3042.
    void inheritedSuperCall() {
        ensSuperGet();
        // :: error: (dereference.of.nullable)
        super.get().toString();
    }
}
