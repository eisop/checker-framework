// String.length() and array creation use the qualifier of the upper bound of an operand of a
// type-variable type that has no primary Value qualifier. Comparisons with such an operand do not
// crash; they treat its value as unknown.

import org.checkerframework.common.value.qual.ArrayLen;
import org.checkerframework.common.value.qual.BottomVal;
import org.checkerframework.common.value.qual.IntVal;
import org.checkerframework.common.value.qual.StringVal;

import java.util.List;

public class EisopIssue2900 {
    <X extends @StringVal("ab") String> @IntVal(2) int length(X x) {
        return x.length();
    }

    <X extends String> @IntVal(2) int lengthUnknown(X x) {
        // :: error: (return.type.incompatible)
        return x.length();
    }

    <X extends @IntVal(3) Integer> int @ArrayLen(3) [] newArray(X x) {
        return new int[x];
    }

    <X extends Character> boolean charCompare(X x) {
        return x == 'a';
    }

    <X extends Short> boolean shortCompare(X x) {
        return x < 3;
    }

    <X extends @StringVal("ab") String, Y extends X> @IntVal(2) int boundedByTypeVariable(Y y) {
        return y.length();
    }

    @IntVal(2) int capture(List<? extends @StringVal("ab") String> l) {
        return l.get(0).length();
    }

    <X extends @BottomVal Integer> int[] bottom(X x) {
        return new int[x];
    }

    static class Inner<A> {
        class Deep<B> {
            B dt() {
                throw new Error();
            }
        }

        static <X extends String> int innerClass(Inner<X>.Deep<X> d) {
            return d.dt().length();
        }
    }
}
