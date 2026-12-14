import org.checkerframework.common.value.qual.ArrayLen;

// A cast of a parenthesized null literal is treated like a cast of the plain literal.
public class ParenthesizedLiteral {
    void castOfNull() {
        int @ArrayLen(2) [] a = (int[]) null;
        int @ArrayLen(2) [] b = (int[]) (null);
        int @ArrayLen(2) [] c = (int[]) ((null));
    }
}
