// The receiver of `Outer.super.m()` and `Outer.super::m` is that of the method of Outer, not the
// `this` of the local class.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class QualifiedSuperReceiver {
    static class Base {
        void m(@Untainted Base this) {}
    }

    static class Outer extends Base {
        void otherSuperclass(@Tainted Outer this) {
            class Local {
                void k(@Untainted Local this) {
                    // :: error: (method.invocation.invalid)
                    Outer.super.m();
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable r = Outer.super::m;
                }
            }
        }

        void sameSuperclass(@Tainted Outer this) {
            class Local extends Base {
                void k(@Untainted Local this) {
                    // :: error: (method.invocation.invalid)
                    Outer.super.m();
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable r = Outer.super::m;
                    super.m();
                    Runnable s = super::m;
                    Runnable t = Local.super::m;
                }

                void tainted(@Tainted Local this) {
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable s = super::m;
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable t = Local.super::m;
                }
            }
        }
    }
}
