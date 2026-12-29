// @below-java17-jdk-skip-test
// An unqualified member of a record has the same receiver as one with an explicit `this`.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public record EisopIssue2835Record(@Nullable Object x) {
    @Pure
    @Nullable Object m() {
        return x;
    }

    @SideEffectFree
    @RequiresNonNull("m()")
    void needM() {}

    @SideEffectFree
    @RequiresNonNull("x()")
    void needX() {}

    void members() {
        if (m() != null) {
            needM();
            this.needM();
            this.m().toString();
        }
        if (x() != null) {
            needX();
            this.x().toString();
        }
        Runnable r =
                () -> {
                    if (this.m() != null) {
                        needM();
                    }
                };
    }

    class Inner {
        void enclosing() {
            if (m() != null) {
                needM();
                EisopIssue2835Record.this.needM();
            }
            if (x() != null) {
                needX();
                EisopIssue2835Record.this.x().toString();
            }
        }
    }
}
