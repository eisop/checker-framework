// A generic constructor or method that is a member of a raw type is erased (JLS 4.8), so it has no
// type arguments to infer, also as an argument of a generic method.

import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2871 {
    static class Box<T> {
        <M> Box(M m, int i) {}

        Box() {}

        <M> M gm(M m) {
            return m;
        }

        class In {
            <M> In(M m) {}
        }
    }

    static class Gen<T> {
        <M> Gen(M m, T t) {}
    }

    static <T> T id(T t) {
        return t;
    }

    void rawConstructor() {
        id(new Box("x", 1));
        id(id(new Box("x", 1)));
        Object o = id(new Box("x", 1));
        Box b = id(new Box("x", 1));
    }

    void rawEnclosingInstance(Box rb) {
        id(rb.new In("x"));
        id(new Box().new In("x"));
    }

    void rawReceiver(Box rb) {
        id(rb.gm("x"));
        Object o = id(rb.gm("x"));
    }

    void otherContexts(Box rb, boolean c) {
        Gen<String> g1 = new Gen<>(new Box("x", 1), "y");
        Gen<String> g2 = new Gen<String>(new Box("x", 1), "y");
        List<Box> l = Arrays.asList(new Box("x", 1), new Box("y", 2));
        Object o = id(c ? new Box("x", 1) : null);
        Supplier<Object> s = () -> id(new Box("x", 1));
        Consumer<String> f = x -> id(rb.gm(x));
        BiFunction<String, Integer, Box> ctor = Box::new;
    }

    void parameterized() {
        Gen<String> g = id(new Gen<String>(1, "x"));
        Box<String> b = id(new Box<String>("x", 1));
        String s = id(new Box<String>().gm("x"));
    }
}
