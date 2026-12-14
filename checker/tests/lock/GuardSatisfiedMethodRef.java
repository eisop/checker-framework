// A method reference to a method with a @GuardSatisfied receiver, such as getClass, is accepted if
// the receiver is guarded by no lock, as the corresponding method invocation is.

import org.checkerframework.checker.lock.qual.GuardSatisfied;
import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;
import org.checkerframework.checker.lock.qual.Holding;

import java.util.function.Function;
import java.util.function.Supplier;

public class GuardSatisfiedMethodRef {
    interface I {}

    final Object lock = new Object();

    @GuardedBy("lock") Object guarded = new Object();

    @SuppressWarnings("rawtypes")
    void unbound() {
        Function<String, Integer> a = String::length;
        Function<String, Class> b = String::getClass;
        Function<Object, Class> c = Object::getClass;
        Function<Runnable, Class> d = Runnable::getClass;
        Function<Runnable, String> e = Runnable::toString;
        Function<I, Integer> f = I::hashCode;
        Function<GuardSatisfiedMethodRef, Class> g = GuardSatisfiedMethodRef::getClass;
        Function<GuardSatisfiedMethodRef, Integer> h = GuardSatisfiedMethodRef::m;
    }

    @SuppressWarnings("rawtypes")
    Supplier<Class> bound(I i) {
        return i::getClass;
    }

    @SuppressWarnings("rawtypes")
    Supplier<Class> boundGuarded() {
        // The function may be invoked when the lock is not held.
        // :: error: (methodref.receiver.bound.invalid)
        return guarded::getClass;
    }

    int m(@GuardSatisfied GuardSatisfiedMethodRef this) {
        return 0;
    }

    static class C {
        int m(@GuardSatisfied C this) {
            return 0;
        }
    }

    interface F<A extends @GuardedByUnknown Object> {
        int apply(A a);
    }

    Supplier<Integer> boundClassType(C c) {
        return c::m;
    }

    Supplier<Integer> explicitlyUnguarded(@GuardedBy({}) C c) {
        return c::m;
    }

    static class D extends C {
        void thisAndSuper() {
            Supplier<Integer> a = this::m;
            Supplier<Integer> b = super::m;
        }

        void guardedThis(@GuardedBy("lock") D this) {
            // :: error: (methodref.receiver.bound.invalid)
            Supplier<Integer> a = this::m;
        }

        final Object lock = new Object();
    }

    void unboundGuarded() {
        // :: error: (methodref.receiver.invalid)
        F<@GuardedBy("lock") C> f = C::m;
    }

    Supplier<Integer> unknownReceiver(@GuardedByUnknown C c) {
        // :: error: (methodref.receiver.bound.invalid)
        return c::m;
    }

    <T extends @GuardedBy("lock") C> Supplier<Integer> typeVariable(T t) {
        // :: error: (methodref.receiver.bound.invalid)
        return t::m;
    }

    @Holding("lock")
    int held(@GuardSatisfied GuardSatisfiedMethodRef this) {
        return 0;
    }

    void holding() {
        // The function may be invoked when the lock is not held.
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Integer> a = this::held;
        // :: error: (contracts.precondition.methodref.invalid)
        Function<GuardSatisfiedMethodRef, Integer> b = GuardSatisfiedMethodRef::held;
    }

    @net.jcip.annotations.GuardedBy("lock") int heldJcip(@GuardSatisfied GuardSatisfiedMethodRef this) {
        return 0;
    }

    void holdingJcip() {
        // :: error: (contracts.precondition.methodref.invalid)
        Supplier<Integer> a = this::heldJcip;
        // :: error: (contracts.precondition.methodref.invalid)
        Function<GuardSatisfiedMethodRef, Integer> b = GuardSatisfiedMethodRef::heldJcip;
    }
}
