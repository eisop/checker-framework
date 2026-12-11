// A member of a raw type is erased (JLS 4.8), also if it is the compile-time declaration of a
// bound method reference. A lambda, a method reference, and an invocation agree.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.function.Function;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2816Tainting {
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
            Box raw, RawSub sub, V tv, Box.Inner in, Box<String> par, @Untainted String s) {
        Object o1 = app(raw::id, s);
        Object o2 = app(sub::id, s);
        Object o3 = app(x -> raw.id(x), s);
        Object o4 = app(x -> tv.id(x), s);
        Object o5 = app(in::iid, s);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted Object u1 = app(raw::id, s);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted Object u2 = app(sub::id, s);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted Object u3 = app(x -> raw.id(x), s);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted Object u4 = app(x -> tv.id(x), s);
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        @Untainted Object u5 = app(in::iid, s);
        @Untainted Object u6 = app(par::id, s);
    }
}
