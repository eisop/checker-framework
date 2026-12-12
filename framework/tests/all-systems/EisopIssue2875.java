// Type argument inference for a lambda or method reference that returns a nested upper-bounded
// wildcard, where the type argument is the capture of a lower-bounded wildcard.

import java.util.function.Function;

public class EisopIssue2875 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    interface Box<T> {
        T get();
    }

    static <B> Box<? extends Box<? extends B>> extBox2(Cell<B> c) {
        throw new Error();
    }

    static <B> Function<Function<Cell<B>, Box<? extends Box<? extends B>>>, Cell<B>> storeExt2(
            Cell<B> c) {
        return f -> c;
    }

    static void m(Cell<? super Integer> c) {
        storeExt2(c).apply(x -> extBox2(x));
    }

    static void methodReference(Cell<? super Integer> c) {
        storeExt2(c).apply(EisopIssue2875::extBox2);
    }
}
