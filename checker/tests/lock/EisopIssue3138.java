// An anonymous class that is created in an initializer of another anonymous or local class.

import org.checkerframework.checker.lock.qual.GuardedBy;

class EisopIssue3138 {
    static final Object lock = new Object();

    Object f = new Object();

    void initializers() {
        Object field =
                new Object() {
                    Object nested = new Object() {};
                };
        Object block =
                new Object() {
                    {
                        new Object() {};
                    }
                };
        class Local {
            Object nested =
                    new Object() {
                        Object deeper = new Object() {};
                    };
        }
        Runnable lambda =
                () -> {
                    new Object() {
                        Object nested = new Object() {};
                    };
                };
    }

    class Member {
        Object nested =
                new Object() {
                    Object deeper = new Object() {};
                };
    }

    // The enclosing instance of the nested classes is still the receiver of the method.
    void guarded(@GuardedBy("lock") EisopIssue3138 this) {
        new Object() {
            Object nested =
                    new Object() {
                        // :: error: (lock.not.held)
                        Object g = f;
                        // :: error: (lock.not.held)
                        Object h = EisopIssue3138.this.f;
                    };
        };
    }

    void notGuarded() {
        new Object() {
            Object nested =
                    new Object() {
                        Object g = f;
                        Object h = EisopIssue3138.this.f;
                    };
        };
    }
}
