// A lambda expression, a method reference, and a local or anonymous class must not capture a
// @GuardSatisfied reference: the function can be invoked after the locks that guard the value are
// released.

import org.checkerframework.checker.lock.qual.GuardSatisfied;
import org.checkerframework.checker.lock.qual.GuardedBy;

import java.util.function.Supplier;

public class GuardSatisfiedCapture {
    static final Object lock = new Object();

    int f;

    int m(@GuardSatisfied GuardSatisfiedCapture this) {
        return 0;
    }

    @GuardSatisfied(1) GuardSatisfiedCapture self(@GuardSatisfied(1) GuardSatisfiedCapture this) {
        return this;
    }

    static int sm() {
        return 0;
    }

    interface IntSupplier {
        int get();
    }

    interface Fun {
        int apply(@GuardSatisfied(1) GuardSatisfiedCapture c);
    }

    Supplier<Integer> thisMethodRef(@GuardSatisfied GuardSatisfiedCapture this) {
        // :: error: (guardsatisfied.capture.disallowed)
        return this::m;
    }

    // A method reference in a lambda expression is reported once, by the method reference.
    Supplier<Supplier<Integer>> methodRefInLambda(
            @GuardSatisfied GuardSatisfiedCapture this, @GuardSatisfied GuardSatisfiedCapture p) {
        // :: error: (guardsatisfied.capture.disallowed)
        Supplier<Supplier<Integer>> s = () -> p::m;
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> this::m;
    }

    Supplier<Integer> thisLambda(@GuardSatisfied GuardSatisfiedCapture this) {
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> this.m();
    }

    Supplier<Integer> implicitThisMethod(@GuardSatisfied GuardSatisfiedCapture this) {
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> m();
    }

    Supplier<Integer> implicitThisField(@GuardSatisfied GuardSatisfiedCapture this) {
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> f;
    }

    Supplier<Integer> thisField(@GuardSatisfied GuardSatisfiedCapture this) {
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> this.f;
    }

    Supplier<Integer> nestedLambda(@GuardSatisfied GuardSatisfiedCapture this) {
        return () -> {
            // :: error: (guardsatisfied.capture.disallowed)
            Supplier<Integer> s = () -> this.f;
            return s.get();
        };
    }

    static Supplier<Integer> parameterLambda(@GuardSatisfied GuardSatisfiedCapture p) {
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> p.m();
    }

    static Supplier<Integer> parameterMethodRef(@GuardSatisfied GuardSatisfiedCapture p) {
        // :: error: (guardsatisfied.capture.disallowed)
        return p::m;
    }

    static Supplier<Integer> localVariable(@GuardSatisfied GuardSatisfiedCapture p) {
        GuardSatisfiedCapture q = p;
        GuardSatisfiedCapture r = p.self();
        // :: error: (guardsatisfied.capture.disallowed)
        Supplier<Integer> s = () -> q.f;
        // :: error: (guardsatisfied.capture.disallowed)
        return () -> r.f;
    }

    static IntSupplier anonymousClass(@GuardSatisfied GuardSatisfiedCapture p) {
        return new IntSupplier() {
            @Override
            public int get() {
                // :: error: (guardsatisfied.capture.disallowed)
                return p.f;
            }
        };
    }

    static Fun lambdaInAnonymousClass() {
        return new Fun() {
            @Override
            public int apply(@GuardSatisfied(1) GuardSatisfiedCapture c) {
                // :: error: (guardsatisfied.capture.disallowed)
                Supplier<Integer> s = () -> c.f;
                return c.f + c.m();
            }
        };
    }

    // The leaked function invokes m() on x when the lock is not held.
    static void use(@GuardedBy("GuardSatisfiedCapture.lock") GuardSatisfiedCapture x) {
        Supplier<Integer> s;
        synchronized (lock) {
            s = x.thisMethodRef();
        }
        s.get();
    }

    // Valid uses.

    int direct(
            @GuardSatisfied GuardSatisfiedCapture this, @GuardSatisfied GuardSatisfiedCapture p) {
        GuardSatisfiedCapture q = p;
        return this.f + f + m() + this.m() + p.f + p.m() + q.f;
    }

    Supplier<Integer> staticMember(@GuardSatisfied GuardSatisfiedCapture this) {
        Supplier<Integer> s = GuardSatisfiedCapture::sm;
        return () -> sm();
    }

    Supplier<Integer> unguarded(GuardSatisfiedCapture p) {
        Supplier<Integer> a = this::m;
        Supplier<Integer> b = p::m;
        Supplier<Integer> c = () -> this.m() + m() + f + this.f;
        GuardSatisfiedCapture q = p;
        return () -> p.m() + p.f + q.f;
    }

    Supplier<Integer> localInLambda(@GuardSatisfied GuardSatisfiedCapture this) {
        return () -> {
            GuardSatisfiedCapture q = new GuardSatisfiedCapture();
            return q.f + q.m();
        };
    }

    Fun lambdaParameter(@GuardSatisfied GuardSatisfiedCapture this) {
        return c -> {
            GuardSatisfiedCapture d = c.self();
            return c.m() + c.f + d.f;
        };
    }

    IntSupplier ownReceiver(@GuardSatisfied GuardSatisfiedCapture this) {
        return new IntSupplier() {
            int g;

            @Override
            public int get() {
                return g + this.hashCode();
            }
        };
    }
}
