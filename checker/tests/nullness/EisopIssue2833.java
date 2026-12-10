import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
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
        // :: error: (methodref.return.invalid)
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

    // A type variable whose only bound is a capture of `? super Integer` is inferred to be the
    // captured type variable, as by javac. With another bound below the lower bound of the
    // capture, it is inferred from the lower bound, so a @Nullable target is fine.
    static <T> T pick(List<? super T> l) {
        throw new Error();
    }

    @Nullable Integer nullableField;

    void pickSuper(List<? super Integer> l) {
        Integer i = pick(l);
        nullableField = pick(l);
        @Nullable Integer n = pick(l);
        // :: error: (dereference.of.nullable)
        pick(l).toString();
    }

    // The result of a generic method stored into a capture of `? super Integer`.
    static class Box<B> {
        B b;

        Box(B b) {
            this.b = b;
        }

        void set(B b) {
            this.b = b;
        }
    }

    static <T> @Nullable T makeNullable() {
        return null;
    }

    static <T> @NonNull T makeNonNull() {
        throw new Error();
    }

    void storeIntoSuper(Box<? super Integer> nonNull, Box<? super @Nullable Integer> nullable) {
        // :: error: (assignment.type.incompatible)
        nonNull.b = makeNullable();
        // :: error: (argument.type.incompatible)
        nonNull.set(makeNullable());
        nonNull.b = makeNonNull();
        nullable.b = makeNullable();
        nullable.b = makeNonNull();
        nullable.set(makeNonNull());
    }

    // A conditional expression with a null branch stored into a capture of a wildcard
    // with a non-null lower bound.
    static boolean flag;

    void conditionalIntoSuper(
            List<? super String> ls, Box<? super String> bs, String s, @Nullable String ns) {
        // :: error: (argument.type.incompatible)
        ls.add(flag ? "a" : null);
        // :: error: (argument.type.incompatible)
        ls.add(flag ? s : ns);
        // :: error: (assignment.type.incompatible)
        bs.b = flag ? s : ns;
        // :: error: (argument.type.incompatible)
        bs.set(flag ? "a" : null);
        // :: error: (argument.type.incompatible)
        ls.add(flag ? makeNullable() : s);
        ls.add(flag ? "a" : s);
    }

    // A conditional is checked by its result expressions, which keeps the type arguments that its
    // least upper bound drops.
    void nestedTypeArgument(List<? super List<String>> l, List<String> ls) {
        // :: error: (argument.type.incompatible)
        l.add(flag ? new java.util.ArrayList<@Nullable String>() : ls);
        l.add(flag ? new java.util.ArrayList<String>() : ls);
    }
}
