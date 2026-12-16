// The types of a method reference and of its functional interface are compared with the
// expressions of their dependent type annotations standardized, so "lock" and "this.lock" denote
// the same type.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByBottom;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;

import java.util.function.Function;

public class MethodRefDependentTypes {
    static class Box<@GuardedByBottom E extends @GuardedByUnknown Object> {}

    final Object lock = new Object();
    final Object otherLock = new Object();

    Box<@GuardedBy("lock") Object> id(Box<@GuardedBy("lock") Object> b) {
        return b;
    }

    <@GuardedByBottom T extends @GuardedByUnknown Object> T gid(T t) {
        return t;
    }

    void methodReferences(MethodRefDependentTypes other) {
        Function<Box<@GuardedBy("lock") Object>, Box<@GuardedBy("lock") Object>> f1 = this::id;
        Function<Box<@GuardedBy("this.lock") Object>, Box<@GuardedBy("this.lock") Object>> f2 =
                this::id;
        Function<Box<@GuardedBy("lock") Object>, Box<@GuardedBy("lock") Object>> f3 = this::gid;
        Function<Box<@GuardedBy("this.lock") Object>, Box<@GuardedBy("this.lock") Object>> f4 =
                this::<Box<@GuardedBy("lock") Object>>gid;
        Function<Box<@GuardedBy("other.lock") Object>, Box<@GuardedBy("other.lock") Object>> f5 =
                other::id;
        Function<Box<@GuardedBy("otherLock") Object>, Box<@GuardedBy("otherLock") Object>> f6 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                this::id;
        Function<Box<@GuardedBy("lock") Object>, Box<@GuardedBy("lock") Object>> f7 =
                // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
                other::id;
    }

    void lambdas() {
        Function<Box<@GuardedBy("lock") Object>, Box<@GuardedBy("this.lock") Object>> f1 =
                (Box<@GuardedBy("lock") Object> b) -> b;
        Function<Box<@GuardedBy("otherLock") Object>, Box<@GuardedBy("lock") Object>> f2 =
                // :: error: (lambda.param.type.incompatible)
                (Box<@GuardedBy("lock") Object> b) -> b;
    }
}
