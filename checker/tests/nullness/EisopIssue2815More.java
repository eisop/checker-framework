// More cases of EisopIssue2815.java: constructors with varargs and generic parameters, a generic
// middle class, a receiver whose type variable is bounded by an inner class, and code that javac
// accepts only with an unchecked conversion, because it types the creation as a member of a raw
// type, but that is not well-typed under the type arguments of the bound. Such code gets an
// ordinary error. javac also erases the generic methods and constructors of u.new One() and of
// u.new Inner().new Deeper(); their type arguments are inferred here, also if the invocation is an
// argument of another generic method.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2815More {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class One implements Supplier<V> {
            One() {}

            <M extends V> One(M m) {}

            public V get() {
                return f;
            }

            One self() {
                return this;
            }

            <M extends V> M pick(M m) {
                return m;
            }

            <M extends @Nullable Object> M any(M m) {
                return m;
            }

            <M extends @Nullable Object> List<M> lst(M m) {
                return new ArrayList<>();
            }
        }

        class Inner {
            class Deeper implements Supplier<V> {
                Deeper(int i, V... vs) {}

                Deeper(List<V> l) {}

                <M extends @Nullable Object> Deeper(M m, V v) {}

                <M extends V> Deeper(M m, int i, int j) {}

                public V get() {
                    return f;
                }

                Deeper self() {
                    return this;
                }

                <M extends V> M pick(M m) {
                    return m;
                }

                <M extends @Nullable Object> M any(M m) {
                    return m;
                }

                <M extends @Nullable Object> List<M> lst(M m) {
                    return new ArrayList<>();
                }

                void dset(V v) {}

                class Deepest {
                    void zset(V v) {}
                }
            }
        }
    }

    static class Mid<A extends @Nullable Object, B extends @Nullable Object> extends Outer<B> {
        Mid(B b) {
            super(b);
        }

        class Inner2 extends Inner {}
    }

    static class Box<T> {
        static <M extends Integer> void take(Supplier<M> s) {}
    }

    static class NotGeneric {
        static <M extends Integer> void take(Supplier<M> s) {}
    }

    static <M extends Integer> void take(Supplier<M> s) {}

    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    <U extends Outer<String>> void constructors(U u, List<String> ls, List<@Nullable String> ln) {
        u.new Inner().new Deeper(1, "a", "b").get().hashCode();
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper(1, "a", null);
        u.new Inner().new Deeper(ls).get().hashCode();
        // :: error: (argument.type.incompatible)
        u.new Inner().new Deeper(ln);
        // :: error: (argument.type.incompatible)
        u.new Inner().new <Integer>Deeper(1, (String) null);
    }

    <M extends Mid<@Nullable String, String>> void middle(M m) {
        m.new Inner2().new Deeper(1).get().hashCode();
        // :: error: (argument.type.incompatible)
        m.new Inner2().new Deeper(1).dset(null);
    }

    <I extends Outer<String>.Inner> void innerBound(I i) {
        i.new Deeper(1).get().hashCode();
        // :: error: (argument.type.incompatible)
        i.new Deeper(1).new Deepest().zset(null);
    }

    <U extends Outer<Number>> void unchecked(U u, Object o) {
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s1 = u.new Inner().new Deeper(1);
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s2 = u.new Inner().new Deeper(1).self();
        Supplier<Number> s3 = u.new Inner().new Deeper(1).self();
        // :: error: (type.arguments.not.inferred)
        u.new Inner().new Deeper(1).pick(o);
        u.new Inner().new Deeper(1).pick(1);
    }

    // javac erases the generic methods and constructors, so these invocations are not poly
    // expressions for javac.
    <U extends Outer<Number>> void nested(U u, @Nullable String ns) {
        id(u.new Inner().new Deeper(1).any("x")).hashCode();
        // :: error: (dereference.of.nullable)
        id(u.new Inner().new Deeper(1).any(ns)).hashCode();
        Collections.singletonList(u.new Inner().new Deeper(1).any("x")).get(0).hashCode();
        // :: error: (dereference.of.nullable)
        Collections.singletonList(u.new Inner().new Deeper(1).any(ns)).get(0).hashCode();
        id(u.new Inner().new Deeper(1).pick(1)).hashCode();
        id(id(u.new Inner().new Deeper(1).pick(1))).hashCode();
        id(u.new Inner().new Deeper(1).lst(1)).hashCode();
        u.new Inner().new Deeper(1, 2, 3).get().hashCode();
        Function<Integer, Object> f = u.new Inner().new Deeper(1)::pick;

        id(u.new One().any("x")).hashCode();
        // :: error: (dereference.of.nullable)
        id(u.new One().any(ns)).hashCode();
        Collections.singletonList(u.new One().any("x")).get(0).hashCode();
        id(u.new One().pick(1)).hashCode();
        id(u.new One().lst(1)).hashCode();
        u.new One(1).get().hashCode();
        Function<Integer, Object> g = u.new One()::pick;
    }

    <U extends Outer<Number>> void uncheckedInference(U u, Object o) {
        // :: error: (type.arguments.not.inferred)
        Box.take(u.new Inner().new Deeper(1).self());
        // :: error: (type.arguments.not.inferred)
        NotGeneric.take(u.new Inner().new Deeper(1).self());
        // :: error: (type.arguments.not.inferred)
        take(u.new Inner().new Deeper(1).self());
        // :: error: (type.arguments.not.inferred)
        u.new Inner().new Deeper(o, 2, 3);
        // :: error: (type.arguments.not.inferred)
        Function<Object, Object> f = u.new Inner().new Deeper(1)::pick;
        // :: error: (type.arguments.not.inferred)
        id(u.new Inner().new Deeper(1).pick(o));
        // :: error: (type.arguments.not.inferred)
        Collections.singletonList(u.new Inner().new Deeper(1).pick(o));
        var d = u.new Inner().new Deeper(1);
        // :: error: (type.arguments.not.inferred)
        d.pick(o);
        // :: error: (type.arguments.not.inferred)
        take(d);

        // :: error: (type.arguments.not.inferred)
        Box.take(u.new One().self());
        // :: error: (type.arguments.not.inferred)
        NotGeneric.take(u.new One().self());
        // :: error: (type.arguments.not.inferred)
        take(u.new One().self());
        // :: error: (type.arguments.not.inferred)
        u.new One(o);
        // :: error: (type.arguments.not.inferred)
        Function<Object, Object> g = u.new One()::pick;
        // :: error: (type.arguments.not.inferred)
        u.new One().pick(o);
        // :: error: (type.arguments.not.inferred)
        id(u.new One().pick(o));
        // :: error: (type.arguments.not.inferred)
        Collections.singletonList(u.new One().pick(o));
    }
}
