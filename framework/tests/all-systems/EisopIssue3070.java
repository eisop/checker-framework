// Tests an enhanced for loop over a list or an array whose element type is a union type, the type
// of a multi-catch parameter.

import java.util.Collections;
import java.util.List;

class EisopIssue3070 {
    static class E1 extends RuntimeException {}

    static class E2 extends RuntimeException {}

    static <T> List<T> list(T t) {
        return Collections.singletonList(t);
    }

    @SafeVarargs
    static <T> T[] array(T... t) {
        return t;
    }

    void forEachList() {
        try {
            forEachList();
        } catch (E1 | E2 e) {
            for (RuntimeException x : list(e)) {}
        }
    }

    void forEachArray() {
        try {
            forEachArray();
        } catch (E1 | E2 e) {
            for (RuntimeException x : array(e)) {}
        }
    }
}
