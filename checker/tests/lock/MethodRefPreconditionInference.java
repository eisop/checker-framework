// The precondition of the method that a method reference refers to is reported also if type
// argument inference for the method reference fails, and also if that failure is suppressed.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;
import org.checkerframework.checker.lock.qual.Holding;

public class MethodRefPreconditionInference {
    final Object lock = new Object();
    final Object otherLock = new Object();

    @Holding("lock")
    <T extends @GuardedBy("lock") Object> T held(T t) {
        lock.notify();
        return t;
    }

    interface Id<A extends @GuardedByUnknown Object> {
        A apply(A a);
    }

    void suppressedInferenceFailure() {
        @SuppressWarnings("lock:type.arguments.not.inferred")
        // :: error: (contracts.precondition.methodref.invalid)
        Id<@GuardedBy("otherLock") Object> f = this::held;
    }

    void inferenceFailure() {
        // :: error: (contracts.precondition.methodref.invalid) :: error:
        // (type.arguments.not.inferred)
        Id<@GuardedBy("otherLock") Object> f = this::held;
    }
}
