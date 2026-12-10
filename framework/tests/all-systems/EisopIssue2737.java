// An unbound method reference to a member of an inner class of a generic class, written with the
// raw name Outer.Inner.

import java.util.function.Function;

@SuppressWarnings("rawtypes")
public class EisopIssue2737 {
    class Outer<T extends Number> {
        class Inner<V extends CharSequence> {
            T t() {
                throw new Error();
            }
        }

        class Plain {
            T t() {
                throw new Error();
            }
        }
    }

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    Integer inner(Outer<Integer>.Inner<String> inner) {
        return app(inner, Outer.Inner::t);
    }

    Integer plain(Outer<Integer>.Plain plain) {
        return app(plain, Outer.Plain::t);
    }

    Integer wildcard(Outer<? extends Integer>.Plain plain) {
        return app(plain, Outer.Plain::t);
    }

    Object unbounded(Outer<?>.Inner<?> inner) {
        return app(inner, Outer.Inner::t);
    }
}
