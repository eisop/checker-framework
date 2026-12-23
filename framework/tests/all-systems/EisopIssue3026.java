// A type argument inferred from a multi-catch parameter is a union type, which is compared with
// another union type when it is checked against the wildcard of the target type.

import java.util.Collections;
import java.util.List;

class EisopIssue3026 {
    static <T> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static void foo() {}

    static void use(Object o) {}

    void m() {
        try {
            foo();
        } catch (IllegalStateException | IllegalArgumentException e) {
            List<? extends RuntimeException> l = single(e);
            use(single(e).get(0));
        }
    }
}
