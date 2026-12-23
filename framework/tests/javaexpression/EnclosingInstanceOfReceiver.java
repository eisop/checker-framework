// A dependent type annotation that names the `this` of an enclosing class, such as `Outer.this.f`,
// is about the enclosing instance of the receiver of a call. If the receiver is not a `this`
// reference, but for example a parameter `i`, that enclosing instance cannot be named, and the
// annotation must not refer to the receiver or to the `this` of the caller.

import org.checkerframework.framework.testchecker.javaexpression.qual.FlowExp;

public class EnclosingInstanceOfReceiver {
    Object f = new Object();

    class Inner extends EnclosingInstanceOfReceiver {
        @FlowExp("EnclosingInstanceOfReceiver.this.f") Object outerF() {
            throw new Error();
        }

        void sink(@FlowExp("EnclosingInstanceOfReceiver.this.f") Object o) {}
    }

    void use(Inner i) {
        @FlowExp("this.f") Object a;
        // :: error: (assignment.type.incompatible)
        a = i.outerF();
        @FlowExp("i.f") Object b;
        // :: error: (assignment.type.incompatible)
        b = i.outerF();
    }

    // The enclosing instances of `i` and `j` can differ, so the requirement of `j.sink` cannot be
    // expressed here, and the result of `i.outerF()` guarantees nothing.
    void twoReceivers(Inner i, Inner j) {
        // :: error: (argument.type.incompatible)
        // :: error: (expression.unparsable.type.invalid)
        j.sink(i.outerF());
    }
}
