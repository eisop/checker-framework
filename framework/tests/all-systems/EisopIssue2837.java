// A method reference whose receiver type or reference type has a wildcard type argument: the
// compile-time declaration is a member of the capture of that type, as for the equivalent lambda.

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2837 {
    static class Cell<B> {
        B value() {
            throw new Error();
        }

        List<B> list() {
            throw new Error();
        }

        Cell<? super B> nested() {
            throw new Error();
        }

        class Inner {
            B inner() {
                throw new Error();
            }

            class Deep {
                B deep() {
                    throw new Error();
                }
            }
        }
    }

    static class Rec<E extends Rec<E>> {
        E me() {
            throw new Error();
        }

        List<E> all() {
            throw new Error();
        }
    }

    interface MySupplier<T> {
        T get();
    }

    interface MyFunction<A, R> {
        R apply(A a);
    }

    static <B> B supply(Supplier<B> s) {
        throw new Error();
    }

    static <B> B mySupply(MySupplier<B> s) {
        throw new Error();
    }

    static <A, B> B apply(Function<A, B> f, A a) {
        throw new Error();
    }

    static <A, B> B myApply(MyFunction<A, B> f, A a) {
        throw new Error();
    }

    static void superBound(Cell<? super Integer> cs) {
        Object o1 = supply(cs::value);
        Object l1 = supply(() -> cs.value());
        Object o2 = mySupply(cs::value);
        Object l2 = mySupply(() -> cs.value());
        Object o3 = supply(cs::list);
        Object l3 = supply(() -> cs.list());
        Object o4 = supply(cs::nested);
        Object l4 = supply(() -> cs.nested());
        Object o5 = apply(Cell<? super Integer>::value, cs);
        Object l5 = apply(c -> c.value(), cs);
        Object o6 = myApply(Cell<? super Integer>::value, cs);
        Object l6 = myApply(c -> c.value(), cs);
        Object o7 = apply(Cell::value, cs);
        Supplier<?> s = cs::value;
    }

    static void extendsBound(Cell<? extends Number> cs) {
        Number o1 = supply(cs::value);
        Number l1 = supply(() -> cs.value());
        Number o2 = mySupply(cs::value);
        Object o3 = supply(cs::list);
        Object l3 = supply(() -> cs.list());
        Object o4 = supply(cs::nested);
        Number o5 = apply(Cell<? extends Number>::value, cs);
        Number l5 = apply(c -> c.value(), cs);
        Number o6 = myApply(Cell<? extends Number>::value, cs);
        Number o7 = apply(Cell::value, cs);
    }

    static void unbounded(Cell<?> cs) {
        Object o1 = supply(cs::value);
        Object l1 = supply(() -> cs.value());
        Object o2 = mySupply(cs::value);
        Object o3 = supply(cs::list);
        Object o4 = supply(cs::nested);
        Object o5 = apply(Cell<?>::value, cs);
        Object l5 = apply(c -> c.value(), cs);
        Object o6 = myApply(Cell<?>::value, cs);
        Object o7 = apply(Cell::value, cs);
    }

    static void nestedWildcards(
            Cell<? extends Cell<? super Integer>> c1,
            Cell<? super Cell<? super Integer>> c2,
            Cell<Cell<? super Integer>> c3) {
        Object o1 = supply(c1::value);
        Object l1 = supply(() -> c1.value());
        Object o2 = supply(c2::value);
        Object l2 = supply(() -> c2.value());
        Object o3 = supply(c3::value);
        Object o4 = supply(c1.value()::value);
        Object l4 = supply(() -> c1.value().value());
        Object o5 = supply(c3.value()::value);
        Object l5 = supply(() -> c3.value().value());
        Object o6 = apply(Cell<? extends Cell<? super Integer>>::value, c1);
        Object o7 = apply(Cell<? super Cell<? super Integer>>::value, c2);
    }

    // The type before :: has an enclosing type with a wildcard type argument.
    static void enclosing(Cell<? super Integer>.Inner in, Cell<? super Integer>.Inner.Deep deep) {
        Object o1 = supply(in::inner);
        Object l1 = supply(() -> in.inner());
        Object o2 = supply(deep::deep);
        Object l2 = supply(() -> deep.deep());
        Object o3 = apply(Cell<? super Integer>.Inner::inner, in);
        Object l3 = apply(i -> i.inner(), in);
    }

    static void fBounded(Rec<?> r) {
        Rec<?> o1 = supply(r::me);
        Rec<?> l1 = supply(() -> r.me());
        List<? extends Rec<?>> o2 = supply(r::all);
        List<? extends Rec<?>> l2 = supply(() -> r.all());
    }

    static class Plain {
        class Inner {
            String get() {
                return "";
            }
        }
    }

    static class Generic<T> {
        class Inner {
            T get() {
                throw new Error();
            }
        }
    }

    // The enclosing type of an anonymous class is the type of the outer instance of its
    // superclass, but javac's enclosing type is the generic class that lexically encloses it.
    static class Lexical<T> {
        String plain(Plain o) {
            return supply(o.new Inner() {}::get);
        }
    }

    static class Lexical2<X, Y> {
        String generic(Generic<String> o) {
            return supply(o.new Inner() {}::get);
        }
    }
}
