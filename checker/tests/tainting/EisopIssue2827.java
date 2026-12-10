// A method reference that returns @Tainted B for a function type that expects B, where B is a
// captured type variable or a type variable.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;

public class EisopIssue2827 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        @Tainted B taintedValue() {
            throw new Error();
        }

        B value() {
            return b;
        }
    }

    static <B> @Tainted B staticTaintedValue(Cell<B> c) {
        throw new Error();
    }

    static <B> B staticValue(Cell<B> c) {
        return c.b;
    }

    static Cell<? extends @Tainted Number> widen(Cell<@Untainted Integer> c) {
        return c;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c);
            return c;
        };
    }

    static void capture(Cell<@Untainted Integer> ci, Cell<?> c) {
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(Cell::taintedValue);
        // :: error: (methodref.return.invalid)
        store(widen(ci)).apply(EisopIssue2827::staticTaintedValue);
        store(widen(ci)).apply(Cell::value);
        store(widen(ci)).apply(EisopIssue2827::staticValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::taintedValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2827::staticTaintedValue);
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
    }

    static <T> void typeVariable(Cell<T> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::taintedValue);
        // :: error: (methodref.return.invalid)
        store(c).apply(EisopIssue2827::staticTaintedValue);
        store(c).apply(Cell::value);
        store(c).apply(EisopIssue2827::staticValue);
    }

    // A capture whose lower bound is @Tainted accepts a @Tainted B.
    static void taintedLowerBound(Cell<? super @Tainted Integer> c) {
        store(c).apply(Cell::taintedValue);
        store(c).apply(c2 -> c2.taintedValue());
    }

    static void untaintedLowerBound(Cell<? super @Untainted Integer> c) {
        // :: error: (methodref.return.invalid)
        store(c).apply(Cell::taintedValue);
        // :: error: (return.type.incompatible)
        store(c).apply(c2 -> c2.taintedValue());
    }
}
