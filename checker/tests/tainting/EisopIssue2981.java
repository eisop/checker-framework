// Type argument inference gives the type variable that it creates for the capture of a wildcard
// the lower bound of that capture. A capture of `@Tainted ? extends @Tainted List<X>` has a
// `@Tainted` lower bound, so the argument and the parameter types are the same.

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

    static <A> A get(Box<A> b) {
        return b.get();
    }

    void exactWildcard() {
        get(exact());
    }
}
