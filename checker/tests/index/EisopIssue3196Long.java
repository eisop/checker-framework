// The operands of a sum can be reordered only if all additions are int additions.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;
import org.checkerframework.checker.index.qual.LessThan;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue3196Long {
    final long field = 1;

    @Pure
    static long call(int x) {
        return x;
    }

    // 4000000001 is not -294967295, although their lower 32 bits are the same.
    static void literals(@LessThan("1L + 2000000000 + 2000000000") int n) {
        int same = (@LessThan("1L + 2000000000 + 2000000000") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1L - 294967295 - 1") int) n;
    }

    // A swap of the operands of an addition does not change its value.
    static void swapped(int a, long b, @LessThan("#1 + #2") int n, @LessThan("#1 + 1L") int m) {
        int same = (@LessThan("b + a") int) n;
        int sameLiteral = (@LessThan("1L + a") int) m;
    }

    // `a + b` can overflow only if it is an int addition.
    static void promotion(int a, int b, long c, @LessThan("#1 + #2 + #3") int n) {
        int same = (@LessThan("c + (b + a)") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a + (b + c)") int) n;
        // :: warning: (cast.unsafe)
        int otherOrder = (@LessThan("a + c + b") int) n;
    }

    static void overflow(@LessThan("2147483647 + 1 + 1L") int n) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("1L + 2147483647 + 1") int) n;
    }

    void operands(int a, int b, @LessThan("#1 + #2 + this.field") int n) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a + this.field + b") int) n;
    }

    static void calls(int a, int b, @LessThan("#1 + #2 + call(#1)") int n) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a + call(a) + b") int) n;
    }

    static void floatingPoint(double d, @LessThan("#1 + 1 + 2") int n) {
        int same = (@LessThan("2 + (1 + d)") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("d + 3") int) n;
    }

    static void intSum(int a, int b, @LessThan("#1 + 2147483647 + #2") int n) {
        int same = (@LessThan("b + a + 2147483647") int) n;
        int sameMinimum = (@LessThan("a + 2147483647 + b") int) n;
        // :: warning: (cast.unsafe)
        int other = (@LessThan("a + -2147483648 + b") int) n;
    }

    static void byValue() {
        // The bound is -3999999999.
        // :: error: (assignment.type.incompatible)
        @LessThan("1L - 2000000000 - 2000000000") int n = 5;
    }

    // The addition of a double can round.
    static void rounding(int[] a, @IndexFor("#1") int i, double d) {
        // :: error: (assignment.type.incompatible)
        @LTLengthOf("a") int j = (int) (i + d - d);
    }

    // String concatenation is not commutative.
    static void concatenation(String s, String t, @LessThan("(#1 + #2).hashCode()") int n) {
        // :: warning: (cast.unsafe)
        int other = (@LessThan("(t + s).hashCode()") int) n;
    }
}
