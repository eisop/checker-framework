// The parentheses in the start of a subsequence matter for the offset of an index.

import org.checkerframework.checker.index.qual.HasSubsequence;
import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;

public class EisopIssue3196Subsequence {
    @SuppressWarnings("index:not.final") // `k` is final.
    @HasSubsequence(subsequence = "this", from = "2 * (this.k - 1)", to = "this.end")
    int[] array;

    final int k;
    final int end;

    @SuppressWarnings("index") // The arguments are not checked.
    EisopIssue3196Subsequence(int[] array, int k, int end) {
        this.array = array;
        this.k = k;
        this.end = end;
    }

    void test(@IndexFor("this") int x) {
        @LTLengthOf("array") int same = x + 2 * (k - 1);
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("array") int other = x + 2 * (k + 1);
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("array") int otherProduct = x + 2 * k - 1;
    }
}
