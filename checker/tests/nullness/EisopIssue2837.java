// A method reference whose receiver type or reference type has a wildcard type argument gives the
// same diagnostics as the equivalent lambda.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

public class EisopIssue2837 {
    static class Cell<B extends @Nullable Object> {
        B value() {
            throw new Error();
        }

        @Nullable B nble() {
            throw new Error();
        }

        List<B> list() {
            throw new Error();
        }

        B id(B b) {
            return b;
        }

        class Inner {
            B inner() {
                throw new Error();
            }
        }
    }

    interface MySupplier<T extends @Nullable Object> {
        T get();
    }

    interface MyFunction<A extends @Nullable Object, R extends @Nullable Object> {
        R apply(A a);
    }

    static <B extends @Nullable Object> B supply(Supplier<B> s) {
        throw new Error();
    }

    static <B extends @Nullable Object> B mySupply(MySupplier<B> s) {
        throw new Error();
    }

    static <A extends @Nullable Object, B extends @Nullable Object> B apply(Function<A, B> f, A a) {
        throw new Error();
    }

    static <A extends @Nullable Object, B extends @Nullable Object> B myApply(
            MyFunction<A, B> f, A a) {
        throw new Error();
    }

    static <A extends @Nullable Object> A unary(UnaryOperator<A> f, A a) {
        throw new Error();
    }

    static <A extends @Nullable Object> A first(UnaryOperator<A> f, A a, A b) {
        throw new Error();
    }

    static <A extends @Nullable Object> A middle(A a, UnaryOperator<A> f, A b) {
        throw new Error();
    }

    static <A extends @Nullable Object> A last(A a, A b, UnaryOperator<A> f) {
        throw new Error();
    }

    Object f = new Object();

    // The upper bound of the capture of `? super Integer` is `@Nullable Object`.
    void superBound(Cell<? super Integer> cs) {
        @Nullable Object o1 = supply(cs::value);
        @Nullable Object l1 = supply(() -> cs.value());
        @Nullable Object o2 = mySupply(cs::value);
        @Nullable Object o3 = apply(Cell<? super Integer>::value, cs);
        @Nullable Object l3 = apply(c -> c.value(), cs);
        @Nullable Object o4 = myApply(Cell<? super Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(cs::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> cs.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = mySupply(cs::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = mySupply(() -> cs.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<? super Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(c -> c.value(), cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = myApply(Cell<? super Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = myApply(c -> c.value(), cs);
        // :: error: (dereference.of.nullable)
        supply(cs::value).toString();
        // :: error: (dereference.of.nullable)
        supply(() -> cs.value()).toString();
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(cs::nble);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> cs.nble());
    }

    void superNullable(Cell<? super @Nullable Integer> cs) {
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(cs::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> cs.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<? super @Nullable Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(c -> c.value(), cs);
    }

    void extendsBound(Cell<? extends Number> nn, Cell<? extends @Nullable Number> nble) {
        f = supply(nn::value);
        f = supply(() -> nn.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(nn::nble);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> nn.nble());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(nble::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> nble.value());
        f = apply(Cell<? extends Number>::value, nn);
        f = apply(c -> c.value(), nn);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<? extends Number>::nble, nn);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(c -> c.nble(), nn);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<? extends @Nullable Number>::value, nble);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(c -> c.value(), nble);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = myApply(Cell<? extends @Nullable Number>::value, nble);
    }

    void unbounded(Cell<?> un) {
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(un::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> un.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<?>::value, un);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(c -> c.value(), un);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = myApply(Cell<?>::value, un);
    }

    void nested(Cell<? extends Cell<? super Integer>> c1, Cell<? super Cell<? super Integer>> c2) {
        f = supply(c1::value);
        f = supply(() -> c1.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(c2::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> c2.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(c1.value()::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> c1.value().value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(c1.value()::nble);
    }

    void assignment(Cell<? super Integer> cs, Cell<? extends Number> nn) {
        Supplier<? extends @Nullable Object> ok1 = cs::value;
        Supplier<Number> ok2 = nn::value;
        // :: error: (methodref.return.invalid)
        Supplier<Object> bad1 = cs::value;
        // :: error: (return.type.incompatible)
        Supplier<Object> bad2 = () -> cs.value();
        // :: error: (methodref.return.invalid)
        Supplier<Number> bad3 = nn::nble;
    }

    void list(Cell<? super Integer> cs) {
        List<? extends @Nullable Object> ok1 = supply(cs::list);
        List<? extends @Nullable Object> ok2 = supply(() -> cs.list());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        List<? extends Object> bad1 = supply(cs::list);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        List<? extends Object> bad2 = supply(() -> cs.list());
    }

    void enclosing(Cell<? super Integer>.Inner in) {
        @Nullable Object o1 = supply(in::inner);
        @Nullable Object l1 = supply(() -> in.inner());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(in::inner);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = supply(() -> in.inner());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = apply(Cell<? super Integer>.Inner::inner, in);
    }

    // The same inference variable is the parameter and the return type of the function type, and
    // it has another lower bound, Integer, which is a subtype of the capture.
    void sameParameterAndReturn(Cell<? super Integer> cs, UnaryOperator<? super Integer> op) {
        @Nullable Object o1 = unary(cs::id, 1);
        Stream<? super Integer> o2 = Stream.iterate(1, op::apply);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        f = unary(cs::id, 1);
        // :: error: (type.arguments.not.inferred)
        unary(cs::id, null);
    }

    // The lower bounds Integer and Double are not comparable, but the capture of ? super Number,
    // also a lower bound and an upper bound, is a supertype of both, in any order.
    void incomparableLowerBounds(Cell<? super Number> cn) {
        first(cn::id, 1, 2.0);
        middle(1, cn::id, 2.0);
        last(1, 2.0, cn::id);
    }
}
