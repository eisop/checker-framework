// A lambda body that returns an invocation whose return type has a wildcard type argument, inferred
// against a target that contains the capture of that return type. The cases without a Nullness
// error are in framework/tests/all-systems/EisopIssue2743.java.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;

public class EisopIssue2743 {
    interface Coll<T, A, R> {}

    interface Box<T> {
        T get();
    }

    interface Str<T> {
        <R> Str<R> map(Function<? super T, ? extends R> f);
    }

    static <T> Coll<T, ?, List<T>> toList() {
        throw new Error();
    }

    static <T> Box<? extends @Nullable T> nullableBox() {
        throw new Error();
    }

    static <T> T first(Str<T> s) {
        throw new Error();
    }

    void stillChecked(Str<@Nullable String> s) {
        s.map(x -> {
            // :: error: (dereference.of.nullable)
            x.toString();
            return toList();
        });
    }

    void nullableCapture(Str<String> s) {
        // The captured type variable keeps the qualifier of its wildcard bound.
        // :: error: (dereference.of.nullable)
        first(s.map(x -> nullableBox())).get().toString();
    }
}
