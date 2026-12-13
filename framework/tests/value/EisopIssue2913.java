// Operands of a type-variable type with a primary Value annotation, or bounded by a boxed primitive
// type, have the values of their annotation, of the class of the bound, and are checked against
// Value annotations.

import org.checkerframework.common.value.qual.BoolVal;
import org.checkerframework.common.value.qual.IntRange;
import org.checkerframework.common.value.qual.IntVal;

public class EisopIssue2913 {
    <X extends Integer> @IntVal(3) int unbox(@IntVal(3) X x) {
        return x;
    }

    <X extends Integer> String concat(@IntVal(3) X x) {
        return "a" + x;
    }

    <X extends Integer> @IntRange(from = 4, to = 6) int range(@IntRange(from = 3, to = 5) X x) {
        return x + 1;
    }

    <X extends Character> boolean isDigit(@IntVal(97) X x) {
        @BoolVal(false) boolean d = Character.isDigit(x);
        return d;
    }

    <X extends Integer> void operations(@IntVal(3) X x) {
        @IntVal(4) int b = x + 1;
        @IntVal(-3) int c = -x;
        int[] d = new int[x];
        @IntVal(2) int f = Math.min(x, 2);
        @IntVal(3) int g = x;
    }
}
