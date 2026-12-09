// A method reference that returns Box<? extends @Nullable B> for a function type that expects
// Box<? extends B>, where B is the capture of ? extends @Nullable Number.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2801 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        RunnableBox<? extends @Nullable B> nullRunnableBox() {
            return () -> null;
        }

        RunnableBox<? extends B> sameRunnableBox() {
            throw new Error();
        }
    }

    interface Box<T> {
        T get();
    }

    interface RunnableBox<T extends @Nullable Runnable> {
        T get();
    }

    static <B> Box<? extends @Nullable B> nullBox(Cell<B> c) {
        return () -> null;
    }

    static <B> Box<? extends B> sameBox(Cell<B> c) {
        return () -> c.b;
    }

    static <B> Function<Function<Cell<B>, RunnableBox<? extends B>>, Cell<B>> storeRunnable(
            Cell<B> c) {
        return f -> {
            c.b = f.apply(c).get();
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, Box<? extends B>>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c).get();
            return c;
        };
    }

    static Cell<? extends @Nullable Number> widen(Cell<Integer> c) {
        return c;
    }

    void methodReference(Cell<Integer> ci) {
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(EisopIssue2801::nullBox);
    }

    void lambda(Cell<Integer> ci) {
        // False negative: the lambda body has the same type as the method reference above.
        store(widen(ci)).apply(c -> nullBox(c));
    }

    void same(Cell<Integer> ci) {
        store(widen(ci)).apply(EisopIssue2801::sameBox);
        store(widen(ci)).apply(c -> sameBox(c));
    }

    // The upper bound of the capture of ? extends @Nullable B is an intersection type.
    void intersection(Cell<Integer> ci) {
        // :: error: (methodref.return.invalid)
        storeRunnable(widen(ci)).apply(Cell::nullRunnableBox);
        // False negative, as for the lambda above.
        storeRunnable(widen(ci)).apply(c -> c.nullRunnableBox());
        storeRunnable(widen(ci)).apply(Cell::sameRunnableBox);
        storeRunnable(widen(ci)).apply(c -> c.sameRunnableBox());
    }
}
