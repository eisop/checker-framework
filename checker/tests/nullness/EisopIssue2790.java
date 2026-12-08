// Members of raw types are erased (JLS 4.8) also for a receiver of an intersection type with a raw
// bound, for a qualified superclass constructor invocation of a member type of a raw type, and for
// an enclosing instance of a type variable type with a raw bound.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2790 {
    static class Box<T> {
        T f;

        Box(T f) {
            this.f = f;
        }

        T pick(T a) {
            return a;
        }
    }

    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V v) {
            f = v;
        }

        class Inner {
            Inner(List<String> l) {}

            Inner() {}

            V get() {
                return f;
            }
        }

        class GInner<W> {
            GInner(List<String> l) {}
        }
    }

    <U extends Box & Runnable> void intersection(U u) {
        // :: error: (dereference.of.nullable)
        u.pick("").toString();
        // :: error: (dereference.of.nullable)
        u.f.toString();
    }

    <U extends Box<String> & Runnable> void intersectionParameterized(U u) {
        u.pick("").toString();
        u.f.toString();
    }

    static class S2 extends Outer.GInner {
        S2(Outer o, List<@Nullable String> l) {
            o.super(l);
        }
    }

    class S3 extends Outer.Inner {
        S3(Outer o, List<@Nullable String> l) {
            o.super(l);
        }
    }

    class S4 extends Outer<String>.Inner {
        S4(Outer<String> o, List<@Nullable String> l) {
            // :: error: (argument.type.incompatible)
            o.super(l);
        }
    }

    <U extends Outer> void typeVariableEnclosing(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().get().hashCode();
    }

    <U extends Outer<String>> void typeVariableEnclosingParameterized(U u) {
        u.new Inner().get().hashCode();
    }

    static class SubRaw extends Outer {
        SubRaw() {
            super(null);
        }
    }

    <U extends SubRaw> void subclassOfRawEnclosing(U u, List<@Nullable String> l) {
        // :: error: (dereference.of.nullable)
        u.new Inner().get().hashCode();
        u.new Inner(l);
        u.new Inner(l) {};
        // :: error: (dereference.of.nullable)
        u.new Inner() {}.get().hashCode();
    }

    // The constructor of a qualified superclass constructor invocation is that of the superclass,
    // whatever the type of the enclosing instance.
    class M1 extends Outer.Inner {
        M1(Outer<String> o, List<@Nullable String> l) {
            o.super(l);
        }
    }

    class M2 extends Outer<String>.Inner {
        M2(Outer o, List<@Nullable String> l) {
            // :: error: (argument.type.incompatible)
            o.super(l);
        }
    }

    class M3 extends Outer.Inner {
        M3(SubRaw o, List<@Nullable String> l) {
            o.super(l);
        }
    }

    <U extends Outer & Runnable> void intersectionEnclosing(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().get().hashCode();
    }

    <U extends Outer<String> & Runnable> void intersectionEnclosingParameterized(U u) {
        u.new Inner().get().hashCode();
    }

    <V extends Outer, U extends V> void typeVariableBoundEnclosing(U u) {
        // :: error: (dereference.of.nullable)
        u.new Inner().get().hashCode();
    }

    void wildcardEnclosing(List<? extends Outer> l, List<? extends Outer<String>> lp) {
        // :: error: (dereference.of.nullable)
        l.get(0).new Inner().get().hashCode();
        lp.get(0).new Inner().get().hashCode();
    }

    // A type variable is not raw itself, so a method reference with a type variable before :: is
    // not checked like one with a raw type there.
    <U extends Outer.Inner> void typeVariableMethodRef() {
        Function<U, @Nullable Object> f = U::get;
        // :: error: (methodref.return.invalid)
        Function<U, Object> g = U::get;
    }
}
