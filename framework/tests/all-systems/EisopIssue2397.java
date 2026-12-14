// The right-hand operand of a compound assignment is a standalone expression: the type arguments
// of a generic method call there are inferred without a target type.

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class EisopIssue2397 {
    static <T> List<T> listOf(T t) {
        return Collections.singletonList(t);
    }

    static String generic(String s) {
        s += Collections.emptyList();
        return s;
    }

    static String parenthesized(String s) {
        s += (Collections.emptyList());
        return s;
    }

    static String conditional(String s, boolean b) {
        s += b ? Collections.emptyList() : listOf(s);
        return s;
    }

    static String diamond(String s) {
        s += new ArrayList<>();
        return s;
    }
}
