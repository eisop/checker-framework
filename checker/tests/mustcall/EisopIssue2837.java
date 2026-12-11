// A method reference whose receiver type or reference type has a wildcard type argument gives the
// same diagnostics as the equivalent lambda.

import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.Owning;

import java.io.InputStream;

public class EisopIssue2837 {
    static class Cell<B extends @MustCall("close") Object> {
        B value() {
            throw new Error();
        }
    }

    interface MySupplier<R extends @MustCall("close") Object> {
        R get();
    }

    interface MyFunction<A extends @MustCall("close") Object, R extends @MustCall("close") Object> {
        R apply(A a);
    }

    static <B extends @MustCall("close") Object> B supply(MySupplier<B> s) {
        throw new Error();
    }

    static <A extends @MustCall("close") Object, B extends @MustCall("close") Object> B apply(
            MyFunction<A, B> f, A a) {
        throw new Error();
    }

    static void none(@Owning @MustCall({}) Object o) {}

    static void close(@Owning @MustCall("close") Object o) {}

    void superBound(Cell<? super InputStream> cs) {
        close(supply(cs::value));
        close(supply(() -> cs.value()));
        close(apply(Cell<? super InputStream>::value, cs));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(cs::value));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(() -> cs.value()));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(apply(Cell<? super InputStream>::value, cs));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(apply(c -> c.value(), cs));
    }

    void extendsBound(
            Cell<? extends InputStream> in, Cell<? extends @MustCall({}) Number> nu, Cell<?> q) {
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(in::value));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(() -> in.value()));
        none(supply(nu::value));
        none(supply(() -> nu.value()));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(q::value));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(supply(() -> q.value()));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(apply(Cell<? extends InputStream>::value, in));
        // :: error: (argument.type.incompatible)
        // :: error: (type.arguments.not.inferred)
        none(apply(c -> c.value(), in));
        close(apply(Cell<? extends InputStream>::value, in));
    }
}
