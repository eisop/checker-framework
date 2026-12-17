// The code of a local or anonymous class may run after the locks that are held where the class is
// declared have been released, so it starts with no lock held.

import org.checkerframework.checker.lock.qual.GuardedBy;

public class EisopIssue2970 {
    final Object lock = new Object();

    @GuardedBy("lock") Object f = new Object();

    static final Object STATIC_LOCK = new Object();

    static @GuardedBy("EisopIssue2970.STATIC_LOCK") Object sf = new Object();

    void anonymous() {
        synchronized (lock) {
            Runnable r =
                    new Runnable() {
                        @Override
                        public void run() {
                            // :: error: (lock.not.held)
                            f.toString();
                        }
                    };
        }
    }

    void local() {
        synchronized (lock) {
            class L {
                void k() {
                    // :: error: (lock.not.held)
                    f.toString();
                }

                class Member {
                    void m() {
                        // :: error: (lock.not.held)
                        f.toString();
                    }
                }
            }
        }
    }

    void lambdaInAnonymous() {
        synchronized (lock) {
            Runnable r =
                    new Runnable() {
                        @Override
                        public void run() {
                            // :: error: (lock.not.held)
                            Runnable l = () -> f.toString();
                        }
                    };
        }
    }

    void staticLock() {
        synchronized (STATIC_LOCK) {
            Runnable r =
                    new Runnable() {
                        @Override
                        public void run() {
                            // :: error: (lock.not.held)
                            sf.toString();
                        }
                    };
        }
    }

    void heldInside() {
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (lock) {
                            f.toString();
                        }
                        synchronized (STATIC_LOCK) {
                            sf.toString();
                        }
                    }
                };
    }

    void lambda() {
        synchronized (lock) {
            // :: error: (lock.not.held)
            Runnable l = () -> f.toString();
        }
    }
}
