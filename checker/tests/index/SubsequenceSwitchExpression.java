// @below-java17-jdk-skip-test

// The @HasSubsequence checks of an assignment are made once for the whole value, also if it is a
// conditional or switch expression.

import org.checkerframework.checker.index.qual.HasSubsequence;

public class SubsequenceSwitchExpression {
    // :: error: (not.final)
    @HasSubsequence(subsequence = "this", from = "this.x", to = "this.y")
    int[] arr;

    int x;
    int y;

    void switchExpression(int k, int[] a, int[] b) {
        arr =
                // :: error: (from.gt.to) :: error: (from.not.nonnegative) :: error: (to.not.ltel)
                switch (k) {
                    case 1 -> a;
                    case 2 -> {
                        yield b;
                    }
                    default -> new int[3];
                };
    }

    void conditional(boolean c, int[] a, int[] b) {
        // :: error: (from.gt.to) :: error: (from.not.nonnegative) :: error: (to.not.ltel)
        arr = c ? a : b;
    }
}
