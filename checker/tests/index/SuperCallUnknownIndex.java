// An index annotation of a method called through `super` that refers to a method that the subclass
// overloads cannot be expressed at the call. It must not become an expression that equals another
// such expression, and a requirement that contains it is reported. Calling
// `new SuperCallUnknownIndex.Sub().test()` or `new SuperCallUnknownIndex.NestedSub().test(...)`
// throws an ArrayIndexOutOfBoundsException.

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
            // :: error: (expression.unparsable.type.invalid)
            super.consume(super.idx());
            // The requirement cannot be expressed here, so not even the matching index satisfies
            // it.
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.consumeA(super.idx());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.consumeSameLen(super.sameLenA());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.consumeSameLenA(super.sameLenA());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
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

    // The annotations of the array components have the same text, but at the two calls they stand
    // for calls with different arguments.
    static class NestedBase {
        @Pure
        int[] a(int[] x) {
            return x;
        }

        @IndexFor("a(#1)") int[] source(int[] x) {
            int i = 0;
            if (i < a(x).length) {
                return new @IndexFor("a(x)") int[] {i};
            }
            throw new IllegalStateException();
        }

        void sink(int[] x, @IndexFor("a(#1)") int[] indices) {
            for (int i : indices) {
                a(x)[i] = 1;
            }
        }
    }

    static class NestedSub extends NestedBase {
        private final int[] other = {};

        @Pure
        int[] a(String s) {
            return other;
        }

        void test(int[] x, int[] y) {
            // :: error: (expression.unparsable.type.invalid)
            // :: error: (expression.unparsable.type.invalid)
            super.sink(y, super.source(x));
        }
    }

    static class NestedNoOverload extends NestedBase {
        void test(int[] x, int[] y) {
            super.sink(x, super.source(x));
            // :: error: (argument.type.incompatible)
            super.sink(y, super.source(x));
        }
    }

    public static void main(String[] args) {
        new Sub().test();
        new NestedSub().test(new int[] {0}, new int[] {});
    }
}
