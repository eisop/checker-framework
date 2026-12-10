// A method reference to a member of an inner class whose enclosing type has type arguments.

import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2765 {
    class Outer<T extends Number> {
        class Plain {
            T t() {
                throw new Error();
            }

            class Deep {
                T t() {
                    throw new Error();
                }
            }
        }

        class Inner<V extends CharSequence> {
            T t() {
                throw new Error();
            }

            V v() {
                throw new Error();
            }
        }
    }

    // Inherits the member classes of Outer, with other type parameters.
    class Sub<A, B extends Number> extends Outer<B> {}

    static <A, R> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    static <R> R sup(Supplier<R> f) {
        throw new Error();
    }

    Integer unbound(Outer<Integer>.Plain plain) {
        return app(plain, Outer<Integer>.Plain::t);
    }

    Integer bound(Outer<Integer>.Plain plain) {
        return sup(plain::t);
    }

    Integer deep(Outer<Integer>.Plain.Deep deep) {
        return app(deep, Outer<Integer>.Plain.Deep::t);
    }

    Integer innerOuterArgument(Outer<Integer>.Inner<String> inner) {
        return app(inner, Outer<Integer>.Inner<String>::t);
    }

    String innerOwnArgument(Outer<Integer>.Inner<String> inner) {
        return app(inner, Outer<Integer>.Inner<String>::v);
    }

    Number wildcard(Outer<? extends Integer>.Plain plain) {
        return app(plain, Outer<? extends Integer>.Plain::t);
    }

    Number innerWildcard(Outer<Integer>.Inner<?> inner) {
        return app(inner, Outer<Integer>.Inner<?>::t);
    }

    Integer inherited(Sub<String, Integer> sub) {
        return app(sub.new Plain(), Sub<String, Integer>.Plain::t);
    }

    Integer anonymous(Outer<Integer> outer) {
        return sup(outer.new Plain() {}::t);
    }
}
