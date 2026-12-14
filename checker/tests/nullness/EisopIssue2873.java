// The lub of two type arguments that are uses of the same captured type variable with different
// qualifiers is computed as for any other type variable: it is not the lub of the bounds of the
// wildcard that the type variable was captured from.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2873 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    interface Box<T> {
        T get();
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

    // Must be rejected: accepting it stores null into a Cell<Integer>.
    void captured(
            Cell<? extends @Nullable Number> ce, Cell<? super Integer> cs, Cell<?> cu, boolean f) {
        // :: error: (return.type.incompatible)
        store(ce).apply(x -> f ? box(x) : nullBox(x));
        // :: error: (return.type.incompatible)
        store(ce).apply(x -> f ? nullBox(x) : box(x));
        // :: error: (return.type.incompatible)
        store(cs).apply(x -> f ? box(x) : nullBox(x));
        // :: error: (return.type.incompatible)
        store(cu).apply(x -> f ? box(x) : nullBox(x));
    }

    // Must remain accepted: both operands are Box<CAP>, or the target permits
    // Box<? extends @Nullable CAP>.
    void capturedOk(Cell<? extends @Nullable Number> ce, Cell<? super Integer> cs, boolean f) {
        store(ce).apply(x -> f ? box(x) : box(x));
        store(cs).apply(x -> f ? box(x) : box(x));
        read(ce).apply(x -> f ? box(x) : nullBox(x));
        read(cs).apply(x -> f ? nullBox(x) : box(x));
    }

    static <B> void typeVariable(Cell<B> c, boolean f) {
        // :: error: (return.type.incompatible)
        store(c).apply(x -> f ? box(x) : nullBox(x));
        store(c).apply(x -> f ? box(x) : box(x));
        read(c).apply(x -> f ? box(x) : nullBox(x));
    }
}
