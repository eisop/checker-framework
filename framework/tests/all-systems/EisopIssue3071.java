// Tests comparing a wildcard or a type variable with a union type, the type of a multi-catch
// parameter.

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

class EisopIssue3071 {
    static class E1 extends RuntimeException {}

    static class E2 extends RuntimeException {}

    static class E3 extends RuntimeException {}

    static class E4 extends RuntimeException {}

    static <T> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static <T> T get(T t, Supplier<? extends T> s) {
        return t;
    }

    static void use(RuntimeException x) {}

    void wildcard(boolean b) {
        try {
            wildcard(b);
        } catch (E1 | E2 e) {
            try {
                wildcard(b);
            } catch (E3 | E4 f) {
                (b ? single(f) : single(e)).get(0).toString();
                use((b ? single(f) : single(e)).get(0));
                List<? extends RuntimeException> l = b ? single(f) : single(e);
            }
        }
    }

    void typeVariable(Supplier<? extends RuntimeException> s) {
        try {
            typeVariable(s);
        } catch (E1 | E2 e) {
            use(get(e, s));
        }
    }
}
