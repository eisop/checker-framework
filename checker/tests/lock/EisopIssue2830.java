// The receiver of a method reference to a method of an array type is checked, as it is for a
// method of a class.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2830 {
    interface F<A extends @GuardedByUnknown Object, R> {
        R apply(A a);
    }

    final Object lock = new Object();

    void unbound() {
        Function<int[], Class<?>> a = int[]::getClass;
        Function<int[], int[]> b = int[]::clone;
        Function<int[], Integer> c = int[]::hashCode;
        // The function may be invoked when the lock is not held.
        // :: error: (methodref.receiver.invalid)
        F<int @GuardedBy("lock") [], Class<?>> d = int[]::getClass;
        // :: error: (methodref.receiver.invalid) :: error: (methodref.return.invalid)
        F<int @GuardedBy("lock") [], int[]> e = int[]::clone;
    }

    void bound(int[] ints, int @GuardedBy("lock") [] guarded) {
        Supplier<int[]> a = ints::clone;
        Supplier<Class<?>> b = ints::getClass;
        // :: error: (methodref.receiver.bound.invalid) :: error: (methodref.return.invalid)
        Supplier<int[]> c = guarded::clone;
        // :: error: (methodref.receiver.bound.invalid)
        Supplier<Class<?>> d = guarded::getClass;
    }
}
