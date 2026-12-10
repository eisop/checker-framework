// A method reference whose receiver type or reference type has a wildcard type argument gives the
// same diagnostics as the equivalent lambda.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public class EisopIssue2837 {
    static class Cell<B> {
        B value() {
            throw new Error();
        }

        B id(B b) {
            return b;
        }
    }

    interface MyFunction<A, R> {
        R apply(A a);
    }

    static <B> B supply(Supplier<B> s) {
        throw new Error();
    }

    static <A, B> B apply(Function<A, B> f, A a) {
        throw new Error();
    }

    static <A, B> B myApply(MyFunction<A, B> f, A a) {
        throw new Error();
    }

    static <A> A unary(UnaryOperator<A> f, A a) {
        throw new Error();
    }

    // The upper bound of the capture of `? super @Untainted Integer` is `@Tainted Object`.
    void superBound(Cell<? super @Untainted Integer> cs) {
        @Tainted Object t1 = supply(cs::value);
        @Tainted Object t2 = supply(() -> cs.value());
        @Tainted Object t3 = apply(Cell<? super @Untainted Integer>::value, cs);
        @Tainted Object t4 = myApply(Cell<? super @Untainted Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u1 = supply(cs::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u2 = supply(() -> cs.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u3 = apply(Cell<? super @Untainted Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u4 = apply(c -> c.value(), cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u5 = myApply(Cell<? super @Untainted Integer>::value, cs);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u6 = myApply(c -> c.value(), cs);
    }

    void extendsBound(
            Cell<? extends @Untainted Number> un, Cell<? extends @Tainted Number> ta, Cell<?> q) {
        @Untainted Object u1 = supply(un::value);
        @Untainted Object u2 = supply(() -> un.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u3 = supply(ta::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u4 = supply(() -> ta.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u5 = supply(q::value);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u6 = supply(() -> q.value());
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u7 = apply(Cell<? extends @Tainted Number>::value, ta);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object u8 = apply(c -> c.value(), ta);
        @Untainted Object u9 = apply(Cell<? extends @Untainted Number>::value, un);
    }

    // The same inference variable is the parameter and the return type of the function type, and
    // it has another lower bound, Integer, which is a subtype of the capture.
    void sameParameterAndReturn(
            Cell<? super @Untainted Integer> cs, @Untainted Integer u, @Tainted Integer t) {
        @Tainted Object o1 = unary(cs::id, u);
        // :: error: (assignment.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        @Untainted Object o2 = unary(cs::id, u);
        // :: error: (type.arguments.not.inferred)
        unary(cs::id, t);
    }
}
