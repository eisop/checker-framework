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

    static class GenF<T> {
        <M> GenF(Function<T, M> f, T t) {}
    }

    static class GenV<T> {
        <M> GenV(T t, M... ms) {}

        T get() {
            throw new RuntimeException();
        }
    }

    class Inner<T> {
        <M> Inner(M m, T t) {}

        T get() {
            throw new RuntimeException();
        }
    }

    static <T> T id(T t) {
        return t;
    }

    static <T extends Object> T nonNull(T t) {
        return t;
    }

    static <T extends Gen<String>> T wrapGen(T t) {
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

    void varargsAndInnerClass(Box rb) {
        id(new GenV<>("y", rb.gm(id("x")), rb.gm(id("z")))).get().toString();
        id(this.new Inner<>(rb.gm(id("x")), "s")).get().toString();
    }

    void failingProblems(Box rb) {
        // :: error: (type.arguments.not.inferred)
        id(rb.gm(wrapGen(new Gen<>(rb.gm(id("x")), null))));
        id(rb.gm(wrapGen(new Gen<>(rb.gm(id("x")), "y"))));
        // The lambda parameter has the type argument of the diamond, @Nullable String.
        // :: error: (type.arguments.not.inferred)
        id(new GenF<>(x -> rb.gm(nonNull(x)), (String) null));
        id(new GenF<>(x -> rb.gm(nonNull(x)), "y"));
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
