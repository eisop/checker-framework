// The offset of an index can be a negated char literal.

import org.checkerframework.checker.index.qual.LTLengthOf;

public class EisopIssue3189 {
    static void negated(int[] a, @LTLengthOf(value = "#1", offset = "-'a'") int i) {
        // 'a' is 97.
        @LTLengthOf(value = "a", offset = "-97") int same = i;
        // :: error: (assignment.type.incompatible)
        @LTLengthOf(value = "a", offset = "-96") int more = i;
    }
}
