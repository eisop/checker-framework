// The receiver of `Outer.super.f` and `Outer.super.m()` is that of the method of Outer, also if the
// local class has the same superclass as Outer.

import org.checkerframework.checker.lock.qual.GuardedBy;

class QualifiedSuperReceiver {
    static final Object lock = new Object();

    static class Base {
        Object f = new Object();

        void m() {}
    }

    static class Outer extends Base {
        void guardedOuter(@GuardedBy("QualifiedSuperReceiver.lock") Outer this) {
            class Local extends Base {
                void k() {
                    // :: error: (lock.not.held)
                    Object o1 = Outer.super.f;
                    // :: error: (method.invocation.invalid)
                    Outer.super.m();
                    Object o2 = super.f;
                    super.m();
                }
            }
        }

        void guardedLocal() {
            class Local extends Base {
                void k(@GuardedBy("QualifiedSuperReceiver.lock") Local this) {
                    Object o1 = Outer.super.f;
                    Outer.super.m();
                    // :: error: (lock.not.held)
                    Object o2 = super.f;
                    // :: error: (method.invocation.invalid)
                    super.m();
                }
            }
        }
    }
}
