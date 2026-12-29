// Type argument inference gives the type variable that it creates for the capture of a wildcard
// the lower bound of that capture. A capture of `@Tainted ? extends @Tainted List<X>` has a
// `@Tainted` lower bound, so the argument and the parameter types are the same. A capture of
// `? extends List<X>` has an `@Untainted` lower bound, which is below the lower bound of a
// `@Tainted` type parameter.

import org.checkerframework.checker.tainting.qual.Tainted;

import java.util.List;

class EisopIssue2981 {
    static class Box<E> {
        E get() {
            throw new Error();
        }
    }

    static <X> Box<@Tainted ? extends @Tainted List<X>> exact() {
        throw new Error();
    }

    static <X> Box<? extends List<X>> inexact() {
        throw new Error();
    }

    static <A> A get(Box<A> b) {
        return b.get();
    }

    static <@Tainted A> void taint(Box<A> b) {}

    static class Tainter<@Tainted A> {
        Tainter(Box<A> b) {}
    }

    void exactWildcard() {
        get(exact());
        taint(exact());
        new Tainter<>(exact());
    }

    void inexactWildcard() {
        get(inexact());
        // :: error: (type.argument.type.incompatible)
        taint(inexact());
        // :: error: (type.argument.type.incompatible)
        new Tainter<>(inexact());
    }
}
