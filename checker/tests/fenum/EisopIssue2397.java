// The right-hand operand of a compound assignment is a standalone expression: the type arguments
// of a generic method call there are inferred without the type of the variable as target type, so
// s += e is checked like s = s + e.

import org.checkerframework.checker.fenum.qual.Fenum;

public class EisopIssue2397 {
    static <T> T any() {
        throw new RuntimeException();
    }

    static <T> T id(T t) {
        return t;
    }

    void compound(@Fenum("A") String s, @Fenum("A") String a) {
        // :: error: (compound.assignment.type.incompatible)
        s += any();
        // :: error: (assignment.type.incompatible)
        s = s + any();
        s += id(a);
        s = s + id(a);
    }
}
