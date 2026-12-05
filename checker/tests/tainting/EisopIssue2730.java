// An instanceof test with an annotated parameterized type is checked and refines like one with an
// annotated class type.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

public class EisopIssue2730 {
    void plain(Object o) {
        // :: warning: (instanceof.unsafe)
        if (o instanceof @Untainted Object) {
            @Untainted Object u = o;
        }
    }

    void parameterized(Object o) {
        // :: warning: (instanceof.unsafe)
        if (o instanceof @Untainted List<?>) {
            @Untainted Object u = o;
        }
    }

    void qualified(Object o) {
        // :: warning: (instanceof.unsafe)
        if (o instanceof java.util.@Untainted List<?>) {
            @Untainted Object u = o;
        }
    }
}
