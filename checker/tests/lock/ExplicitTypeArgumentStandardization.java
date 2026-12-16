// An expression in a dependent type annotation in an explicit type argument is standardized at the
// invocation, as "lock" to "this.lock", and reported if it cannot be parsed.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByBottom;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;

public class ExplicitTypeArgumentStandardization {
    static class Box<@GuardedByBottom E extends @GuardedByUnknown Object> {}

    final Object lock = new Object();

    <@GuardedByBottom T extends @GuardedByUnknown Object> T id(T t) {
        return t;
    }

    void field(Box<@GuardedBy("lock") Object> b) {
        Box<@GuardedBy("lock") Object> x = this.<Box<@GuardedBy("lock") Object>>id(b);
        Box<@GuardedBy("this.lock") Object> y = this.<Box<@GuardedBy("lock") Object>>id(b);
        Box<@GuardedBy("lock") Object> z = this.<Box<@GuardedBy("this.lock") Object>>id(b);
    }

    void unparsable() {
        // :: error: (expression.unparsable.type.invalid)
        this.<Box<@GuardedBy("nonexistent") Object>>id(null);
    }
}
