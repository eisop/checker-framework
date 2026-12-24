// An expression of a dependent type annotation that cannot be expressed where the annotated method,
// constructor, or field is used makes the primary annotation of a result guarantee nothing. Every
// other such annotation can be a requirement: it is reported, even if another annotation has the
// same text.

import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.framework.testchecker.javaexpression.qual.FlowExp;

import java.util.List;

public class InexpressibleExpressions {
    static class Base {
        @FlowExp("a(\"x\")")
        Object f;

        @FlowExp("a(\"x\")")
        Object g;

        @FlowExp("a(\"x\")")
        int n;

        List<@FlowExp("a(\"x\")") Object> list;

        @FlowExp("a(\"x\")")
        Object[] array;

        @Pure
        Object a(Object o) {
            return o;
        }

        @FlowExp("a(#1)") Object source(Object x) {
            throw new Error();
        }

        List<@FlowExp("a(#1)") Object> listSource(Object x) {
            throw new Error();
        }

        @FlowExp("a(#1)") Object[] arraySource(Object x) {
            throw new Error();
        }

        void sink(Object x, @FlowExp("a(#1)") Object value) {}

        void listSink(Object x, List<@FlowExp("a(#1)") Object> values) {}
    }

    // `a` of the declarations could select `a(String)` of `Overloads`, so the annotations cannot be
    // expressed at a use through `super`.
    static class Overloads extends Base {
        @Pure
        Object a(String s) {
            return s;
        }

        void results(Object x) {
            // The result guarantees nothing.
            Object o = super.source(x);
            @FlowExp("a(x)") Object p;
            // :: error: (assignment.type.incompatible)
            p = super.source(x);
            o = super.f;
        }

        // Annotations with the same text in two declarations, at two calls with different
        // arguments, are not the same.
        void differentArguments(Object x, Object y) {
            // :: error: (expression.unparsable.type.invalid)
            // :: error: (expression.unparsable.type.invalid)
            super.listSink(y, super.listSource(x));
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sink(y, super.source(x));
        }

        void containers(Object x, Object o) {
            // :: error: (expression.unparsable.type.invalid)
            List<? extends Object> l = super.listSource(x);
            // :: error: (expression.unparsable.type.invalid)
            Object[] a = super.arraySource(x);
            a[0] = o;
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.list.add(o);
            // :: error: (assignment.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.array[0] = o;
        }

        void fields(Object o) {
            // :: error: (expression.unparsable.type.invalid)
            super.f = super.g;
            // :: error: (compound.assignment.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.n += 1;
            // :: error: (unary.increment.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.n++;
            // :: error: (assignment.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            (super.f) = o;
            // :: error: (expression.unparsable.type.invalid)
            // :: error: (expression.unparsable.type.invalid)
            super.list = super.list;
        }
    }

    // Without an overload, `a` of the declarations is `this.a` at a use through `super`.
    static class NoOverloads extends Base {
        void test(Object x, Object y) {
            super.sink(x, super.source(x));
            // :: error: (argument.type.incompatible)
            super.sink(y, super.source(x));
            super.listSink(x, super.listSource(x));
            // :: error: (argument.type.incompatible)
            super.listSink(y, super.listSource(x));
            super.f = super.g;
            super.list.add(super.f);
        }
    }

    // `a` of the declarations could select `a(String)` of `Overloads`, a superclass below `Base`.
    static class IntermediateOverloads extends Overloads {
        void test(Object x, Object y) {
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sink(y, super.source(x));
            // :: error: (expression.unparsable.type.invalid)
            super.f = super.g;
        }
    }

    static class GenericBase<T> {
        T t;

        List<T> list;

        @FlowExp("this.a(\"x\")")
        Object f;

        @Pure
        Object a(Object o) {
            return o;
        }
    }

    // The type argument replaces `T` in the types of the fields, which are viewpoint-adapted at an
    // access through `super`.
    static class GenericOverloads extends GenericBase<@FlowExp("this.a(\"x\")") Object> {
        @Pure
        Object a(String s) {
            return s;
        }

        void test() {
            // :: error: (expression.unparsable.type.invalid)
            super.t = super.f;
            // :: error: (expression.unparsable.type.invalid)
            super.list.add(super.f);
            Object o = super.t;
            // The assignment is safe.  The annotation of the type argument is about `a(String)`,
            // but
            // at a field access, it is parsed as if it were written in GenericBase, where it is
            // about `a(Object)`.  That method cannot be expressed here.
            @FlowExp("this.a(\"x\")")
            // :: error: (assignment.type.incompatible)
            Object p = this.t;
        }
    }

    static class GenericNoOverloads extends GenericBase<@FlowExp("this.a(\"x\")") Object> {
        void test() {
            super.t = super.f;
            super.list.add(super.f);
            Object o = super.t;
        }
    }
}
