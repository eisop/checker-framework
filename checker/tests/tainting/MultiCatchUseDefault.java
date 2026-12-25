// Tests that a multi-catch parameter is treated like the parameter of a single catch. The class of
// an exception has a qualifier on its declaration or a default qualifier for its uses.

import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.DefaultQualifierForUse;

class MultiCatchUseDefault {
    @Untainted static class E1 extends RuntimeException {
        @SuppressWarnings("tainting")
        E1() {}
    }

    @DefaultQualifierForUse(Untainted.class)
    static class E2 extends RuntimeException {
        @SuppressWarnings("tainting")
        E2() {}
    }

    static class E3 extends RuntimeException {}

    static void use(@Untainted RuntimeException e) {}

    void single() {
        try {
            single();
        } catch (E1 e) {
            RuntimeException r = e;
            // :: error: (argument.type.incompatible)
            use(e);
        }
    }

    void multi() {
        try {
            multi();
        } catch (E1 | E2 | E3 e) {
            e.toString();
            RuntimeException r = e;
            // :: error: (argument.type.incompatible)
            use(e);
        }
    }
}
