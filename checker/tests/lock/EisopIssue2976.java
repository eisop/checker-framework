// `this` and `Outer.this` are different locks: holding one does not satisfy a `@GuardedBy("this")`
// or `@Holding("this")` that refers to the other.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.checker.lock.qual.Holding;

public class EisopIssue2976 {
    @GuardedBy("this") Object o = new Object();

    @Holding("this")
    void needThis() {}

    class Inner {
        @GuardedBy("this") Object i = new Object();

        @Holding("this")
        void needInnerThis() {}

        void outerLockForInnerField() {
            synchronized (EisopIssue2976.this) {
                // :: error: (lock.not.held)
                i.toString();
            }
        }

        void innerLockForOuterField() {
            synchronized (this) {
                // :: error: (lock.not.held)
                o.toString();
            }
        }

        void outerLockForInnerMethod() {
            synchronized (EisopIssue2976.this) {
                // :: error: (contracts.precondition.not.satisfied)
                needInnerThis();
            }
        }

        void innerLockForOuterMethod() {
            synchronized (this) {
                // :: error: (contracts.precondition.not.satisfied)
                needThis();
            }
        }

        void innerLock() {
            synchronized (this) {
                i.toString();
                needInnerThis();
            }
        }

        void outerLock() {
            synchronized (EisopIssue2976.this) {
                o.toString();
                needThis();
            }
        }

        void bothLocks() {
            synchronized (this) {
                synchronized (EisopIssue2976.this) {
                    i.toString();
                    o.toString();
                    needInnerThis();
                    needThis();
                }
            }
        }
    }
}
