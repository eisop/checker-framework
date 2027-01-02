// A method reference `Outer.super::m` binds the receiver of the method of the outer class. That
// receiver can be @GuardSatisfied although `this` at the method reference is not.

import org.checkerframework.checker.lock.qual.GuardSatisfied;

class EisopIssue3099 {
    static class Base {
        void m(@GuardSatisfied Base this) {}
    }

    static class Outer extends Base {
        Runnable qualifiedSuper(@GuardSatisfied Outer this) {
            class Local {
                Runnable get() {
                    // :: error: (guardsatisfied.capture.disallowed)
                    return Outer.super::m;
                }
            }
            return new Local().get();
        }

        Runnable qualifiedThis(@GuardSatisfied Outer this) {
            class Local extends Base {
                Runnable get() {
                    // :: error: (guardsatisfied.capture.disallowed)
                    return Outer.this::m;
                }
            }
            return new Local().get();
        }

        Runnable qualifiedThisLocalGuardSatisfied() {
            class Local extends Base {
                Runnable get(@GuardSatisfied Local this) {
                    return Outer.this::m;
                }
            }
            return new Local().get();
        }

        Runnable unqualifiedSuper(@GuardSatisfied Outer this) {
            // :: error: (guardsatisfied.capture.disallowed)
            return super::m;
        }

        Runnable notGuardSatisfied() {
            class Local extends Base {
                Runnable qualified() {
                    return Outer.super::m;
                }

                Runnable unqualified() {
                    return super::m;
                }
            }
            return new Local().qualified();
        }

        // The local class has the same superclass as Outer.
        Runnable qualifiedSuperSameBase(@GuardSatisfied Outer this) {
            class Local extends Base {
                Runnable get() {
                    // :: error: (guardsatisfied.capture.disallowed)
                    return Outer.super::m;
                }
            }
            return new Local().get();
        }

        Runnable qualifiedSuperLocalGuardSatisfied() {
            class Local extends Base {
                Runnable get(@GuardSatisfied Local this) {
                    return Outer.super::m;
                }
            }
            return new Local().get();
        }
    }

    interface I {
        default void d(@GuardSatisfied I this) {}
    }

    // `I.super` is `this`, also if an enclosing class implements the interface.
    static class Implementer implements I {
        Runnable guardSatisfied(@GuardSatisfied Implementer this) {
            // :: error: (guardsatisfied.capture.disallowed)
            return I.super::d;
        }

        Runnable notGuardSatisfied() {
            return I.super::d;
        }

        Runnable localGuardSatisfied() {
            class Local implements I {
                Runnable get(@GuardSatisfied Local this) {
                    // :: error: (guardsatisfied.capture.disallowed)
                    return I.super::d;
                }
            }
            return new Local().get();
        }

        Runnable outerGuardSatisfied(@GuardSatisfied Implementer this) {
            class Local implements I {
                Runnable get() {
                    return I.super::d;
                }
            }
            return new Local().get();
        }
    }
}
