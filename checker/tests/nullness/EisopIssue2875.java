// The type argument of mkConsumer is inferred as the capture of "? super Integer", as javac does,
// so the parameter of the lambda may be null.

import java.util.function.Consumer;
import java.util.function.Function;

public class EisopIssue2875 {
    static class Cell<B> {}

    interface Box<T> {
        T get();
    }

    static <B> Function<Function<Cell<B>, Box<? extends Box<? extends B>>>, Cell<B>> storeExt2(
            Cell<B> c) {
        throw new Error();
    }

    static <A> Box<? extends Box<? extends A>> mkConsumer(Consumer<A> c) {
        throw new Error();
    }

    void m(Cell<? super Integer> c) {
        storeExt2(c)
                .apply(x ->
                        mkConsumer(
                                // :: error: (dereference.of.nullable)
                                a -> a.hashCode()));
    }
}
