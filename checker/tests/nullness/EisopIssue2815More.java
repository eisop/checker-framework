// More cases of EisopIssue2815.java: constructors with varargs and generic parameters, a generic
// middle class, a receiver whose type variable is bounded by an inner class, and code that javac
// accepts only with an unchecked conversion, because it types the creation as a member of a raw
// type, but that is not well-typed under the type arguments of the bound.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2815More {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            class Deeper implements Supplier<V> {
                Deeper(int i, V... vs) {}

                Deeper(List<V> l) {}

                <M extends @Nullable Object> Deeper(M m, V v) {}

                public V get() {
                    return f;
                }

                Deeper self() {
                    return this;
                }

                <M extends V> M pick(M m) {
                    return m;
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
}
