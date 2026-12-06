// A refinement by instanceof of a call to a pure method whose arguments the CFG converts: varargs
// in an implicit array, and a boxed argument.

import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2771 {
    @Pure
    String varargs(String... ks) {
        return "";
    }

    @Pure
    @SafeVarargs
    final <U> String genericVarargs(U... us) {
        return "";
    }

    @Pure
    String boxed(Integer i) {
        return "";
    }

    @Pure
    String unboxed(int i) {
        return "";
    }

    void sink(@Untainted String s) {}

    void useVarargs(String a, String b) {
        // :: warning: (instanceof.unsafe)
        if (varargs(a, b) instanceof @Untainted String) {
            sink(varargs(a, b));
            // :: error: (argument.type.incompatible)
            sink(varargs(b, a));
        }
    }

    void useNoVarargs() {
        // :: warning: (instanceof.unsafe)
        if (varargs() instanceof @Untainted String) {
            sink(varargs());
        }
    }

    void useGenericVarargs(String a) {
        // :: warning: (instanceof.unsafe)
        if (genericVarargs(a) instanceof @Untainted String) {
            sink(genericVarargs(a));
        }
    }

    void useBoxed(int a, int b) {
        // :: warning: (instanceof.unsafe)
        if (boxed(a) instanceof @Untainted String) {
            sink(boxed(a));
            // :: error: (argument.type.incompatible)
            sink(boxed(b));
        }
    }

    void useUnboxed(Integer a) {
        // :: warning: (instanceof.unsafe)
        if (unboxed(a) instanceof @Untainted String) {
            sink(unboxed(a));
        }
    }
}
