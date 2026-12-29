// Pre- and postconditions with a call to a variable-arity method, with no, one and several
// variable-arity arguments, with a generic variable-arity parameter, with or without a bound, whose
// inferred type argument is an intersection type, and of a static method, and with an unboxed and
// widened argument. A fact about a boxed argument does not apply to another call.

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

    @Pure
    @SafeVarargs
    final <U extends Number> @Nullable Object num(U... us) {
        return null;
    }

    @Pure
    static @Nullable String sget(String... ks) {
        return null;
    }

    @Pure
    @Nullable String wide(long l) {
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

    @EnsuresNonNull("gen(#1, #2)")
    void ensureGenIntersection(String a, Integer b) {
        throw new Error();
    }

    @EnsuresNonNull("num()")
    void ensureNum() {
        throw new Error();
    }

    @EnsuresNonNull("sget(#1, #2)")
    void ensureStatic(String a, String b) {
        throw new Error();
    }

    @EnsuresNonNull("wide(#1)")
    void ensureWide(Integer i) {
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
        // Each call can box `i` to another object.
        // :: error: (dereference.of.nullable)
        boxed(i).hashCode();
        ensureGen(a);
        gen(a).hashCode();
        // :: error: (contracts.precondition.not.satisfied)
        requires(a);
    }

    void use2(String a, String b, Integer i) {
        ensureGenIntersection(a, i);
        gen(a, i).hashCode();
        ensureNum();
        num().hashCode();
        ensureStatic(a, b);
        sget(a, b).length();
        // :: error: (dereference.of.nullable)
        sget(b, a).length();
        ensureWide(i);
        wide(i).hashCode();
    }
}
