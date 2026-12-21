// The generic instance method id declared in Box, invoked through a raw Box receiver, has the
// erased type Object id(Object) (JLS 4.8), so there are no type arguments to infer, and its return
// type is the erasure of U, @Nullable Object. Through a parameterized receiver, U is inferred.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2844 {
    static class Box<T> {
        <U> U id(U u) {
            return u;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    void m(Box raw) {
        // :: error: (assignment.type.incompatible)
        @NonNull Object o = raw.id("a");
        // :: error: (return.type.incompatible)
        Function<String, Object> f = x -> raw.id(x);
        @Nullable Object n = raw.id("a");
        Function<String, @Nullable Object> g = x -> raw.id(x);
    }

    void parameterized(Box<String> par) {
        @NonNull Object o = par.id("a");
        Function<String, Object> f = x -> par.id(x);
    }
}
