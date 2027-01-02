// A `@GuardedBy` annotation of a method called through `super` that refers to a method of a name
// that the subclass also declares cannot be expressed at the call. It must not become a lock
// expression that
// equals another such expression.

import org.checkerframework.checker.lock.qual.GuardedBy;
import org.checkerframework.dataflow.qual.Pure;

public class SuperCallUnknownLock {
    static class Base {
        final Object lockA = new Object();
        final Object lockB = new Object();

        @Pure
        Object a() {
            return lockA;
        }

        @Pure
        Object b() {
            return lockB;
        }

        @GuardedBy("a()") Object source() {
            throw new Error();
        }

        void sink(@GuardedBy("b()") Object value) {}

        void sinkA(@GuardedBy("a()") Object value) {}
    }

    static class Sub extends Base {
        @Pure
        Object a(int i) {
            return lockB;
        }

        @Pure
        Object b(int i) {
            return lockA;
        }

        void test() {
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sink(super.source());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sinkA(super.source());
        }
    }

    static class NoOverload extends Base {
        void test() {
            super.sinkA(super.source());
            // :: error: (argument.type.incompatible)
            super.sink(super.source());
        }
    }
}
