// `Outer.this` in `@HasSubsequence` on a field of an inner class is the enclosing instance of the
// receiver of a field access, also if the inner class extends the outer class.

import org.checkerframework.checker.index.qual.HasSubsequence;
import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.IndexOrHigh;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;

public class OuterSubsequence {
    final int[] data;

    OuterSubsequence(int[] data) {
        this.data = data;
    }

    @SuppressWarnings("index") // The relation of the arrays and the bounds is correct.
    class Inner extends OuterSubsequence {
        @HasSubsequence(
                subsequence = "OuterSubsequence.this.data",
                from = "this.start",
                to = "this.end")
        final int[] array;

        final @IndexFor("array") int start;
        final @IndexOrHigh("array") int end;

        Inner() {
            super(new int[0]);
            array = OuterSubsequence.this.data;
            start = 0;
            end = array.length;
        }
    }

    @SuppressWarnings("index") // The relation of the arrays and the bounds is correct.
    static class Sub extends OuterSubsequence {
        @HasSubsequence(subsequence = "this.data", from = "this.start", to = "this.end")
        final int[] array;

        final @IndexFor("array") int start;
        final @IndexOrHigh("array") int end;

        Sub(int[] data) {
            super(data);
            array = data;
            start = 0;
            end = array.length;
        }
    }

    static int enclosingInstance(Inner i, @IndexFor("#1.array") @LessThan("#1.end") int x) {
        int y = x - i.start;
        if (y >= 0) {
            // `y` is an index for the array of the enclosing instance of `i`.  At run time, this
            // is an ArrayIndexOutOfBoundsException.
            // :: error: (array.access.unsafe.high)
            return i.data[y];
        }
        return 0;
    }

    class InnerSub extends Inner {
        int superReceiver(@IndexFor("super.array") @LessThan("super.end") int x) {
            int y = x - super.start;
            if (y >= 0) {
                // :: error: (array.access.unsafe.high)
                return super.data[y];
            }
            return 0;
        }
    }

    static void assignEnclosingInstance(
            Inner i, @LTLengthOf(value = "#1.data", offset = "-#1.start") int x) {
        // `x - i.start` is less than the length of the array of `i`, not of the enclosing instance.
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("i.array") int y = x;
    }

    static void assignReceiver(Sub s, @LTLengthOf(value = "#1.data", offset = "-#1.start") int x) {
        @LTLengthOf("s.array") int y = x;
    }

    static int receiver(Sub s, @IndexFor("#1.array") @LessThan("#1.end") int x) {
        int y = x - s.start;
        if (y >= 0) {
            return s.data[y];
        }
        return 0;
    }

    @SuppressWarnings("index")
    public static void main(String[] args) {
        OuterSubsequence outer = new OuterSubsequence(new int[10]);
        receiver(new Sub(new int[10]), 0);
        enclosingInstance(outer.new Inner(), 0);
    }
}
