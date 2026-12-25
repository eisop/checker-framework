// @below-java10-jdk-skip-test

// Tests that a value whose class is not a subclass of an alternative of a union type is compared
// with the least upper bound of the alternatives, including the qualifiers on the type arguments of
// its supertypes.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.ArrayList;
import java.util.List;

class UnionGenericSupertype {
    interface Source<T> {}

    static class A extends RuntimeException implements Source<@Untainted String> {}

    static class B extends RuntimeException implements Source<@Untainted String> {}

    static class Compatible extends RuntimeException implements Source<@Untainted String> {}

    static class Incompatible extends RuntimeException implements Source<@Tainted String> {}

    static <T> List<T> list(T t) {
        return new ArrayList<>();
    }

    void m(RuntimeException r) {
        try {
            m(r);
        } catch (A | B e) {
            var l = list(e);
            l.add(new Compatible());
            // :: error: (argument.type.incompatible)
            l.add(new Incompatible());
        }
    }
}
