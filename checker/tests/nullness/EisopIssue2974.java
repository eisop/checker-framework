// A private member is not inherited, so an unqualified use of one in an inner class that extends
// the class that declares it has the receiver `Outer.this`, not `this`.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue2974 {
    @Nullable Object f;

    private @Nullable Object pf;

    @Pure
    private @Nullable Object pm() {
        return f;
    }

    @Pure
    @Nullable Object m() {
        return f;
    }

    @SideEffectFree
    @RequiresNonNull("pm()")
    private void needPm() {}

    class Inner extends EisopIssue2974 {
        void implicitThenOuter() {
            if (pm() != null) {
                EisopIssue2974.this.pm().toString();
                EisopIssue2974.this.needPm();
            }
        }

        void outerThenImplicit() {
            if (EisopIssue2974.this.pm() != null) {
                needPm();
                pm().toString();
            }
        }

        void privateField() {
            if (pf != null) {
                EisopIssue2974.this.pf.toString();
            }
            if (EisopIssue2974.this.pf != null) {
                pf.toString();
            }
        }

        // `m()` is inherited, so the unqualified `m()` is `this.m()`, not
        // `EisopIssue2974.this.m()`.
        void inherited() {
            if (m() != null) {
                this.m().toString();
                // :: error: (dereference.of.nullable)
                EisopIssue2974.this.m().toString();
            }
            if (EisopIssue2974.this.m() != null) {
                // :: error: (dereference.of.nullable)
                m().toString();
            }
        }
    }
}
