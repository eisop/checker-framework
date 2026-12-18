// A generic method invoked on a raw receiver is erased, so its type arguments are not inferred.

import org.checkerframework.checker.nullness.qual.NonNull;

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
    }
}
