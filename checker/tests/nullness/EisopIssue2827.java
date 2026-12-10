// A method reference that returns @Nullable B for a function type that expects B, where B is a
// captured type variable or a type variable.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2827 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        @Nullable B nullValue() {
            return null;
        }

        B value() {
            return b;
        }

        @Nullable B nullValueOf(Object o) {
            return null;
        }

        B valueOf(Object o) {
            return b;
        }
    }

    interface Getter<T, R> {
        R get(T t);
    }

    static <B> @Nullable B staticNullValue(Cell<B> c) {
        return null;
    }

    static <B> B staticValue(Cell<B> c) {
        return c.b;
    }

    static Cell<? extends @Nullable Number> widen(Cell<Integer> c) {
        return c;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c);
            return c;
        };
    }

    static <B> Function<Getter<Cell<B>, B>, Cell<B>> storeGetter(Cell<B> c) {
        return f -> {
            c.b = f.get(c);
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, Function<Object, B>>, Cell<B>> storeBound(Cell<B> c) {
        return f -> {
            c.b = f.apply(c).apply("");
            return c;
        };
    }

    static void nullableCapture(Cell<Integer> ci) {
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(Cell::nullValue);
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(EisopIssue2827::staticNullValue);
        // :: error: (methodref.return.invalid)
        storeGetter(widen(ci)).apply(Cell::nullValue);
        // :: error: (methodref.return.invalid)
        storeGetter(widen(ci)).apply(EisopIssue2827::staticNullValue);
        store(widen(ci)).apply(Cell::value);
        store(widen(ci)).apply(EisopIssue2827::staticValue);
        store(widen(ci)).apply(c -> c.value());
        store(widen(ci)).apply(c -> staticValue(c));
        // TODO: should be a return.type.incompatible error; see eisop#2852.
        store(widen(ci)).apply(c -> c.nullValue());
        storeGetter(widen(ci)).apply(Cell::value);
        storeGetter(widen(ci)).apply(EisopIssue2827::staticValue);
    }

    static void unboundedCapture(Cell<?> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::nullValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2827::staticNullValue);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> c2.nullValue());
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> staticNullValue(c2));
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
        store(c).apply(c2 -> c2.value());
        store(c).apply(c2 -> staticValue(c2));
    }

    static void nonNullCapture(Cell<? extends Number> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::nullValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2827::staticNullValue);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> c2.nullValue());
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> staticNullValue(c2));
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
    }

    static <T extends @Nullable Object> void typeVariable(Cell<T> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::nullValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2827::staticNullValue);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> c2.nullValue());
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> staticNullValue(c2));
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
    }

    static void boundCapture(Cell<Integer> ci, Cell<?> c) {
        storeBound(widen(ci)).apply(c2 -> c2::valueOf);
        // TODO: should be a methodref.return.invalid error; see eisop#2852.
        storeBound(widen(ci)).apply(c2 -> c2::nullValueOf);
        // :: error: (methodref.return.invalid)
        storeBound(c).apply(c2 -> c2::nullValueOf);
        storeBound(c).apply(c2 -> c2::valueOf);
    }

    static <T extends @Nullable Object> void boundTypeVariable(Cell<T> c) {
        // :: error: (methodref.return.invalid)
        storeBound(c).apply(c2 -> c2::nullValueOf);
        storeBound(c).apply(c2 -> c2::valueOf);
        // :: error: (methodref.return.invalid)
        storeBound(c).apply(c2 -> c::nullValueOf);
        storeBound(c).apply(c2 -> c::valueOf);
    }

    // A capture whose lower bound is @Nullable accepts a @Nullable B.
    static void nullableLowerBound(Cell<? super @Nullable Integer> c) {
        store(c).apply(Cell::nullValue);
        store(c).apply(c2 -> c2.nullValue());
        storeBound(c).apply(c2 -> c2::nullValueOf);
    }

    static void nonNullLowerBound(Cell<? super Integer> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::nullValue);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> c2.nullValue());
        // :: error: (methodref.return.invalid)
        storeBound(c).apply(c2 -> c2::nullValueOf);
    }
}
