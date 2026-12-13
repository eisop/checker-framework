// @below-java10-jdk-skip-test
// An array access through a captured type variable bounded by an array type.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2913 {
    int primitive(List<? extends int[]> l) {
        var a = l.get(0);
        return a[0];
    }

    Object nullable(List<? extends @Nullable Object[]> l) {
        var a = l.get(0);
        // :: error: (return.type.incompatible)
        return a[0];
    }
}
