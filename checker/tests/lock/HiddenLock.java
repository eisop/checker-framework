// The type of an inherited field names the lock of the superclass, which the subclass can hide.

import org.checkerframework.checker.lock.qual.GuardedBy;

class HiddenLock {
    static class Base {
        final Object lock = new Object();
        final Object otherLock = new Object();

        @GuardedBy("lock") Object data = new Object();

        @GuardedBy("otherLock") Object otherData = new Object();
    }

    static class Sub extends Base {
        final Object lock = new Object();

        void hidden() {
            synchronized (lock) {
                // This holds Sub.lock, not Base.lock.
                // :: error: (expression.unparsable.type.invalid)
                data.toString();
            }
        }

        void notHidden() {
            synchronized (otherLock) {
                otherData.toString();
                otherData = new Object();
            }
            // :: error: (lock.not.held)
            otherData.toString();
        }
    }
}
