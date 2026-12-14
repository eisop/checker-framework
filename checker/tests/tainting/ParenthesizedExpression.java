// Parentheses around the operand of an instanceof do not prevent the refinement.

import org.checkerframework.checker.tainting.qual.Untainted;

public class ParenthesizedExpression {
    String f = "";

    void sink(@Untainted String s) {}

    void local(String a) {
        // :: warning: (instanceof.unsafe)
        if ((a) instanceof @Untainted String) {
            sink(a);
        }
    }

    void field() {
        // :: warning: (instanceof.unsafe)
        if ((this).f instanceof @Untainted String) {
            sink(f);
        }
    }

    void array(String[] arr, int i) {
        // :: warning: (instanceof.unsafe)
        if ((arr)[i] instanceof @Untainted String) {
            sink(arr[i]);
        }
    }
}
