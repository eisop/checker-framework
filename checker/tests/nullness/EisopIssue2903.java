// Inference and lub for the capture of `? extends B`, where B is the capture of `? super Integer`,
// as the type argument of a type parameter bounded by another type parameter.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Arrays;
import java.util.List;

public class EisopIssue2903 {
    static class Cell<B> {}

    static class Pair<X, Y extends X> {
        X x;
        Y y;

        Pair(X x, Y y) {
            this.x = x;
            this.y = y;
        }

        Y getY() {
            return y;
        }
    }

    static <B> Pair<? extends B, ? extends B> ext2(Cell<B> c) {
        throw new Error();
    }

    // Only the uses of extn are of interest.
    @SuppressWarnings("type.argument")
    static <B> Pair<? extends @Nullable B, ? extends @NonNull B> extn(Cell<B> c) {
        throw new Error();
    }

    static <A> A first(Pair<? extends A, ? extends A> p) {
        return p.x;
    }

    static <T> T id(T t) {
        return t;
    }

    static <T> void take(T t) {}

    static Pair<? extends String, ? extends String> plain() {
        throw new Error();
    }

    static void use(Cell<? super Integer> c, Cell<? super @Nullable Integer> cn) {
        // The lower bound of the capture of `? super Integer` is Integer, but the capture may be
        // `@Nullable Object`.
        // :: error: (dereference.of.nullable)
        first(ext2(c)).toString();
        // :: error: (dereference.of.nullable)
        id(ext2(c)).y.toString();
        // :: error: (dereference.of.nullable)
        id(ext2(cn)).x.toString();
        id(plain()).y.toString();
        id(plain()).x.toString();
        take(ext2(c));
        List<? extends Pair<?, ?>> l = Arrays.asList(ext2(c), ext2(cn));
        Object o = id(id(ext2(c))).getY();
    }

    static void notCaptured(Cell<String> s) {
        // The qualifier of the upper bound of the wildcard for Y is kept.
        id(extn(s)).y.toString();
        // :: error: (dereference.of.nullable)
        id(extn(s)).x.toString();
    }
}
