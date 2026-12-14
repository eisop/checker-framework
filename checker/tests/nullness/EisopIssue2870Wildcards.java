// @below-java10-jdk-skip-test The test uses var.

// The lub of two nested wildcards is computed with asSuper, also if the extends bound of one is not
// a subtype of the bound of its type parameter.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2870Wildcards {
    static class Bnd<T extends @Nullable CharSequence> {}

    void explicitObject(boolean c, List<Bnd<?>> p, List<Bnd<? extends @Nullable Object>> q) {
        var v = c ? p : q;
    }
}
