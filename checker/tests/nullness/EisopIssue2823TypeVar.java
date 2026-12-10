// An unbound method reference whose reference type is a type variable, as an argument of a
// generic method.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2823TypeVar {
    static <X, R> R app(X x, Function<X, R> f) {
        return f.apply(x);
    }

    <U extends @Nullable Object, N extends Object> void m(U u, N n) {
        String s = app(n, N::toString);
        String s2 = app(n, a -> a.toString());
        // :: error: (methodref.receiver.invalid)
        String s3 = app(u, U::toString);
        // :: error: (dereference.of.nullable)
        String s4 = app(u, a -> a.toString());
    }
}
