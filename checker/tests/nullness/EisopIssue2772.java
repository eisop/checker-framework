// Pre- and postconditions with a call to a variable-arity method, with no, one and several
// variable-arity arguments and with a generic variable-arity parameter, and with a boxed argument.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2772 {
    @Pure
    @Nullable String get(String... ks) {
        return null;
    }

    @Pure
    @Nullable String boxed(Integer i) {
        return null;
    }

    @Pure
    @SafeVarargs
    final <U> @Nullable Object gen(U... us) {
        return null;
    }

    @EnsuresNonNull("get(#1, #2)")
    void ensure(String a, String b) {
        throw new Error();
    }

    @EnsuresNonNull("get()")
    void ensureNone() {
        throw new Error();
    }

    @EnsuresNonNull("boxed(#1)")
    void ensureBoxed(int i) {
        throw new Error();
    }

    @EnsuresNonNull("gen(#1)")
    void ensureGen(String a) {
        throw new Error();
    }

    @RequiresNonNull("get(#1)")
    void requires(String a) {
        get(a).length();
    }

    void use(String a, String b, int i) {
        ensure(a, b);
        get(a, b).length();
        // :: error: (dereference.of.nullable)
        get(b, a).length();
        ensureNone();
        get().length();
        ensureBoxed(i);
        boxed(i).hashCode();
        ensureGen(a);
        gen(a).hashCode();
        // :: error: (contracts.precondition.not.satisfied)
        requires(a);
    }
}
