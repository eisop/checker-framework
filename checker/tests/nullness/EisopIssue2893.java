// Test case for EISOP issue #2893:
// https://github.com/eisop/checker-framework/issues/2893

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
class EisopIssue2893 {
    static class Box<T> {
        <M> Box(M m) {}

        <M> M gm(M m) {
            return m;
        }

        <M> M gf(Function<M, M> f) {
            throw new RuntimeException();
        }

        <M> M gs(Supplier<M> s) {
            throw new RuntimeException();
        }
    }

    static class Gen<T> {
        <M> Gen(M m, T t) {}

        T get() {
            throw new RuntimeException();
        }
    }

    static <T> T id(T t) {
        return t;
    }

    static <T> T wrap(T t) {
        return t;
    }

    static <T, M> Gen<T> mk(M m, T t) {
        return new Gen<>(m, t);
    }

    // The erased invocation rb.gm(...) separates id("x") from the problem of the outer id(...),
    // which includes the diamond.
    void diamond(Box rb) {
        id(new Gen<>(rb.gm(id("x")), "y"));
        Gen<String> g = id(new Gen<>(rb.gm(id("x")), "y"));
        id(id(new Gen<>(rb.gm(id("x")), "y")));
        new Gen<>(id(new Gen<>(rb.gm(id("x")), "y")), "z");
        id(new Gen<>(rb.gm(id("x")), "y") {});
    }

    void genericMethod(Box rb) {
        id(mk(rb.gm(id("x")), "y"));
    }

    void erasedConstructor(Box rb) {
        id(new Gen<>(new Box(id("x")), "y"));
    }

    void nestedDiamonds(Box rb) {
        id(new Gen<>(rb.gm(new Gen<>("a", "b")), "y"));
        id(new Gen<>(rb.gm(id(new Gen<>("a", "b"))), "y"));
        id(new Gen<>(rb.gm(new Gen<>(rb.gm(id("x")), "z")), "y"));
        id(new Gen<>(rb.gm(mk(rb.gm(id("x")), "q")), "y"));
    }

    // wrap(...) is inferred on its own, and its problem includes the diamond but not id("x").
    void twoErasedInvocations(Box rb) {
        id(rb.gm(wrap(new Gen<>(rb.gm(id("x")), "y"))));
    }

    void conditional(Box rb, boolean b) {
        id(b ? new Gen<>(rb.gm(id("x")), "y") : new Gen<>(rb.gm(id("x")), "z"));
    }

    void lambdasAndMethodReferences(Box rb) {
        id(new Gen<>(rb.gf(id(x -> x)), "y"));
        id(new Gen<>(rb.gs(id(() -> "x")), "y"));
        id(new Gen<>(rb.gf(id(String::valueOf)), "y"));
        id(new Gen<>(rb.gf(EisopIssue2893::id), "y"));
        Supplier<Gen<String>> s = id(() -> new Gen<>(rb.gm(id("x")), "y"));
    }

    void inferredTypes(Box rb) {
        id(new Gen<>(rb.gm(id("x")), id("y"))).get().toString();
        id(new Gen<>(rb.gm(id(null)), "y")).get().toString();
        // :: error: (dereference.of.nullable)
        id(new Gen<>(rb.gm(id("x")), (String) null)).get().toString();
        Gen<@Nullable String> ok = id(new Gen<>(rb.gm(id("x")), null));
        // :: error: (type.arguments.not.inferred)
        Gen<String> bad = id(new Gen<>(rb.gm(id("x")), null));
    }
}
