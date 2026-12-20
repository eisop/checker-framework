// The uses of a variable declared using `var` are analyzed again when the type of its initializer
// changes in a loop, but not in a block that is reachable only through an ignored exception.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.calledmethods.qual.CalledMethods;

import java.util.Collections;
import java.util.List;

class VarIgnoredException {
    interface Obj {
        void foo();

        void use(@CalledMethods("foo") Obj this);
    }

    static <T> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    void ignoredException(boolean b, Obj o, Obj other, Obj p) {
        o.foo();
        while (b) {
            var x = single(o);
            try {
                p.foo();
            } catch (NullPointerException ex) {
                // :: error: (finalizer.invocation.invalid)
                x.get(0).use();
            }
            o = other;
        }
    }

    void reachableUse(boolean b, Obj o, Obj other) {
        o.foo();
        while (b) {
            var x = single(o);
            // :: error: (finalizer.invocation.invalid)
            x.get(0).use();
            o = other;
        }
    }
}
