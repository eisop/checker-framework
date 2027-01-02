// The receiver of `Outer.super.m()` and `Outer.super::m` is as initialized as `Outer.this`, not as
// the `this` of the inner class.

class QualifiedSuperReceiver {
    static class Base {
        void m() {}
    }

    static class Outer extends Base {
        Object x;

        Outer() {
            class Local extends Base {
                void k() {
                    // :: error: (method.invocation.invalid)
                    Outer.super.m();
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable r = Outer.super::m;
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable s = Outer.this::m;
                    Runnable t = this::m;
                }
            }
            Object o =
                    new Object() {
                        void k() {
                            // :: error: (method.invocation.invalid)
                            Outer.super.m();
                            // :: error: (methodref.receiver.bound.invalid)
                            Runnable r = Outer.super::m;
                        }
                    };
            x = "";
        }

        void initializedOuter() {
            class Local extends Base {
                Object y;

                Local() {
                    Outer.super.m();
                    Runnable r = Outer.super::m;
                    Runnable t = Outer.this::m;
                    // :: error: (initialization.method.invocation.invalid)
                    super.m();
                    // :: error: (methodref.receiver.bound.invalid)
                    Runnable s = super::m;
                    y = "";
                }
            }
        }
    }
}
