// Two captures of the same wildcard ? extends E, which are compared with each other because the
// Checker Framework creates a second capture, are not reported as different types.

import java.util.function.Function;

public class EisopIssue2801 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        Box<? extends B> bsame() {
            return () -> b;
        }
    }

    interface Box<T> {
        T get();
    }

    static <B> Box<? extends B> sameBox(Cell<B> c) {
        return () -> c.b;
    }

    static <B> B valOf(Cell<B> c) {
        return c.b;
    }

    static <B> Function<Function<Cell<B>, Box<? extends B>>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c).get();
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store3(Cell<B> c) {
        return f -> {
            c.b = f.apply(c);
            return c;
        };
    }

    static <E> Cell<? extends E> widenE(Cell<E> c) {
        return c;
    }

    Cell<? extends CharSequence> field = new Cell<String>("");

    <E> Cell<? extends E> get(Cell<E> c) {
        return c;
    }

    // All correct code.
    <E> void sameE(Cell<E> ce) {
        store(widenE(ce)).apply(EisopIssue2801::sameBox);
        store(widenE(ce)).apply(c -> sameBox(c));
        store(widenE(ce)).apply(c -> c.bsame());
        store3(widenE(ce)).apply(c -> valOf(c));
        store3(widenE(ce)).apply(c -> c.b);
        store3(this.get(ce)).apply(c -> c.b);
    }

    void viaField() {
        store3(field).apply(c -> c.b);
        store3(this.field).apply(c -> c.b);
        store(this.field).apply(c -> c.bsame());
    }
}
