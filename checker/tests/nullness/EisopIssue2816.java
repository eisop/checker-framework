// A member of a raw type is erased (JLS 4.8), also if it is the compile-time declaration of a
// bound method reference: its return type is the erasure of its declared return type. A lambda, a
// method reference, and an invocation agree, for a raw receiver and for a receiver whose class
// extends the raw type.

import org.checkerframework.checker.nullness.qual.NonNull;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2816 {
    static class Box<T> {
        <U> U id(U u) {
            return u;
        }

        static <U> U sid(U u) {
            return u;
        }

        class Inner {
            <U> U iid(U u) {
                return u;
            }
        }
    }

    static class RawSub extends Box {}

    static class ParSub extends Box<String> {}

    interface Marker {}

    static <A, R> R app(Function<A, R> f, A a) {
        return f.apply(a);
    }

    static <B, A, R> R app2(BiFunction<B, A, R> f, B b, A a) {
        return f.apply(b, a);
    }

    void stream(Stream<String> ss, Box raw, RawSub sub, Box<String> par) {
        ss.map(raw::id);
        ss.map(sub::id);
        ss.map(x -> raw.id(x));
        // :: error: (type.arguments.not.inferred)
        Stream<@NonNull Object> s1 = ss.map(raw::id);
        // :: error: (type.arguments.not.inferred)
        Stream<@NonNull Object> s2 = ss.map(sub::id);
        // :: error: (type.arguments.not.inferred)
        Stream<@NonNull Object> s3 = ss.map(x -> raw.id(x));
        Stream<@NonNull Object> s4 = ss.map(par::id);
        // :: error: (dereference.of.nullable)
        ss.map(raw::id).forEach(x -> x.toString());
        // :: error: (dereference.of.nullable)
        ss.map(sub::id).forEach(x -> x.toString());
        // :: error: (dereference.of.nullable)
        ss.map(x -> raw.id(x)).forEach(x -> x.toString());
        ss.map(par::id).forEach(x -> x.toString());
    }

    void rawReceiver(Box raw) {
        // :: error: (dereference.of.nullable)
        app(raw::id, "a").toString();
        // :: error: (dereference.of.nullable)
        app(x -> raw.id(x), "a").toString();
        // :: error: (dereference.of.nullable)
        raw.id("a").toString();
        // :: error: (methodref.return.invalid)
        Function<String, Object> f = raw::id;
    }

    void subclassOfRaw(RawSub sub) {
        // :: error: (dereference.of.nullable)
        app(sub::id, "a").toString();
        // :: error: (dereference.of.nullable)
        app(x -> sub.id(x), "a").toString();
        // :: error: (dereference.of.nullable)
        sub.id("a").toString();
        // :: error: (methodref.return.invalid)
        Function<String, Object> f = sub::id;
    }

    <V extends Box, W extends Box & Marker, X extends RawSub> void typeVariables(
            V tv, W inter, X tvsub) {
        // javac 8 rejects tv::id, a method reference whose receiver is a type variable with a raw
        // bound that declares the method.
        // :: error: (dereference.of.nullable)
        app(x -> tv.id(x), "a").toString();
        // :: error: (dereference.of.nullable)
        app(inter::id, "a").toString();
        // :: error: (dereference.of.nullable)
        app(x -> inter.id(x), "a").toString();
        // :: error: (dereference.of.nullable)
        app(tvsub::id, "a").toString();
        // :: error: (dereference.of.nullable)
        app(x -> tvsub.id(x), "a").toString();
    }

    void innerOfRaw(Box.Inner in, Box<String>.Inner pin) {
        // :: error: (dereference.of.nullable)
        app(in::iid, "a").toString();
        // :: error: (dereference.of.nullable)
        app(x -> in.iid(x), "a").toString();
        // :: error: (dereference.of.nullable)
        in.iid("a").toString();
        app(pin::iid, "a").toString();
        app(x -> pin.iid(x), "a").toString();
        pin.iid("a").toString();
    }

    void parameterized(Box<String> par, ParSub psub) {
        app(par::id, "a").toString();
        app(x -> par.id(x), "a").toString();
        par.id("a").toString();
        app(psub::id, "a").toString();
        Function<String, Object> f = par::id;
    }

    void staticMethod() {
        app(Box::sid, "a").toString();
        app(Box::<String>sid, "a").toString();
    }

    void unbound(Box raw, RawSub sub, Box<String> par, Box.Inner in, Box<String>.Inner pin) {
        // :: error: (dereference.of.nullable)
        app2(Box::id, raw, "a").toString();
        // :: error: (dereference.of.nullable)
        app2((b, x) -> b.id(x), raw, "a").toString();
        // :: error: (dereference.of.nullable)
        app2(RawSub::id, sub, "a").toString();
        // :: error: (dereference.of.nullable)
        app2(Box.Inner::iid, in, "a").toString();
        app2(Box::id, par, "a").toString();
        app2(Box<String>::id, par, "a").toString();
        app2(Box.Inner::iid, pin, "a").toString();
    }
}
