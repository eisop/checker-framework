// An index annotation of a method called through `super` that refers to a method that the subclass
// overloads cannot be expressed at the call. It must not become an expression that equals another
// such expression. Calling `new SuperCallUnknownIndex.Sub().test()` throws an
// ArrayIndexOutOfBoundsException.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.SameLen;
import org.checkerframework.dataflow.qual.Pure;

public class SuperCallUnknownIndex {
    static class Base {
        private final int[] as = {0};
        private final int[] bs = {};

        @Pure
        int[] a(Object o) {
            return as;
        }

        @Pure
        int[] b(Object o) {
            return bs;
        }

        @IndexFor("a(\"x\")")
        int idx() {
            int i = 0;
            if (i < a("x").length) {
                return i;
            }
            throw new IllegalStateException();
        }

        void consume(@IndexFor("b(\"x\")") int i) {
            b("x")[i] = 1;
        }

        void consumeA(@IndexFor("a(\"x\")") int i) {
            a("x")[i] = 1;
        }

        int @SameLen("a(\"x\")") [] sameLenA() {
            return a("x");
        }

        void consumeSameLen(int @SameLen("b(\"x\")") [] arr) {}

        void consumeSameLenA(int @SameLen("a(\"x\")") [] arr) {}

        // The unknown call is a subexpression of the dependent expression.
        @LessThan("a(\"x\").length")
        int lessThanLengthA() {
            int i = 0;
            if (i < a("x").length) {
                return i;
            }
            throw new IllegalStateException();
        }

        void consumeLessThan(@LessThan("b(\"x\").length") int i) {}
    }

    static class Sub extends Base {
        @Pure
        int[] a(String s) {
            return super.a((Object) s);
        }

        @Pure
        int[] b(String s) {
            return super.b((Object) s);
        }

        void test() {
            // :: error: (argument.type.incompatible)
            super.consume(super.idx());
            // The requirement cannot be expressed here, so not even the matching index satisfies
            // it.
            // :: error: (argument.type.incompatible)
            super.consumeA(super.idx());
            // :: error: (argument.type.incompatible)
            super.consumeSameLen(super.sameLenA());
            // :: error: (argument.type.incompatible)
            super.consumeSameLenA(super.sameLenA());
            // :: error: (argument.type.incompatible)
            super.consumeLessThan(super.lessThanLengthA());
        }
    }

    // Without an overload, `a("x")` of the declaration is `this.a("x")` at the call.
    static class NoOverload extends Base {
        void test() {
            super.consumeA(super.idx());
            // :: error: (argument.type.incompatible)
            super.consume(super.idx());
            super.consumeSameLenA(super.sameLenA());
            // :: error: (argument.type.incompatible)
            super.consumeSameLen(super.sameLenA());
            // :: error: (argument.type.incompatible)
            super.consumeLessThan(super.lessThanLengthA());
        }
    }

    public static void main(String[] args) {
        new Sub().test();
    }
}
