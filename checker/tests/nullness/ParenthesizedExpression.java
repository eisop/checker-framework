// Parentheses around an argument do not prevent a precondition or a dependent type that refers to
// the parameter from applying.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Map;

public class ParenthesizedExpression {
    @Nullable Object f;

    @Pure
    @Nullable Object get() {
        return f;
    }

    @EnsuresNonNull("#1.f")
    static void init(ParenthesizedExpression c) {
        c.f = "";
    }

    @RequiresNonNull("#1.f")
    static void needsF(ParenthesizedExpression c) {}

    @RequiresNonNull("#1.get()")
    static void needsGet(ParenthesizedExpression c) {}

    static void keyFor(Map<String, String> m, @KeyFor("#1") String k) {}

    void precondition(ParenthesizedExpression c) {
        init(c);
        needsF((c));
        if (c.get() != null) {
            needsGet((c));
        }
    }

    void containsKey(Map<String, String> m, String k) {
        if (m.containsKey(k)) {
            keyFor((m), k);
        }
    }
}
