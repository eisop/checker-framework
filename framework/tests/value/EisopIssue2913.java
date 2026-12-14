// An operand of a type-variable type with a primary Value annotation has the values of that
// annotation, converted through the boxed primitive bound of the type variable, and is checked
// against Value annotations.

import org.checkerframework.common.value.qual.ArrayLen;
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

    <X extends @IntRange(from = 0, to = 5) Integer> int @ArrayLen(3) [] annotatedBound(
            @IntVal(3) X x) {
        return new int[x];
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
