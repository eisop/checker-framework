// A member inherited from a raw supertype has the erased type of the member, as a member of a raw
// type does (JLS 4.8), also in a method reference with super or this.

import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2736 {
    static class Box<T> {
        T f;

        Box(T f) {
            this.f = f;
        }

        public T pick(T a) {
            return a;
        }
    }

    static class RawSub extends Box {
        RawSub() {
            super("");
        }

        void methodReferences(Stream<String> ss) {
            ss.map(super::pick);
            ss.map(this::pick);
            // :: error: (methodref.return.invalid)
            Function<String, Object> f = this::pick;
            // :: error: (methodref.return.invalid)
            Function<String, Object> g = super::pick;
        }

        void members() {
            Object o = pick("a");
            // :: error: (dereference.of.nullable)
            o.toString();
            Object g = f;
            // :: error: (dereference.of.nullable)
            g.toString();
            pick(null);
        }
    }

    static class GenericSub<T> extends Box<T> {
        GenericSub(T t) {
            super(t);
        }

        void methodReferences(Stream<T> ss) {
            ss.map(super::pick);
            ss.map(this::pick);
        }
    }

    interface WithDefault<T> {
        default T get(T t) {
            return t;
        }
    }

    static class RawImpl implements WithDefault {}

    void sameAsRawReceiver(RawSub sub, Box raw, GenericSub rawGeneric, RawImpl impl) {
        // :: error: (dereference.of.nullable)
        sub.pick("").toString();
        // :: error: (dereference.of.nullable)
        raw.pick("").toString();
        // A raw receiver whose class inherits the member.
        // :: error: (dereference.of.nullable)
        rawGeneric.pick("").toString();
        // A default method of a raw superinterface.
        // :: error: (dereference.of.nullable)
        impl.get("").toString();
    }

    void parameterizedReceiver(GenericSub<String> sub) {
        sub.pick("").toString();
    }
}
