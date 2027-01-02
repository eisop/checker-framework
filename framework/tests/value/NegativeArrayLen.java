import org.checkerframework.common.value.qual.ArrayLen;
import org.checkerframework.common.value.qual.ArrayLenRange;
import org.checkerframework.common.value.qual.BottomVal;
import org.checkerframework.common.value.qual.IntRange;

import java.util.Arrays;

public class NegativeArrayLen {
    void test1() {
        int @BottomVal [] a = new int[-1];
        int @BottomVal [] b = new int[Integer.MAX_VALUE + 1];
        // :: warning: (negative.arraylen)
        int @ArrayLen(-1) [] c = new int[-1];
    }

    void test2(
            // :: warning: (negative.arraylen)
            int @ArrayLen(Integer.MIN_VALUE) [] a,
            // :: warning: (negative.arraylen)
            int @ArrayLen({-1, 2, 0}) [] b) {
        int @BottomVal [] y = a;
        int @BottomVal [] x = b;
    }

    // :: warning: (negative.arraylen)
    void test3(int @ArrayLenRange(from = -5, to = -3) [] range, int[] array) {
        int @BottomVal [] a = range;
        int @BottomVal [] b = Arrays.copyOf(array, -4096);
    }

    void test4(@IntRange(from = -5, to = -3) int negative, int[] array) {
        int @BottomVal [] a = new int[negative];
        int @BottomVal [] b = Arrays.copyOf(array, negative);
    }
}
