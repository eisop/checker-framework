// A generic constructor invoked as an argument of a generic method, for a raw type and through a
// raw enclosing instance.

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2871 {
    static class Box<T> {
        <M> Box(M m, int i) {}

        Box() {}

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

    void raw(Box rb) {
        id(new Box("x", 1));
        id(rb.new In("x"));
    }

    void parameterized() {
        Gen<String> g = id(new Gen<String>(1, "x"));
        Box<String> b = id(new Box<String>("x", 1));
    }
}
