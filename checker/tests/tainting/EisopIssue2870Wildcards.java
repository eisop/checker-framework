// @below-java10-jdk-skip-test The test uses var.

// The lub of two nested wildcards is computed with asSuper, also if the extends bound of one is not
// a subtype of the bound of its type parameter.

import java.util.List;

public class EisopIssue2870Wildcards {
    static class Bnd<T extends CharSequence> {}

    static class Cmp<T extends Comparable<? super T>> {}

    static class Dep<A extends Number, B extends A> {}

    void explicitObject(boolean c, List<Bnd<?>> p, List<Bnd<? extends Object>> q) {
        var v = c ? p : q;
    }

    void explicitUnrelated(boolean c, List<Cmp<?>> p, List<Cmp<? extends Number>> q) {
        var v = c ? p : q;
    }

    // The bound of the type parameter is another type parameter.
    void dependentBound(
            boolean c, List<Dep<Number, ? extends Integer>> p, List<Dep<Integer, ?>> q) {
        var v = c ? p : q;
    }
}
