// A dependent type annotation of a method called through `super` refers to calls in its
// declaration. A call of a final method keeps `super`, which selects that method; a call of another
// method dispatches dynamically, so it is written with `this` unless the class declares a method
// of the same name, which `this` could select instead. Then the expression is unknown and equals
// no written expression.

import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.framework.testchecker.javaexpression.qual.FlowExp;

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
}
