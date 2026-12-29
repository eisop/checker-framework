// The lower bound of the type variable that type argument inference creates for the capture of a
// wildcard whose lower bound has a polymorphic qualifier.

import org.checkerframework.checker.tainting.qual.PolyTainted;
import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

class EisopIssue2981Poly {
    static class Box<E extends @Tainted Object> {}

    static <T> Box<@PolyTainted ? extends @Tainted List<T>> gen(@PolyTainted Object x) {
        throw new Error();
    }

    static <T> @Tainted T tainted() {
        throw new Error();
    }

    static <T> @Untainted T untainted() {
        throw new Error();
    }

    // The lower bound of A is @Tainted, so the method may store a tainted value.
    static <@Tainted A extends @Tainted Object> void taint(Box<A> box) {}

    void taintedArgument(@Tainted Object t) {
        taint(gen(t));
        taint(gen(EisopIssue2981Poly.<Object>tainted()));
        taint(gen(tainted()));
    }

    void untaintedArgument(@Untainted Object u) {
        // :: error: (type.argument.type.incompatible)
        taint(gen(u));
        // :: error: (type.argument.type.incompatible)
        taint(gen(EisopIssue2981Poly.<Object>untainted()));
        // :: error: (argument.type.incompatible)
        taint(gen(untainted()));
    }
}
