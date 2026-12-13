// An ill-formed range on a wildcard is reported and does not crash the capture conversion.

import org.checkerframework.common.value.qual.IntRange;

import java.util.List;

public class EisopIssue2907 {
    // :: error: (from.greater.than.to)
    Object get(List<@IntRange(from = 10, to = 0) ?> l) {
        return l.get(0);
    }

    Object cast(Object o) {
        // :: error: (from.greater.than.to)
        return (List<@IntRange(from = 10, to = 0) ?>) o;
    }
}
