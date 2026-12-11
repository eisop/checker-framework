import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;

public class EisopIssue2828 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    static Cell<? extends @Nullable Number> widen(Cell<Integer> c) {
        return c;
    }

    static <B> List<? super B> superList(Cell<B> c) {
        throw new Error();
    }

    static <B> List<? super @Nullable B> superNullableList(Cell<B> c) {
        throw new Error();
    }

    static <B> Function<Function<Cell<B>, List<? super @Nullable B>>, Cell<B>> addNull(Cell<B> c) {
        return f -> {
            f.apply(c).add(null);
            return c;
        };
    }

    static <B> Function<Function<Cell<B>, List<? super B>>, Cell<B>> addValue(Cell<B> c) {
        return f -> {
            f.apply(c).add(c.b);
            return c;
        };
    }

    // The rejected cases compare a capture with the capture of `? super @Nullable CAP`, whose lower
    // bound is @Nullable CAP: being within its bounds does not make CAP a subtype of it. Accepting
    // them lets null flow into a list of CAP.

    // The subtype, CAP, has no lower bound.
    void captured(Cell<Integer> ci) {
        // :: error: (methodref.return.invalid)
        addNull(widen(ci)).apply(EisopIssue2828::superList);
        // :: error: (return.type.incompatible)
        addNull(widen(ci)).apply(c -> superList(c));
        addNull(widen(ci)).apply(EisopIssue2828::superNullableList);
        addNull(widen(ci)).apply(c -> superNullableList(c));
        addValue(widen(ci)).apply(EisopIssue2828::superList);
        addValue(widen(ci)).apply(c -> superList(c));
        addValue(widen(ci)).apply(EisopIssue2828::superNullableList);
        addValue(widen(ci)).apply(c -> superNullableList(c));
    }

    // The subtype, CAP, has a lower bound, too, but different Java bounds.
    void capturedSuper(Cell<? super Integer> cs) {
        // :: error: (methodref.return.invalid)
        addNull(cs).apply(EisopIssue2828::superList);
        // :: error: (return.type.incompatible)
        addNull(cs).apply(c -> superList(c));
        addNull(cs).apply(EisopIssue2828::superNullableList);
        addNull(cs).apply(c -> superNullableList(c));
        addValue(cs).apply(EisopIssue2828::superList);
        addValue(cs).apply(c -> superList(c));
        addValue(cs).apply(EisopIssue2828::superNullableList);
        addValue(cs).apply(c -> superNullableList(c));
    }

    static <B> void typeVariable(Cell<B> c) {
        // :: error: (type.arguments.not.inferred)
        addNull(c).apply(EisopIssue2828::superList);
        // :: error: (return.type.incompatible) :: error: (type.arguments.not.inferred)
        addNull(c).apply(c2 -> superList(c2));
        addNull(c).apply(EisopIssue2828::superNullableList);
        addNull(c).apply(c2 -> superNullableList(c2));
        addValue(c).apply(EisopIssue2828::superList);
        addValue(c).apply(c2 -> superList(c2));
        addValue(c).apply(EisopIssue2828::superNullableList);
        addValue(c).apply(c2 -> superNullableList(c2));
    }
}
