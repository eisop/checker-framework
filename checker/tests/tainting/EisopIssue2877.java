// The bounds of a wildcard written in the target type of a cast are checked, once. (In an
// assignment
// context, a cast type is validated a second time by the assignment check.)

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;
import java.util.Map;

public class EisopIssue2877 {
    @SuppressWarnings("unchecked")
    void cast(Object o) {
        // :: error: (bound.type.incompatible)
        ((List<@Untainted ? super @Tainted String>) o).hashCode();
        ((List<@Tainted ? super @Untainted String>) o).hashCode();
        // :: error: (bound.type.incompatible)
        ((Map<String, @Untainted ? super @Tainted String>) o).hashCode();
        // :: error: (bound.type.incompatible) :: error: (bound.type.incompatible)
        ((Map<@Untainted ? super @Tainted String, @Untainted ? super @Tainted String>) o)
                .hashCode();
    }
}
