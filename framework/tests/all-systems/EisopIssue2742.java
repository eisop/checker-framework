// A capture of a generic method invocation with an F-bounded type parameter, as an argument of
// another generic method.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2742 {
    interface Coll<T, A, R> {}

    static <T extends Comparable<T>> Coll<T, ?, List<T>> fb() {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static <U, A, R> R use4(Coll<? extends U, A, R> c, Function<U, ?> f) {
        throw new Error();
    }

    static <U, A, R> R use6(Coll<? extends U, A, R> c) {
        throw new Error();
    }

    void m6() {
        use6(fb()).get(0).toString();
    }

    void mid() {
        id(fb()).toString();
    }

    void m4() {
        use4(fb(), x -> x.toString()).get(0).toString();
    }
}
