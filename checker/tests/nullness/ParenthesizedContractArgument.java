// A contract that refers to a parameter applies also if the argument is parenthesized.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

public class ParenthesizedContractArgument {
    @Nullable Object f;

    @Pure
    @Nullable Object get(Object a) {
        return f;
    }

    @EnsuresNonNullIf(expression = "#1", result = true)
    static boolean nonNull(@Nullable Object o) {
        return o != null;
    }

    @EnsuresNonNull("#1.f")
    static void init(ParenthesizedContractArgument c) {
        c.f = "";
    }

    @RequiresNonNull("#1.f")
    static void needsF(ParenthesizedContractArgument c) {}

    @EnsuresNonNullIf(expression = "get(#1)", result = true)
    boolean hasGet(Object a) {
        return get(a) != null;
    }

    void precondition(ParenthesizedContractArgument c) {
        init(c);
        needsF((c));
    }

    void postcondition(ParenthesizedContractArgument c) {
        init((c));
        c.f.toString();
        needsF(c);
    }

    void conditionalPostcondition(@Nullable Object o, Object x) {
        if (nonNull((o))) {
            o.toString();
        }
        if (hasGet((x))) {
            get(x).toString();
        }
        if (hasGet(x)) {
            get((x)).toString();
        }
    }
}
