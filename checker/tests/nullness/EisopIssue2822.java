// A method reference whose type before :: is a ? super wildcard parameterization gets the same
// diagnostics as the equivalent lambda: the result is the capture of ? super String, whose upper
// bound is @Nullable Object.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2822 {
    static class Box<T extends @Nullable Object> {
        T get() {
            throw new Error();
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        return f.apply(a);
    }

    @NonNull Object methodReference(Box<? super String> bs) {
        // :: error: (return.type.incompatible) :: error: (type.arguments.not.inferred)
        return app(bs, Box<? super String>::get);
    }

    @NonNull Object lambda(Box<? super String> bs) {
        // :: error: (return.type.incompatible) :: error: (type.arguments.not.inferred)
        return app(bs, b -> b.get());
    }

    @Nullable Object nullableMethodReference(Box<? super String> bs) {
        return app(bs, Box<? super String>::get);
    }

    @Nullable Object nullableLambda(Box<? super String> bs) {
        return app(bs, b -> b.get());
    }
}
