// `Outer.this` in `@HasSubsequence` on a field of an inner class is the enclosing instance of the
// receiver of a field access, also if the inner class extends the outer class.

import org.checkerframework.checker.index.qual.HasSubsequence;
import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.IndexOrHigh;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.checker.index.qual.NonNegative;

import java.util.Arrays;

public class OuterSubsequence {
    final int[] data;
    // Not necessarily indices of `data`.
    final @NonNegative int lo;
    final @NonNegative int hi;

    OuterSubsequence(int[] data, @NonNegative int lo, @NonNegative int hi) {
        this.data = data;
        this.lo = lo;
        this.hi = hi;
    }

    // The constructors of the nested classes establish the relation of the arrays that
    // `@HasSubsequence` states, also for empty arrays. The Index Checker cannot verify that.

    // `OuterSubsequence.this.data` is `array[start, end)`.
    class Inner extends OuterSubsequence {
        @HasSubsequence(
                subsequence = "OuterSubsequence.this.data",
                from = "this.start",
                to = "this.end")
        final int[] array;

        final @IndexOrHigh("array") int start;
        final @IndexOrHigh("array") int end;

        @SuppressWarnings("index")
        Inner() {
            super(new int[0], 0, 0);
            array = OuterSubsequence.this.data;
            start = 0;
            end = array.length;
        }
    }

    // `data` is `array[OuterSubsequence.this.lo, end)`.
    class InnerFrom extends OuterSubsequence {
        @HasSubsequence(
                subsequence = "this.data",
                from = "OuterSubsequence.this.lo",
                to = "this.end")
        final int[] array;

        final @IndexOrHigh("array") int end;

        @SuppressWarnings("index")
        InnerFrom(int[] array) {
            // Throws an exception if `lo` is greater than `array.length`.
            super(Arrays.copyOfRange(array, OuterSubsequence.this.lo, array.length), 0, 0);
            this.array = array;
            end = array.length;
        }
    }

    // `data` is `array[start, OuterSubsequence.this.hi)`.
    class InnerTo extends OuterSubsequence {
        @HasSubsequence(
                subsequence = "this.data",
                from = "this.start",
                to = "OuterSubsequence.this.hi")
        final int[] array;

        final @IndexOrHigh("array") int start;

        @SuppressWarnings("index")
        InnerTo(int[] array, @NonNegative int hi) {
            super(Arrays.copyOf(array, OuterSubsequence.this.hi), 0, hi);
            if (OuterSubsequence.this.hi > array.length) {
                throw new IllegalArgumentException();
            }
            this.array = array;
            start = 0;
        }
    }

    // The same as `InnerTo`, in a class that does not extend the outer class.
    class PlainTo {
        final int[] part;

        @HasSubsequence(
                subsequence = "this.part",
                from = "this.start",
                to = "OuterSubsequence.this.hi")
        final int[] array;

        final @IndexOrHigh("array") int start;

        @SuppressWarnings("index")
        PlainTo(int[] array) {
            if (hi > array.length) {
                throw new IllegalArgumentException();
            }
            part = Arrays.copyOf(array, hi);
            this.array = array;
            start = 0;
        }
    }

    // `data` is `array[start, end)`.
    static class Sub extends OuterSubsequence {
        @HasSubsequence(subsequence = "this.data", from = "this.start", to = "this.end")
        final int[] array;

        final @IndexOrHigh("array") int start;
        final @IndexOrHigh("array") int end;

        @SuppressWarnings("index")
        Sub(int[] data) {
            super(data, 0, 0);
            array = data;
            start = 0;
            end = array.length;
        }
    }

    // In the methods whose access is an error, `y` can be too large for the array: see `main`.

    static int enclosingArray(Inner i, @IndexFor("#1.array") @LessThan("#1.end") int x) {
        int y = x - i.start;
        // `y` is an index for the array of the enclosing instance of `i`.
        // :: error: (array.access.unsafe.high)
        return y >= 0 ? i.data[y] : 0;
    }

    class InnerSub extends Inner {
        int enclosingArraySuper(@IndexFor("super.array") @LessThan("super.end") int x) {
            int y = x - super.start;
            // :: error: (array.access.unsafe.high)
            return y >= 0 ? super.data[y] : 0;
        }
    }

    static int enclosingFrom(InnerFrom i, @IndexFor("#1.array") @LessThan("#1.end") int x) {
        int y = x - i.lo;
        // :: error: (array.access.unsafe.high)
        return y >= 0 ? i.data[y] : 0;
    }

    static int enclosingTo(InnerTo i, @IndexFor("#1.array") @LessThan("#1.hi") int x) {
        int y = x - i.start;
        // :: error: (array.access.unsafe.high)
        return y >= 0 ? i.data[y] : 0;
    }

    static int receiver(Sub s, @IndexFor("#1.array") @LessThan("#1.end") int x) {
        int y = x - s.start;
        return y >= 0 ? s.data[y] : 0;
    }

    static void assignEnclosingArray(
            Inner i, @LTLengthOf(value = "#1.data", offset = "-#1.start") int x) {
        // `x - i.start` is less than the length of `i.data`, not of the `data` of the enclosing
        // instance.
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("i.array") int y = x;
    }

    static void assignEnclosingFrom(
            InnerFrom i, @LTLengthOf(value = "#1.data", offset = "-#1.lo") int x) {
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("i.array") int y = x;
    }

    // The end of the subsequence cannot be expressed here, but it is not greater than the length
    // of `i.array`, whatever it is.
    static void assignEnclosingTo(
            InnerTo i, @LTLengthOf(value = "#1.data", offset = "-#1.start") int x) {
        @LTLengthOf("i.array") int y = x;
    }

    static void assignEnclosingToPlain(
            PlainTo i, @LTLengthOf(value = "#1.part", offset = "-#1.start") int x) {
        @LTLengthOf("i.array") int y = x;
    }

    static void assignReceiver(Sub s, @LTLengthOf(value = "#1.data", offset = "-#1.start") int x) {
        @LTLengthOf("s.array") int y = x;
    }

    @SuppressWarnings("index") // The arguments satisfy the types of the parameters.
    public static void main(String[] args) {
        int[] ten = new int[10];
        OuterSubsequence outer = new OuterSubsequence(ten, 5, 5);
        receiver(new Sub(ten), 9);
        throwsException(() -> enclosingArray(outer.new Inner(), 9));
        throwsException(() -> outer.new InnerSub().enclosingArraySuper(9));
        throwsException(() -> enclosingFrom(outer.new InnerFrom(ten), 9));
        throwsException(() -> enclosingTo(outer.new InnerTo(ten, 10), 9));
    }

    static void throwsException(Runnable r) {
        try {
            r.run();
        } catch (ArrayIndexOutOfBoundsException e) {
            return;
        }
        throw new AssertionError();
    }
}
