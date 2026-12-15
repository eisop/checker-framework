// A wildcard with an extends bound for a type parameter that is bounded by another type parameter
// is
// within the bound if its capture is: the capture of X has the greatest lower bound of the
// wildcard's
// bound and the capture of Y.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2918 {
    static class C<X extends Y, Y> {}

    static class T<X extends Y, Y extends @Untainted Object> {}

    void unbounded(C<? extends @Untainted Object, ?> c, C<? extends @Tainted Object, ?> d) {}

    void bounded(T<? extends @Untainted Object, ?> t, T<? extends @Tainted Object, ?> u) {}
}
