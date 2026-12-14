// An enhanced for loop over the capture of a wildcard bounded by an array type.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2940 {
    int sum(List<? extends int[]> l) {
        int s = 0;
        for (int i : l.get(0)) {
            s += i;
        }
        return s;
    }

    void nullable(List<? extends int @Nullable []> l) {
        // :: error: (iterating.over.nullable)
        for (int i : l.get(0)) {}
    }
}
