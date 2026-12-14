// A conditional expression with an operand of a type-variable type bounded by a boxed primitive.

public class EisopIssue2913 {
    <X extends Integer> void conditional(X x, boolean b) {
        Integer r = b ? x : null;
    }

    <X extends Integer> int numeric(X x, boolean b) {
        return b ? x : 0;
    }
}
