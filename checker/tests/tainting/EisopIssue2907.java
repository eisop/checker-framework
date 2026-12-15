// Conflicting qualifiers on a wildcard written in the target type of a cast are reported, as for
// the type of a variable.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;
import java.util.Map;

class EisopIssue2907 {
    @SuppressWarnings("unchecked") // the casts are unchecked for javac
    void cast(Object o) {
        // :: error: (type.invalid.conflicting.annos)
        Object a = (List<@Tainted @Untainted ?>) o;
        // :: error: (type.invalid.conflicting.annos)
        Object b = (List<? extends @Tainted @Untainted String>) o;
        // :: error: (type.invalid.conflicting.annos)
        Object c = (List<? super @Tainted @Untainted String>) o;
        // :: error: (type.invalid.conflicting.annos)
        Object d = (Map<String, @Tainted @Untainted ?>) o;
        // :: error: (type.invalid.conflicting.annos)
        Object e = (List<List<@Tainted @Untainted ?>>) o;
        // :: error: (type.invalid.conflicting.annos)
        Object f = (List<? extends List<@Tainted @Untainted String>>) o;
        Object g = (List<@Tainted ?>) o;
        Object h = (List<? extends @Untainted String>) o;
    }

    void variable() {
        // :: error: (type.invalid.conflicting.annos)
        List<@Tainted @Untainted ?> a = null;
        // :: error: (type.invalid.conflicting.annos)
        List<? extends @Tainted @Untainted String> b = null;
    }
}
