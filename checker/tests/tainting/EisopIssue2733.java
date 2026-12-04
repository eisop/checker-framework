// A lambda operand of a conditional expression has the target type of the conditional expression.

import org.checkerframework.checker.tainting.qual.PolyTainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Supplier;

public class EisopIssue2733 {
    interface Opt<T> {}

    interface BR<T> {
        Opt<T> getValue();

        static <R> BR<R> of(R r) {
            throw new Error();
        }
    }

    static <K> K just(K k) {
        return k;
    }

    BR<@Untainted String> returned(Opt<@Untainted String> body, boolean b, @Untainted String s) {
        return b ? () -> body : BR.of(s);
    }

    BR<@Untainted String> argument(Opt<@Untainted String> body, boolean b) {
        return just(b ? () -> body : () -> body);
    }

    void taintedBody(boolean b, String tainted, @Untainted String untainted) {
        // :: error: (return.type.incompatible)
        Supplier<@Untainted String> s = b ? () -> tainted : () -> untainted;
    }

    @PolyTainted String poly(boolean b, @PolyTainted String p, @Untainted String u) {
        Supplier<@PolyTainted String> s = b ? () -> p : () -> u;
        return s.get();
    }
}
