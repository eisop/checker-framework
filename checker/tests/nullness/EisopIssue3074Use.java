// EisopIssue3074 is checked before this class, so its types have been stored in the elements.

import org.checkerframework.checker.nullness.qual.KeyFor;

class EisopIssue3074Use {
    void read(EisopIssue3074.Inner i) {
        i.key.toString();
        // :: error: (dereference.of.nullable)
        i.map.get(i.key).toString();
    }

    void write(EisopIssue3074.Inner i, String s, EisopIssue3074 other) {
        // The enclosing instance of `i` cannot be named, so no value is known to be correct.
        // :: error: (assignment.type.incompatible)
        // :: error: (expression.unparsable.type.invalid)
        i.key = s;
        for (@KeyFor("other.map") String k : other.map.keySet()) {
            // :: error: (assignment.type.incompatible)
            // :: error: (expression.unparsable.type.invalid)
            i.key = k;
        }
    }
}
