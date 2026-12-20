// The annotations in the explicit type arguments of a method invocation are checked.

import org.checkerframework.checker.index.qual.LTLengthOf;

public class EisopIssue2904 {
    int[] arr = new int[3];
    int[] parr = new int[3];

    <T> void m() {}

    void use() {
        this
                // :: error: (different.length.sequences.offsets)
                .<@LTLengthOf(
                                value = {"arr", "parr"},
                                offset = "1")
                        Integer>
                        m();
    }
}
