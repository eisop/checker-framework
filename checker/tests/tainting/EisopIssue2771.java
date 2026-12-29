// A refinement by instanceof of a call to a pure method whose arguments the CFG converts: varargs
// in an implicit array, an unboxed argument that is also widened, and unboxed operands of an
// operation in an argument. The refinement does not apply if an argument is boxed.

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

    @Pure
    String wide(long l) {
        return "";
    }

    @Pure
    String longVarargs(long... ls) {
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
            // Each call can box `a` to another object.
            // :: error: (argument.type.incompatible)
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

    void useUnboxedWidened(Integer a, Integer b, int i) {
        // :: warning: (instanceof.unsafe)
        if (wide(a) instanceof @Untainted String) {
            sink(wide(a));
            // :: error: (argument.type.incompatible)
            sink(wide(b));
        }
        // :: warning: (instanceof.unsafe)
        if (longVarargs(a, i) instanceof @Untainted String) {
            sink(longVarargs(a, i));
        }
    }

    void useUnboxedOperands(Integer a, Integer b, int i) {
        // :: warning: (instanceof.unsafe)
        if (unboxed(a + 1) instanceof @Untainted String) {
            sink(unboxed(a + 1));
            // :: error: (argument.type.incompatible)
            sink(unboxed(b + 1));
        }
        // :: warning: (instanceof.unsafe)
        if (unboxed(-a) instanceof @Untainted String) {
            sink(unboxed(-a));
        }
        // :: warning: (instanceof.unsafe)
        if (unboxed(i + b) instanceof @Untainted String) {
            sink(unboxed(i + b));
        }
    }
}
