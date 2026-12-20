// The least upper bound of a list of the capture of a ? extends wildcard and of a list of the
// capture of a ? super wildcard is List<? extends Object>, with the type arguments of both lists.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

public class EisopIssue2806 {
    static class Elem {}

    static <R> R pick(R s, @Tainted R r) {
        throw new Error();
    }

    void lowerBounds(List<? extends @Tainted Elem> ex, List<? super @Tainted Elem> su) {
        pick(ex, su);
    }

    void reversed(List<? super @Tainted Elem> su, List<? extends @Tainted Object> ex) {
        pick(su, ex);
    }

    void element(List<? extends @Tainted Elem> ex, List<? super @Untainted Elem> su) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object o = pick(ex, su).get(0);
    }

    void invariant(List<@Untainted String> u, List<@Tainted String> t) {
        // :: error: (type.arguments.not.inferred)
        pick(u, t);
    }
}
