// A requirement that cannot be expressed at a call, because it names a lock of the enclosing
// instance of the receiver, is satisfied by an argument whose type is the bottom type.

import org.checkerframework.checker.lock.qual.GuardedBy;

class EisopIssue3075 {
    final Object lock = new Object();

    class Inner {
        void sink(@GuardedBy("lock") Object p) {}

        void qualified(@GuardedBy("EisopIssue3075.this.lock") Object p) {}

        void second(Object o, @GuardedBy("lock") Object p) {}

        void varargs(@GuardedBy("lock") Object... p) {}
    }

    static void nullArgument(Inner i, Object o) {
        i.sink(null);
        i.sink((null));
        i.qualified(null);
        i.second(o, null);
        i.varargs(null, null);
    }

    static void otherArgument(Inner i, Object o) {
        // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
        i.sink(o);
        // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
        i.varargs(null, o);
    }
}
