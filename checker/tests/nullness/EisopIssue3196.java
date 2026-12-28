// The order of the operands of a string concatenation and the parentheses of an argument matter.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue3196 {
    @Pure
    @Nullable Object get(String s) {
        return null;
    }

    @Pure
    @Nullable Object get(int i) {
        return null;
    }

    void concatenation(String s, String t) {
        if (get(s + t) != null) {
            get(s + t).toString();
            // :: error: (dereference.of.nullable)
            get(t + s).toString();
        }
    }

    void sum(int a, int b) {
        if (get(a + b) != null) {
            get(b + a).toString();
        }
    }

    void difference(int a, int b, int c) {
        if (get(a - (b - c)) != null) {
            get(a - (b - c)).toString();
            // :: error: (dereference.of.nullable)
            get(a - b - c).toString();
        }
    }
}
