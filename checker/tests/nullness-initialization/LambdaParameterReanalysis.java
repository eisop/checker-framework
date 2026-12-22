// The types of the parameters of an implicitly typed lambda are inferred from the enclosing
// expression, whose type can depend on the result type of another lambda. When that result type
// changes, the method is analyzed again, and the types of the lambda parameters must be computed
// again, whether types are cached or not. This test runs with and without -AatfDoNotCache.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

public class LambdaParameterReanalysis {

    static <T extends @Nullable Object> List<T> single(T t) {
        List<T> l = new ArrayList<>();
        l.add(t);
        return l;
    }

    static <T extends @Nullable Object, R extends @Nullable Object> List<R> map(
            List<T> list, Function<T, R> f) {
        return single(f.apply(list.get(0)));
    }

    static <T extends @Nullable Object> void consume(List<T> list, Consumer<List<T>> c) {
        c.accept(list);
    }

    void withVar() {
        var l =
                map(
                        single("a"),
                        e -> {
                            String u = e;
                            return u;
                        });
        // :: error: (argument.type.incompatible)
        consume(l, g -> g.add(null));
    }

    void nested() {
        consume(
                map(
                        single("a"),
                        e -> {
                            String u = e;
                            return u;
                        }),
                // :: error: (argument.type.incompatible)
                g -> g.add(null));
    }
}
