import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2833 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    static <B> B staticValue(Cell<B> c) {
        return c.b;
    }

    static <B> @Nullable B nullableValue(Cell<B> c) {
        return null;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    static void captureSuper(Cell<? super Integer> cs) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        // No error: for Function#apply, the visitor checks the return type of a method reference
        // against the upper bound of a captured type variable.
        store(cs).apply(EisopIssue2833::nullableValue);
        // :: error: (return.type.incompatible)
        store(cs).apply(c -> nullableValue(c));
    }

    static void captureSuperNullable(Cell<? super @Nullable Integer> cs) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        store(cs).apply(EisopIssue2833::nullableValue);
        store(cs).apply(c -> nullableValue(c));
    }

    static void captureExtends(Cell<? extends Integer> cs) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        // :: error: (methodref.return.invalid)
        store(cs).apply(EisopIssue2833::nullableValue);
        // :: error: (return.type.incompatible)
        store(cs).apply(c -> nullableValue(c));
    }
}
