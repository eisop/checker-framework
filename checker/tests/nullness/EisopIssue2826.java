import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2826 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    interface Box<T> {
        T get();
    }

    static Cell<? extends @Nullable Number> widen(Cell<Integer> c) {
        return c;
    }

    static <B> Box<B> box(Cell<B> c) {
        return () -> c.b;
    }

    static <B> Box<@Nullable B> nullBox(Cell<B> c) {
        return () -> null;
    }

    static <B> Function<Function<Cell<B>, Box<B>>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c).get();
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, Box<? extends @Nullable B>>, Cell<B>> read(Cell<B> c) {
        return f -> c;
    }

    void captured(Cell<Integer> ci) {
        store(widen(ci)).apply(EisopIssue2826::box);
        store(widen(ci)).apply(c -> box(c));
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(EisopIssue2826::nullBox);
        // :: error: (return.type.incompatible)
        store(widen(ci)).apply(c -> nullBox(c));
    }

    void capturedSuper(Cell<? super Integer> cs) {
        store(cs).apply(EisopIssue2826::box);
        store(cs).apply(c -> box(c));
        // :: error: (methodref.return.invalid)
        store(cs).apply(EisopIssue2826::nullBox);
        // :: error: (return.type.incompatible)
        store(cs).apply(c -> nullBox(c));
    }

    void capturedWildcard(Cell<Integer> ci) {
        read(widen(ci)).apply(EisopIssue2826::box);
        read(widen(ci)).apply(c -> box(c));
        read(widen(ci)).apply(EisopIssue2826::nullBox);
        read(widen(ci)).apply(c -> nullBox(c));
    }

    static <B> void typeVariable(Cell<B> c) {
        store(c).apply(EisopIssue2826::box);
        store(c).apply(c2 -> box(c2));
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2826::nullBox);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> nullBox(c2));
    }
}
