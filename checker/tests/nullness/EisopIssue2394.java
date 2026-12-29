// Type argument inference for a lambda whose body invokes a generic method with a lambda argument,
// where both parameters are functional interfaces whose results are wildcard-parameterized.

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2394 {
    interface Flow<T> {}

    static <K> Flow<K> just(K value) {
        throw new Error();
    }

    static <R> Flow<R> flatMap(Function<Object[], ? extends Flow<? extends R>> f) {
        throw new Error();
    }

    static <R> Flow<R> then(Supplier<? extends Flow<? extends R>> s) {
        throw new Error();
    }

    static Flow<Object[]> f() {
        return flatMap(a -> then(() -> just(a)));
    }
}
