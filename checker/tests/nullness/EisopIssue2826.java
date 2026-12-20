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

    // Rejected cases must stay rejected: accepting them lets a @Nullable CAP flow where CAP is
    // required. Accepted cases protect the existing treatment of captures.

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

    // Accepted: the target permits Box<? extends @Nullable CAP>.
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

    interface Maker<B> {
        Box<B> same(Box<B> in);

        Box<@Nullable B> use(Box<B> in);

        Box<? extends B> narrow(Box<B> in);
    }

    static <T> void same(Function<Box<T>, Box<T>> f) {}

    static <T> void useNullable(Function<Box<@Nullable T>, Box<@Nullable T>> f) {}

    static <T> void narrow(Function<Box<T>, Box<? extends T>> f) {}

    // Inference and the visitor each capture the receiver of the method reference, so these
    // compare two distinct captures with the same Java bounds.
    void capturedReceiver(
            Maker<? extends @Nullable Number> me, Maker<? super Integer> ms, Maker<?> mu) {
        // Accepted: the two captures are the same type.
        same(me::same);
        same(ms::same);
        same(mu::same);
        // Rejected: Box<CAP> is not a Box<@Nullable CAP>.
        // :: error: (methodref.param.invalid)
        useNullable(me::use);
        // :: error: (methodref.param.invalid)
        useNullable(ms::use);
        // :: error: (methodref.param.invalid)
        useNullable(mu::use);
        // Accepted: the capture of `? extends CAP` is a subtype of CAP, also if CAP has a lower
        // bound.
        narrow(me::narrow);
        narrow(ms::narrow);
        narrow(mu::narrow);
    }

    static <B> void typeVariableReceiver(Maker<B> m) {
        same(m::same);
        // :: error: (methodref.param.invalid)
        useNullable(m::use);
        narrow(m::narrow);
    }
}
