// A refinement of a call to a pure method by an instanceof with an annotated type applies to the
// same call also if an argument is parenthesized in one of them.

import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class ParenthesizedArgument {
    @Pure
    String m(String s) {
        return "";
    }

    @Pure
    String varargs(String... ss) {
        return "";
    }

    @SideEffectFree
    void sink(@Untainted String s) {}

    void parenthesized(String a, String b) {
        // :: warning: (instanceof.unsafe)
        if (m((a)) instanceof @Untainted String) {
            sink(m(a));
            sink(m((a)));
            // :: error: (argument.type.incompatible)
            sink(m(b));
        }
    }

    void parenthesizedLater(String a) {
        // :: warning: (instanceof.unsafe)
        if (m(a) instanceof @Untainted String) {
            sink(m(((a))));
        }
    }

    void parenthesizedArray(String[] sa) {
        // :: warning: (instanceof.unsafe)
        if (varargs((sa)) instanceof @Untainted String) {
            sink(varargs(sa));
        }
    }
}
