// A method reference to a method that requires a lock to be held is rejected, as the corresponding
// lambda expression is: the function can be invoked when the lock is not held.

import org.checkerframework.checker.lock.qual.Holding;

import java.util.function.Function;
import java.util.function.Supplier;

public class MethodRefHolding {
    final Object lock = new Object();

    static final Object staticLock = new Object();

    @Holding("lock")
    int held() {
        return 0;
    }

    @Holding("MethodRefHolding.staticLock")
    static int heldStatic() {
        return 0;
    }

    @net.jcip.annotations.GuardedBy("lock") int heldJcip() {
        return 0;
    }

    int notHeld() {
        return 0;
    }

    static class Inner {
        @Holding("MethodRefHolding.staticLock")
        Inner() {}
    }

    void notHolding() {
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Integer> a = this::held;
        // :: error: (contracts.precondition.methodref.invalid)
        Function<MethodRefHolding, Integer> b = MethodRefHolding::held;
        // :: error: (contracts.precondition.not.satisfied)
        Supplier<Integer> c = () -> held();
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Integer> d = MethodRefHolding::heldStatic;
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Integer> e = this::heldJcip;
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Inner> f = Inner::new;
    }

    void holding() {
        synchronized (lock) {
            held();
            // The function can be invoked after the lock is released.
            // :: error: (contracts.precondition.methodref.invalid)
            Supplier<Integer> a = this::held;
            // :: error: (contracts.precondition.not.satisfied)
            Supplier<Integer> c = () -> held();
        }
    }

    void valid() {
        Supplier<Integer> a = this::notHeld;
        Function<MethodRefHolding, Integer> b = MethodRefHolding::notHeld;
        Supplier<Integer> c =
                () -> {
                    synchronized (lock) {
                        return held();
                    }
                };
    }
}
