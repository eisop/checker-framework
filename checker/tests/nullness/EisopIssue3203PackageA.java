package eisopissue3203.lib;

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

/** A contract is resolved from this class, also if the call is in another package. */
public class EisopIssue3203PackageA {
    @Pure
    @Nullable Object find(String s) {
        return s.isEmpty() ? null : s;
    }

    @Pure
    protected @Nullable Object find(Integer i) {
        return i;
    }

    @Pure
    public @Nullable Object find(Object o) {
        return null;
    }

    @EnsuresNonNull("find(#1)")
    public void ensure(String s) {
        if (find(s) == null) {
            throw new Error();
        }
    }

    @EnsuresNonNull("find(#1)")
    public void ensure(Integer i) {
        if (find(i) == null) {
            throw new Error();
        }
    }

    @EnsuresNonNullIf(expression = "find(#1)", result = true)
    public boolean has(String s) {
        return find(s) != null;
    }

    void use(String s, Integer i) {
        ensure(s);
        find(s).toString();
        ensure(i);
        find(i).toString();
    }

    // All overloads are package-private.

    @Pure
    @Nullable Object get(String s) {
        return s;
    }

    @Pure
    @Nullable Object get(Integer i) {
        return i;
    }

    @EnsuresNonNull("get(#1)")
    public void ensureGet(String s) {
        if (get(s) == null) {
            throw new Error();
        }
    }
}
