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
    }
}
