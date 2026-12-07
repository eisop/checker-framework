// A method reference to a method with a @GuardSatisfied receiver, such as getClass, is accepted if
// the receiver is guarded by no lock, as the corresponding method invocation is.

import org.checkerframework.checker.lock.qual.GuardSatisfied;
import org.checkerframework.checker.lock.qual.GuardedBy;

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
}
