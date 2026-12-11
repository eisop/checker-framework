// The result of an erased generic constructor or method of a raw type, as an argument of a generic
// method, has the erased type.

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2871 {
    static class Box<T> {
        <M> Box(M m) {}

        <M> M gm(M m) {
            return m;
        }
    }

    static <T> T id(T t) {
        return t;
    }

    void rawReceiver(Box rb) {
        // The erasure of M is its bound, @Nullable Object.
        // :: error: (dereference.of.nullable)
        id(rb.gm("x")).toString();
    }

    static class Sub<U> extends Box<String> {
        Sub() {
            super("x");
        }
    }

    void inheritedThroughRawSubclass(Sub rs) {
        // :: error: (dereference.of.nullable)
        id(rs.gm("x")).toString();
    }

    void rawConstructor() {
        id(new Box("x")).toString();
    }

    void parameterized(Box<String> b) {
        id(b.gm("x")).toString();
        id(new Box<String>("x")).toString();
    }
}
