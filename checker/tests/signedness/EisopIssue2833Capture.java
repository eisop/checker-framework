// A qualified value of a captured type variable whose lower bound is a String is not a String: the
// capture may stand for any supertype of String, such as `@Signed Object` for the
// `Cell<@Signed Object>` below, so its qualifier must be compatible with that of the capture.
// Otherwise an `@Unsigned Object` could be returned as a `@Signed Object`.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.Unsigned;

import java.util.function.Function;

public class EisopIssue2833Capture {
    static class Cell<B> {
        B b;
        @Unsigned B u;

        Cell(B b, @Unsigned B u) {
            this.b = b;
            this.u = u;
        }

        @Unsigned B unsigned() {
            return u;
        }

        void set(B v) {
            b = v;
        }
    }

    static <B> void update(Cell<B> c, Function<Cell<B>, B> f) {
        c.b = f.apply(c);
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        return f -> {
            c.b = f.apply(c);
            return c;
        };
    }

    static void fieldRead(Cell<? super String> c) {
        // :: error: (return.type.incompatible)
        update(c, x -> x.u);
    }

    static void badReturn(Cell<? super String> c) {
        // :: error: (return.type.incompatible)
        store(c).apply(x -> x.unsigned());
    }

    static void badAssign(Cell<? super String> c) {
        store(c).apply(x -> {
            // :: error: (assignment.type.incompatible)
            x.b = x.unsigned();
            return x.b;
        });
    }

    static void badSet(Cell<? super String> c) {
        store(c).apply(x -> {
            // :: error: (argument.type.incompatible)
            x.set(x.unsigned());
            return x.b;
        });
    }

    // Each method above would let this return its @Unsigned argument.
    static @Signed Object demonstrate(@Signed Object s, @Unsigned Object u) {
        Cell<@Signed Object> c = new Cell<@Signed Object>(s, u);
        badAssign(c);
        return c.b;
    }

    // Actual String values, and numeric values with matching qualifiers, are accepted.
    static void strings(Cell<? super String> c, String str, boolean flag) {
        c.b = str;
        c.set(flag ? "a" : str);
        store(c).apply(x -> str);
        store(c).apply(x -> flag ? "a" : str);
    }

    static void numbers(
            Cell<? super @Signed Integer> signed,
            Cell<? super @Unsigned Integer> unsigned,
            @Signed Integer si,
            @Unsigned Integer ui,
            boolean flag) {
        signed.b = si;
        signed.set(flag ? si : 1);
        unsigned.b = ui;
        // :: error: (assignment.type.incompatible)
        signed.b = ui;
        // :: error: (argument.type.incompatible)
        signed.set(flag ? si : ui);
        // :: error: (assignment.type.incompatible)
        unsigned.b = si;
    }

    // A primitive value is compared with the lower bound of a captured type variable, as a boxed
    // value is.
    static void primitives(
            java.util.List<? super @Signed Integer> l,
            Cell<? super @Signed Integer> c,
            @Unsigned int u,
            @Signed int si,
            @Unsigned Integer boxed,
            boolean flag) {
        // :: error: (argument.type.incompatible)
        l.add(u);
        // :: error: (argument.type.incompatible)
        l.add(boxed);
        // :: error: (assignment.type.incompatible)
        c.b = u;
        // :: error: (return.type.incompatible)
        update(c, x -> u);
        // :: error: (return.type.incompatible)
        update(c, x -> flag ? x.b : u);
        l.add(si);
        c.b = si;
        update(c, x -> flag ? x.b : si);
    }

    // A primitive branch of a conditional for a Cell<@Signed Integer> stores an @Unsigned value.
    static @Signed Integer primitiveFlow(@Signed Integer s, @Unsigned int u) {
        Cell<@Signed Integer> c = new Cell<@Signed Integer>(s, 0);
        // :: error: (return.type.incompatible)
        update(c, x -> u);
        return c.b;
    }
}
