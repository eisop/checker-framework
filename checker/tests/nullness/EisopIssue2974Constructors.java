// The receiver of `this()` or `super()` is the object under construction, also if the constructor
// is private and its class encloses the class under construction.

import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2974Constructors {
    @Nullable Object f;

    @Pure
    @Nullable Object m(@UnknownInitialization EisopIssue2974Constructors this) {
        return f;
    }

    @EnsuresNonNull("m()")
    private EisopIssue2974Constructors() {
        f = new Object();
        if (m() == null) {
            throw new IllegalStateException();
        }
    }

    class SuperCall extends EisopIssue2974Constructors {
        SuperCall() {
            super();
            m().toString();
            // :: error: (dereference.of.nullable)
            EisopIssue2974Constructors.this.m().toString();
        }
    }

    class ThisCall extends EisopIssue2974Constructors {
        @EnsuresNonNull("m()")
        private ThisCall() {
            super();
        }

        ThisCall(int i) {
            this();
            m().toString();
            // :: error: (dereference.of.nullable)
            EisopIssue2974Constructors.this.m().toString();
        }
    }
}
