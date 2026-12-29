// The enclosing instance of a local or anonymous class is the receiver of the method that declares
// the class. It has the type of that receiver: the class may not capture a @GuardSatisfied
// receiver, and uses a guarded receiver only if its lock is held.

import org.checkerframework.checker.lock.qual.GuardSatisfied;
import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.GuardedByUnknown;

public class EisopIssue2863 {
    final Object lock = new Object();
    static final Object staticLock = new Object();

    Object field;

    void unguarded() {}

    void satisfied(@GuardSatisfied EisopIssue2863 this) {}

    class Member {
        void unguardedMember() {}
    }

    // An unguarded receiver.

    void unguardedReceiver() {
        Runnable r =
                new Runnable() {
                    Object inner = field;

                    @Override
                    public void run() {
                        EisopIssue2863.this.unguarded();
                        unguarded();
                        EisopIssue2863.this.satisfied();
                        satisfied();
                        field = EisopIssue2863.this.field;
                        @GuardedBy({}) EisopIssue2863 o = EisopIssue2863.this;
                        Runnable s = () -> unguarded();
                    }
                };
        class Local {
            void m() {
                unguarded();
                new Member().unguardedMember();
            }
        }
    }

    // A @GuardSatisfied receiver.

    void guardSatisfiedAnonymous(@GuardSatisfied EisopIssue2863 this) {
        // :: error: (method.invocation.invalid)
        unguarded();
        satisfied();
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        // :: error: (guardsatisfied.capture.disallowed)
                        // :: error: (method.invocation.invalid)
                        EisopIssue2863.this.unguarded();
                        // :: error: (guardsatisfied.capture.disallowed)
                        // :: error: (method.invocation.invalid)
                        unguarded();
                        // :: error: (guardsatisfied.capture.disallowed)
                        EisopIssue2863.this.satisfied();
                        // :: error: (guardsatisfied.capture.disallowed)
                        satisfied();
                        // :: error: (guardsatisfied.capture.disallowed)
                        Object o = field;
                        // :: error: (guardsatisfied.capture.disallowed)
                        o = EisopIssue2863.this.field;
                        // The instance of the anonymous class is not guarded.
                        this.run();
                        run();
                    }
                };
    }

    void guardSatisfiedLocal(@GuardSatisfied EisopIssue2863 this) {
        class Local {
            // :: error: (guardsatisfied.capture.disallowed)
            Object inField = field;

            Local() {
                // :: error: (guardsatisfied.capture.disallowed)
                satisfied();
            }

            void m() {
                // :: error: (guardsatisfied.capture.disallowed)
                satisfied();
                class Nested {
                    void n() {
                        // :: error: (guardsatisfied.capture.disallowed)
                        satisfied();
                        // :: error: (guardsatisfied.capture.disallowed)
                        EisopIssue2863.this.satisfied();
                        // The instance of Local is not guarded.
                        m();
                        Local.this.m();
                    }
                }
                // :: error: (guardsatisfied.capture.disallowed)
                Runnable r = () -> satisfied();
                Runnable s = () -> m();
            }

            class MemberOfLocal {
                void k() {
                    // :: error: (guardsatisfied.capture.disallowed)
                    satisfied();
                    // :: error: (guardsatisfied.capture.disallowed)
                    EisopIssue2863.this.satisfied();
                }
            }
        }
    }

    void guardSatisfiedLambda(@GuardSatisfied EisopIssue2863 this) {
        // :: error: (guardsatisfied.capture.disallowed)
        Runnable q = () -> EisopIssue2863.this.satisfied();
        Runnable r =
                () -> {
                    class InLambda {
                        void m() {
                            // :: error: (guardsatisfied.capture.disallowed)
                            satisfied();
                        }
                    }
                };
    }

    // A @GuardedBy receiver.

    void guardedAnonymous(@GuardedBy("lock") EisopIssue2863 this) {
        // :: error: (method.invocation.invalid)
        unguarded();
        // :: error: (lock.not.held)
        satisfied();
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        // :: error: (method.invocation.invalid)
                        EisopIssue2863.this.unguarded();
                        // :: error: (method.invocation.invalid)
                        unguarded();
                        // :: error: (lock.not.held)
                        EisopIssue2863.this.satisfied();
                        // :: error: (lock.not.held)
                        satisfied();
                        // :: error: (lock.not.held)
                        Object o = field;
                        // :: error: (lock.not.held)
                        o = EisopIssue2863.this.field;
                        // :: error: (assignment.type.incompatible)
                        @GuardedBy({}) EisopIssue2863 e = EisopIssue2863.this;
                        this.run();
                        run();
                    }
                };
    }

    // The lock of the enclosing instance is a field of the enclosing instance, not the field of
    // the same name of the local class.
    void guardedShadowedLock(@GuardedBy("lock") EisopIssue2863 this) {
        class Local {
            final Object lock = new Object();

            void m() {
                synchronized (lock) {
                    // :: error: (lock.not.held)
                    satisfied();
                    // :: error: (lock.not.held)
                    EisopIssue2863.this.satisfied();
                }
            }
        }
    }

    void guardedByStatic(@GuardedBy("EisopIssue2863.staticLock") EisopIssue2863 this) {
        // :: error: (method.invocation.invalid)
        unguarded();
        synchronized (staticLock) {
            satisfied();
        }
        class Local {
            void m() {
                // :: error: (method.invocation.invalid)
                unguarded();
                // :: error: (lock.not.held)
                satisfied();
                synchronized (staticLock) {
                    // :: error: (method.invocation.invalid)
                    unguarded();
                    satisfied();
                    EisopIssue2863.this.satisfied();
                    Object o = field;
                    o = EisopIssue2863.this.field;
                    class Nested {
                        void n() {
                            // :: error: (method.invocation.invalid)
                            EisopIssue2863.this.unguarded();
                        }
                    }
                }
                Runnable r =
                        () -> {
                            // :: error: (lock.not.held)
                            satisfied();
                            synchronized (staticLock) {
                                satisfied();
                            }
                        };
            }
        }
    }

    // A store does not distinguish `this` from an enclosing instance, so a lock that is the
    // enclosing instance is not known to be held in the class.
    void guardedByThis(@GuardedBy("this") EisopIssue2863 this) {
        synchronized (this) {
            satisfied();
        }
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        synchronized (this) {
                            // :: error: (lock.not.held)
                            satisfied();
                        }
                        synchronized (EisopIssue2863.this) {
                            // :: error: (lock.not.held)
                            satisfied();
                        }
                        synchronized (this) {
                            // :: error: (lock.not.held)
                            Object o = EisopIssue2863.this.field;
                            // :: error: (lock.not.held)
                            Object p = (EisopIssue2863.this).field;
                        }
                    }
                };
    }

    void guardedByUnknown(@GuardedByUnknown EisopIssue2863 this) {
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        // :: error: (method.invocation.invalid)
                        unguarded();
                        // :: error: (method.invocation.invalid)
                        EisopIssue2863.this.unguarded();
                    }
                };
    }

    // In a constructor and in an initializer, the enclosing instance is unguarded.

    EisopIssue2863() {
        Runnable r =
                new Runnable() {
                    @Override
                    public void run() {
                        unguarded();
                        EisopIssue2863.this.unguarded();
                        Object o = field;
                    }
                };
    }

    Runnable initialized =
            new Runnable() {
                @Override
                public void run() {
                    unguarded();
                    EisopIssue2863.this.unguarded();
                    Object o = field;
                }
            };

    // A member class does not capture the receiver of a method.
    class Inner {
        void m() {
            unguarded();
            EisopIssue2863.this.unguarded();
            Runnable r =
                    new Runnable() {
                        @Override
                        public void run() {
                            unguarded();
                            EisopIssue2863.this.unguarded();
                        }
                    };
        }
    }
}

interface EisopIssue2863Interface {
    default void satisfied(@GuardSatisfied EisopIssue2863Interface this) {}
}

// `I.super` is `this`.
class EisopIssue2863Implementation implements EisopIssue2863Interface {
    void lambda(@GuardSatisfied EisopIssue2863Implementation this) {
        // :: error: (guardsatisfied.capture.disallowed)
        Runnable r = () -> EisopIssue2863Interface.super.satisfied();
        EisopIssue2863Interface.super.satisfied();
    }
}
