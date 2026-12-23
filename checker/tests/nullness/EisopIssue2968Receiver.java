// A contract that names the `this` of an enclosing class, such as `Outer.this.f`, is about the
// enclosing instance of the receiver of a call. If the receiver is not a `this` reference, but for
// example a local variable `i`, that enclosing instance cannot be named. Then the contract must not
// be applied to the receiver itself.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

import java.util.HashMap;
import java.util.Map;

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

    static <T extends Inner> void ensThisTypeVariable(T i) {
        i.ensThis();
        i.f.toString();
    }

    static <T extends Inner> void ensOuterTypeVariable(T i) {
        i.ensOuter();
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static <T extends Inner> void reqOuterTypeVariable(T i) {
        if (i.f != null) {
            // :: error: (contracts.precondition.not.satisfied)
            i.reqOuter();
        }
    }

    static class Box<T extends Inner> {
        final T t;

        Box(T t) {
            this.t = t;
        }
    }

    static void ensOuterCapture(Box<? extends Inner> b) {
        b.t.ensOuter();
        // :: error: (dereference.of.nullable)
        b.t.f.toString();
    }

    final Map<String, Object> map = new HashMap<>();

    // The enclosing instance of a new object is `o` in `o.new Constructed(...)`.
    class Constructed {
        @Nullable Object g;

        @EnsuresNonNull("EisopIssue2968Receiver.this.f")
        Constructed() {
            EisopIssue2968Receiver.this.f = new Object();
        }

        Constructed(@KeyFor("EisopIssue2968Receiver.this.map") String k) {
            EisopIssue2968Receiver.this.map.get(k).toString();
        }

        class Nested {
            @EnsuresNonNull("EisopIssue2968Receiver.this.f")
            Nested() {
                EisopIssue2968Receiver.this.f = new Object();
            }

            @EnsuresNonNull("Constructed.this.g")
            Nested(int i) {
                Constructed.this.g = new Object();
            }
        }
    }

    static void constructor(EisopIssue2968Receiver o) {
        o.new Constructed();
        o.f.toString();
    }

    static void otherInstance(EisopIssue2968Receiver o, EisopIssue2968Receiver other) {
        o.new Constructed();
        // :: error: (dereference.of.nullable)
        other.f.toString();
    }

    static void constructorParameter(EisopIssue2968Receiver o, @KeyFor("#1.map") String k) {
        o.new Constructed(k);
    }

    void constructorOnThis() {
        this.new Constructed();
        f.toString();
    }

    static void nestedConstructor(Constructed c) {
        c.new Nested(1);
        c.g.toString();
    }

    // The enclosing instance of `c` cannot be named.
    void nestedConstructorOuter(Constructed c) {
        c.new Nested();
        // :: error: (dereference.of.nullable)
        f.toString();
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
