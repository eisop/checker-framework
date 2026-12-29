// A field that is guarded by a call of a method of an enclosing class can be accessed in an inner
// class, an anonymous class, or a lambda that holds the lock.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.Holding;
import org.checkerframework.dataflow.qual.Pure;

public class GuardedByMethodOfEnclosingClass {
    final Object lock = new Object();

    @Pure
    Object getLock() {
        return lock;
    }

    @GuardedBy("getLock()") Object data = new Object();

    @GuardedBy("this.getLock()") Object data2 = new Object();

    @Holding("getLock()")
    void needsLock() {}

    void sameClass() {
        synchronized (getLock()) {
            data.toString();
            data2.toString();
            needsLock();
        }
    }

    class Inner {
        void implicit() {
            synchronized (getLock()) {
                data.toString();
                data2.toString();
                GuardedByMethodOfEnclosingClass.this.data.toString();
                needsLock();
                GuardedByMethodOfEnclosingClass.this.needsLock();
            }
        }

        void explicit() {
            synchronized (GuardedByMethodOfEnclosingClass.this.getLock()) {
                data.toString();
                needsLock();
            }
        }

        void notHeld() {
            // :: error: (lock.not.held)
            data.toString();
            // :: error: (contracts.precondition.not.satisfied)
            needsLock();
        }
    }

    void lambda() {
        Runnable r =
                () -> {
                    synchronized (getLock()) {
                        data.toString();
                        needsLock();
                    }
                };
    }

    void anonymous() {
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (getLock()) {
                            data.toString();
                            needsLock();
                        }
                    }
                };
    }
}
