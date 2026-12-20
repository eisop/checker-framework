// The right-hand operand of a compound assignment is a standalone expression: the type arguments
// of a generic method call there are inferred without the type of the variable as target type.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2397 {
    static <T> T id(T t) {
        return t;
    }

    static <T> @NonNull T nonNull(@Nullable T t) {
        throw new RuntimeException();
    }

    void concatenation(String s, @Nullable Object o) {
        // String concatenation accepts null, so T may be @Nullable, as in s = s + id(null).
        s += id(null);
        s = s + id(null);
        s += id(o);
        s = s + id(o);
    }

    void numeric(Integer i, @Nullable Integer n) {
        // :: error: (unboxing.of.nullable)
        i += id(n);
        // :: error: (unboxing.of.nullable)
        i = i + id(n);
        i += nonNull(n);
    }
}
