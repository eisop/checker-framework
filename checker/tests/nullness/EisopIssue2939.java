// Logical and equality operators with an operand of a type-variable type bounded by Boolean.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2939 {
    <X extends Boolean> boolean logical(X x, boolean b, Boolean c) {
        boolean r = b;
        r &= x;
        r |= x;
        r ^= x;
        c &= x;
        boolean s = (x & b) | (b ^ x);
        if (x) {
            return !x;
        }
        return r && s;
    }

    <X extends Boolean & Comparable<Boolean>> boolean intersection(X x, boolean b) {
        b &= x;
        return b;
    }

    boolean capture(List<? extends Boolean> l, boolean b) {
        b &= l.get(0);
        return b;
    }

    <X extends @Nullable Boolean> boolean nullableCompound(X x, boolean b) {
        // :: error: (unboxing.of.nullable)
        b &= x;
        return b;
    }

    <X extends @Nullable Boolean> boolean nullableEquality(X x, boolean b) {
        // :: error: (unboxing.of.nullable)
        return x == b;
    }
}
