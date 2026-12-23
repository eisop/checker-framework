// A dependent type annotation of a method called through `super` refers to calls in its
// declaration. A call of a final method keeps `super`, which selects that method; a call of another
// method dispatches dynamically, so it is written with `this` unless the class declares a method
// of the same name, which `this` could select instead. Then the annotation cannot be expressed at
// the call: the result guarantees nothing, and a requirement of a parameter or of a type argument
// is reported.

import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.framework.testchecker.javaexpression.qual.FlowExp;

import java.util.List;

public class SuperCallMethods {
    static class Base {
        @Pure
        final Object fm(Object o) {
            return o;
        }

        @Pure
        Object vm(Object o) {
            return o;
        }

        @FlowExp("fm(\"x\")")
        Object finalCall() {
            throw new Error();
        }

        @FlowExp("vm(\"x\")")
        Object virtualCall() {
            throw new Error();
        }
    }

    static class Overloads extends Base {
        @Pure
        Object fm(String s) {
            return s;
        }

        @Pure
        Object vm(String s) {
            return s;
        }

        void test() {
            @FlowExp("super.fm(\"x\")")
            Object a;
            a = super.finalCall();
            @FlowExp("fm(\"x\")")
            Object b;
            // :: error: (assignment.type.incompatible)
            b = super.finalCall();
            @FlowExp("vm(\"x\")")
            Object c;
            // :: error: (assignment.type.incompatible)
            c = super.virtualCall();
            @FlowExp("super.vm(\"x\")")
            Object d;
            // :: error: (assignment.type.incompatible)
            d = super.virtualCall();
        }
    }

    static class NoOverloads extends Base {
        void test() {
            @FlowExp("super.fm(\"x\")")
            Object a;
            a = super.finalCall();
            @FlowExp("vm(\"x\")")
            Object c;
            c = super.virtualCall();
            @FlowExp("super.vm(\"x\")")
            Object d;
            // :: error: (assignment.type.incompatible)
            d = super.virtualCall();
        }
    }

    // Two expressions that cannot be expressed at the call are not the same.
    static class PairBase {
        @Pure
        Object a(Object o) {
            return o;
        }

        @Pure
        Object b(Object o) {
            return o;
        }

        @FlowExp("a(\"x\")")
        Object source() {
            throw new Error();
        }

        @FlowExp("a(\"x\").hashCode()")
        Object nestedSource() {
            throw new Error();
        }

        void sink(@FlowExp("b(\"x\")") Object value) {}

        void sinkA(@FlowExp("a(\"x\")") Object value) {}

        void nestedSink(@FlowExp("b(\"x\").hashCode()") Object value) {}

        List<@FlowExp("a(\"x\")") Object> list() {
            throw new Error();
        }
    }

    static class PairOverloads extends PairBase {
        @Pure
        Object a(String s) {
            return s;
        }

        @Pure
        Object b(String s) {
            return s;
        }

        void test() {
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sink(super.source());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.sinkA(super.source());
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.nestedSink(super.nestedSource());
        }

        // A type argument of the result is a requirement of the list, which is reported.
        void addToList(@FlowExp("a(\"x\")") Object o) {
            // :: error: (argument.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            super.list().add(o);
        }
    }

    static class PairNoOverloads extends PairBase {
        void test() {
            super.sinkA(super.source());
            // :: error: (argument.type.incompatible)
            super.sink(super.source());
            // :: error: (argument.type.incompatible)
            super.nestedSink(super.nestedSource());
        }
    }
}
