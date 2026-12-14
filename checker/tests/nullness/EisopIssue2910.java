import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

// An annotation on a reference to a type variable within its own bound, as @Nullable T in
// T extends Pair<T, @Nullable T>, applies to that reference only, not to the type variable.
class EisopIssue2910 {
    static class Box<B extends @Nullable Object> {
        B b;

        Box(B b) {
            this.b = b;
        }
    }

    static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    interface Sink<S extends @Nullable Object> {
        void put(S s);
    }

    abstract static class Node<N extends Box<@Nullable N>> {
        abstract N get();

        void m(N t, Node<N> same) {
            @NonNull Object o = t;
            // :: error: (dereference.of.nullable)
            t.b.toString();
        }

        void bound(N t) {
            // The bound of the annotated reference has the annotation of the reference.
            @Nullable Box<@Nullable N> b = t.b;
            // :: error: (assignment.type.incompatible)
            @NonNull Box<@Nullable N> c = t.b;
            // :: error: (assignment.type.incompatible)
            @Nullable Box<@NonNull N> d = t.b;
        }
    }

    abstract static class Rec<T extends Pair<T, @Nullable T>> {
        abstract T get();

        void m(T t, Rec<T> same) {
            t.hashCode();
            t.first.hashCode();
            // :: error: (dereference.of.nullable)
            t.second.hashCode();
            t.first.first.hashCode();
            // :: error: (dereference.of.nullable)
            t.first.second.hashCode();
        }
    }

    abstract static class RecFirst<T extends Pair<@Nullable T, T>> {
        abstract T get();

        void m(T t) {
            // :: error: (dereference.of.nullable)
            t.first.hashCode();
            t.second.hashCode();
            t.second.second.hashCode();
        }
    }

    abstract static class Nested<T extends Box<List<@Nullable T>>> {
        abstract T get();

        void m(T t) {
            t.b.hashCode();
            // :: error: (dereference.of.nullable)
            t.b.get(0).hashCode();
        }
    }

    abstract static class InWildcard<T extends Sink<? super @Nullable T>> {
        abstract T get();

        void m(T t) {
            t.hashCode();
            t.put(null);
        }
    }

    abstract static class InExtendsWildcard<T extends Box<? extends @Nullable T>> {
        abstract T get();

        void m(T t) {
            t.hashCode();
            // :: error: (dereference.of.nullable)
            t.b.hashCode();
        }
    }

    abstract static class NonNullUse<T extends @Nullable Box<@NonNull T>> {
        abstract T get();

        void m(T t) {
            // :: error: (dereference.of.nullable)
            t.b.hashCode();
        }

        void n(@NonNull T t) {
            t.b.hashCode();
        }
    }

    <M extends Box<@Nullable M>> void method(M m) {
        m.hashCode();
        // :: error: (dereference.of.nullable)
        m.b.hashCode();
    }

    void captures(Node<?> n, Rec<?> r, RecFirst<?> f, Nested<?> d) {
        n.get().hashCode();
        // :: error: (dereference.of.nullable)
        n.get().b.hashCode();
        r.get().hashCode();
        r.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        r.get().second.hashCode();
        r.get().first.first.hashCode();
        // :: error: (dereference.of.nullable)
        r.get().first.second.hashCode();
        // :: error: (dereference.of.nullable)
        f.get().first.hashCode();
        f.get().second.hashCode();
        d.get().b.hashCode();
        // :: error: (dereference.of.nullable)
        d.get().b.get(0).hashCode();
    }

    void wildcardCaptures(InWildcard<?> w, InExtendsWildcard<?> e) {
        w.get().hashCode();
        w.get().put(null);
        e.get().hashCode();
        // :: error: (dereference.of.nullable)
        e.get().b.hashCode();
    }

    static class NodeImpl extends Box<@Nullable NodeImpl> {
        NodeImpl() {
            super(null);
        }
    }

    static class BadImpl extends Box<BadImpl> {
        BadImpl(BadImpl b) {
            super(b);
        }
    }

    void typeArguments(
            Node<NodeImpl> ok,
            // :: error: (type.argument.type.incompatible)
            Node<BadImpl> bad) {
        ok.get().hashCode();
        // :: error: (dereference.of.nullable)
        ok.get().b.hashCode();
    }

    // A method type parameter, whose bounds are read from its element.
    <M extends Pair<M, @Nullable M>> void method(M m) {
        m.first.hashCode();
        // :: error: (dereference.of.nullable)
        m.second.hashCode();
        m.first.first.hashCode();
        // :: error: (dereference.of.nullable)
        m.first.second.hashCode();
    }

    // An intersection bound: the annotation of the reference does not apply to the type variable.
    abstract static class Inter<T extends Box<@Nullable T> & Runnable> {
        abstract T get();

        void m(T t) {
            t.hashCode();
            t.run();
            // :: error: (dereference.of.nullable)
            t.b.hashCode();
        }
    }

    void inter(Inter<?> i, Inter<? extends Comparable<String>> j) {
        i.get().hashCode();
        j.get().hashCode();
        // :: error: (dereference.of.nullable)
        j.get().b.hashCode();
    }

    abstract static class BothAnnotated<T extends Pair<@Nullable T, @NonNull T>> {
        abstract T get();

        void m(T t, BothAnnotated<?> c) {
            // :: error: (dereference.of.nullable)
            t.first.hashCode();
            t.second.hashCode();
            t.second.second.hashCode();
            // :: error: (dereference.of.nullable)
            t.second.first.hashCode();
            c.get().second.hashCode();
            // :: error: (dereference.of.nullable)
            c.get().first.hashCode();
        }
    }

    abstract static class ArrayOfUse<T extends Box<@Nullable T[]>> {
        void m(T t) {
            t.b.hashCode();
            // :: error: (dereference.of.nullable)
            t.b[0].hashCode();
        }
    }

    // The use of T in the bound of U and the annotated reference in the bound of T.
    abstract static class WithDirectBound<T extends Box<@Nullable T>, U extends @NonNull T> {
        abstract T t();

        abstract U u();

        void m(WithDirectBound<?, ?> c) {
            c.t().hashCode();
            c.u().hashCode();
            // :: error: (dereference.of.nullable)
            c.u().b.hashCode();
            // :: error: (dereference.of.nullable)
            c.t().b.hashCode();
        }
    }
}
