// A method reference to clone of an array type, where the first parameter of the function type is
// not the array type before `::` or is not known before type argument inference.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2830<T extends Number> {
    static <X, R> R app(X x, Function<X, R> f) {
        throw new Error();
    }

    static <X, R> R make(Function<X, R> f) {
        throw new Error();
    }

    static <X, R> List<R> list(X x, Function<X, R> f) {
        throw new Error();
    }

    static <X, R> R wild(X x, Function<? super X, ? extends R> f) {
        throw new Error();
    }

    void subtype(Integer[] ints, T[] ts) {
        Number[] n = app(ints, Number[]::clone);
        Object o = app(ints, Number[]::clone);
        List<Number[]> l = list(ints, Number[]::clone);
        Number[] t = app(ts, Number[]::clone);
        Function<Integer[], Number[]> f = Number[]::clone;
        Function<T[], Object[]> g = Number[]::clone;
    }

    void noArgument() {
        Object o = make(Number[]::clone);
        Number[] n = make(Number[]::clone);
        int[] i = make(int[]::clone);
    }

    void wildcards(Integer[] ints) {
        Number[] n = wild(ints, Number[]::clone);
        Object[] o = wild(ints, Object[]::clone);
        Integer[] i = wild(ints, Integer[]::clone);
    }
}
