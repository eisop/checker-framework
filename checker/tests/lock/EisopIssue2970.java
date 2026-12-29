// A lambda expression or the code of a local or anonymous class may run after the locks that are
// held where it is declared have been released, so it starts with no lock held.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.Holding;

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

    // A precondition and the `synchronized` modifier of a method hold on entry.
    void preconditions() {
        synchronized (lock) {
            Object r =
                    new Object() {
                        @Holding("lock")
                        void holding() {
                            f.toString();
                        }

                        @Holding("EisopIssue2970.STATIC_LOCK")
                        void holdingStatic() {
                            sf.toString();
                        }
                    };
            class L {
                @GuardedBy("this") Object g = new Object();

                synchronized void synchronizedMethod() {
                    g.toString();
                }

                void notSynchronized() {
                    // :: error: (lock.not.held)
                    g.toString();
                }
            }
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

    @GuardedBy("this") Object g = new Object();

    synchronized void lambdaInSynchronizedMethod() {
        g.toString();
        // :: error: (lock.not.held)
        Runnable l = () -> g.toString();
    }

    void lambdaWithParameterLock(final Object l, @GuardedBy("#1") Object o) {
        synchronized (l) {
            o.toString();
            // :: error: (lock.not.held)
            Runnable r = () -> o.toString();
            Runnable held =
                    () -> {
                        synchronized (l) {
                            o.toString();
                        }
                    };
            Runnable anonymous =
                    new Runnable() {
                        @Override
                        public void run() {
                            // :: error: (lock.not.held)
                            o.toString();
                        }
                    };
        }
    }
}
