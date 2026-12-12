// A simple name in the header of a class is looked up outside the class: the enclosing type of
// Inner
// in the bound of X is EisopIssue2746Header<T>, so a null argument for T is rejected. As in javac,
// a
// private member class named in a subclass has the subclass as enclosing instance, so its enclosing
// type is EisopIssue2746Header<@Nullable T>.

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

        void privateMember(Hidden hidden) {
            hidden.set(null);
        }

        void privateMemberCreated() {
            Hidden hidden = new Hidden();
            hidden.set(null);
        }
    }

    class NonNullSub extends EisopIssue2746Header<String> {
        NonNullSub() {
            super("");
        }

        void privateMemberCreated() {
            Hidden hidden = new Hidden();
            // :: error: (argument.type.incompatible)
            hidden.set(null);
        }
    }
}
