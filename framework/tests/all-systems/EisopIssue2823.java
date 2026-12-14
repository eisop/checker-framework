// A method reference to a method of an array type, such as int[]::clone, as an argument of a
// generic method.

import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class EisopIssue2823<T> {
    static <X, R> R app(X x, Function<X, R> f) {
        throw new Error();
    }

    static <X> X same(X x, Function<X, X> f) {
        throw new Error();
    }

    static <R> R sup(Supplier<R> f) {
        throw new Error();
    }

    static <R> R make(IntFunction<R> f) {
        throw new Error();
    }

    void unbound(int[] ints, String[] strings, T[] ts, String[][] nested, List<String>[] lists) {
        int[] i = app(ints, int[]::clone);
        String[] s = app(strings, String[]::clone);
        T[] t = app(ts, T[]::clone);
        String[][] n = app(nested, String[][]::clone);
        List<String>[] l = app(lists, List<String>[]::clone);
        int[] i2 = same(ints, int[]::clone);
        String[] s2 = same(strings, String[]::clone);
        Function<String[], Object> f = String[]::clone;
    }

    void objectMethods(int[] ints, String[] strings) {
        Object c = app(ints, int[]::getClass);
        Object h = app(strings, String[]::hashCode);
        Object h2 = app(strings, Object[]::hashCode);
    }

    void boundAndLambda(int[] ints, String[] strings) {
        int[] i = sup(ints::clone);
        String[] s = sup(strings::clone);
        int[] i2 = app(ints, a -> a.clone());
        String[] s2 = app(strings, a -> a.clone());
    }

    interface Self<S extends Self<S>> {
        S self();
    }

    <U extends Number, V extends U, W extends Self<W>> void typeVariables(U u, V v, W w) {
        String s = app(u, U::toString);
        String s2 = app(v, U::toString);
        String s3 = app(v, V::toString);
        W w2 = same(w, W::self);
    }

    void constructors() {
        int[] i = make(int[]::new);
        String[][] s = make(String[][]::new);
    }

    List<int[]> stream(List<int[]> list) {
        return list.stream().map(int[]::clone).collect(Collectors.toList());
    }
}
