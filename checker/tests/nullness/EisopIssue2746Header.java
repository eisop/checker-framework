// A simple name in the header of a class is looked up without the members that the class inherits,
// and a private member class is not inherited: in both cases, the enclosing type of Inner is
// EisopIssue2746Header<T>, so a null argument for T is rejected.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2746Header<T extends @Nullable Object> {
    T t;

    EisopIssue2746Header(T t) {
        this.t = t;
    }

    class Inner {
        void set(T v) {}
    }

    private class Hidden {
        void set(T v) {}
    }

    class Nested<X extends Inner> extends EisopIssue2746Header<@Nullable T> {
        Nested() {
            super(null);
        }

        void viaClassBound(X x) {
            // :: error: (argument.type.incompatible)
            x.set(null);
        }

        <Y extends Inner> void viaMethodBound(Y y) {
            y.set(null);
        }

        void inherited(Inner inner) {
            inner.set(null);
        }

        void notInherited(Hidden hidden) {
            // :: error: (argument.type.incompatible)
            hidden.set(null);
        }
    }
}
