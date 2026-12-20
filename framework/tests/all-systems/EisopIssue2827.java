// Method references whose function type returns a captured type variable or a type variable.

import java.util.function.Function;

public class EisopIssue2827 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        B value() {
            return b;
        }

        B valueOf(Object o) {
            return b;
        }
    }

    static <B> B staticValue(Cell<B> c) {
        return c.b;
    }

    static Cell<? extends Number> widen(Cell<Integer> c) {
        return c;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c);
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, Function<Object, B>>, Cell<B>> storeBound(Cell<B> c) {
        return f -> {
            c.b = f.apply(c).apply("");
            return c;
        };
    }

    static void capture(Cell<Integer> ci, Cell<?> c, Cell<? super Integer> cs) {
        store(widen(ci)).apply(Cell::value);
        store(widen(ci)).apply(EisopIssue2827::staticValue);
        storeBound(widen(ci)).apply(c2 -> c2::valueOf);
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
        storeBound(c).apply(c2 -> c2::valueOf);
        store(cs).apply(Cell::value);
        storeBound(cs).apply(c2 -> c2::valueOf);
    }

    static <T> void typeVariable(Cell<T> c) {
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
        storeBound(c).apply(c2 -> c2::valueOf);
        storeBound(c).apply(c2 -> c::valueOf);
    }
}
