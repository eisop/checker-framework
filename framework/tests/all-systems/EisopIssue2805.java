// The receiver of an unbound method reference whose reference type is a wildcard parameterization
// of an F-bounded class.

import java.util.function.Function;

public class EisopIssue2805 {
    static class FB<T extends Comparable<T>> {
        T top() {
            throw new Error();
        }

        class Plain {
            T t() {
                throw new Error();
            }
        }
    }

    static class C<T extends Number> {
        T get() {
            throw new Error();
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    Object fBounded(FB<?> fb) {
        return app(fb, FB<?>::top);
    }

    Object fBoundedExtends(FB<? extends String> fb) {
        return app(fb, FB<? extends String>::top);
    }

    Object inner(FB<?>.Plain p) {
        return app(p, FB<?>.Plain::t);
    }

    Number bounded(C<?> c) {
        return app(c, C<?>::get);
    }
}
