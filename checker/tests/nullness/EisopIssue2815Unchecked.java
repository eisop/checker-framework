// Code that javac accepts only with an unchecked conversion, because it types u.new One() and
// u.new Inner().new Deeper() as members of a raw type and erases their members, but that is not
// well-typed under the type arguments of the bound of U. Such code gets an ordinary error.
// From JDK 26 on, javac rejects this code. EisopIssue2815UncheckedVar.java has the cases that need
// `var`.
// @above-java25-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2815Unchecked {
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

    static <T extends @Nullable Object> void consume(Supplier<T> s) {}

    static <T extends @Nullable Object> T id(T t) {
        return t;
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

    // The invocation in the lambda takes part in the inference of consume.
    <U extends Outer<Number>> void lambdas(U u, Object o) {
        // :: error: (type.arguments.not.inferred)
        consume(() -> u.new Inner().new Deeper(1).pick(o));
        consume(() -> u.new Inner().new Deeper(1).pick(1));
        // :: error: (type.arguments.not.inferred)
        consume(() -> u.new One().pick(o));
        consume(() -> u.new One().pick(1));
    }
}
