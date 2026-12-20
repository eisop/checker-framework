// A bound method reference to a generic method, with a raw receiver, a receiver whose class
// extends the raw type, and a receiver whose type is a member type of a raw type.

import java.util.function.Function;
import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2816 {
    static class Box<T> {
        <U> U id(U u) {
            return u;
        }

        class Inner {
            <U> U iid(U u) {
                return u;
            }
        }
    }

    static class RawSub extends Box {}

    static <A, R> R app(Function<A, R> f, A a) {
        return f.apply(a);
    }

    <V extends Box> void test(
            Stream<String> ss, Box raw, RawSub sub, V tv, Box.Inner in, Box<String> par) {
        ss.map(raw::id);
        ss.map(sub::id);
        ss.map(x -> tv.id(x));
        ss.map(in::iid);
        ss.map(par::id);
        ss.map(x -> raw.id(x));
        Object o1 = app(raw::id, "a");
        Object o2 = app(sub::id, "a");
        Object o3 = app(x -> tv.id(x), "a");
        Object o4 = app(in::iid, "a");
        Object o5 = app(par::id, "a");
        Object o6 = app(x -> raw.id(x), "a");
    }
}
