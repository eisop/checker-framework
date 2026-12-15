import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

class EisopIssue2911 {
    static class Pair<A, B> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    abstract static class Second<T, U extends Pair<T, @Untainted T>> {
        abstract U get();
    }

    abstract static class First<T extends @Untainted Object, U extends Pair<@Tainted T, T>> {
        abstract U get();
    }

    void second(Second<?, ?> c, Second<? extends String, ?> d, Second<? super String, ?> e) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object o1 = c.get().first;
        @Untainted Object o2 = c.get().second;
        // :: error: (assignment.type.incompatible)
        @Untainted Object o3 = d.get().first;
        @Untainted Object o4 = d.get().second;
        // :: error: (assignment.type.incompatible)
        @Untainted Object o5 = e.get().first;
        @Untainted Object o6 = e.get().second;
    }

    void first(First<?, ?> c) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object o1 = c.get().first;
        @Untainted Object o2 = c.get().second;
    }

    void noWildcard(
            Second<String, Pair<String, @Untainted String>> c,
            // :: error: (type.argument.type.incompatible)
            Second<String, Pair<String, String>> d) {}

    abstract static class Box<A> {
        abstract A val();
    }

    // An annotated use of an F-bounded type parameter: the annotation applies to that use only,
    // not to the reference to T in its own bound.
    abstract static class FBounded<T extends Box<T>, U extends List<@Untainted T>> {
        abstract U get();
    }

    void fBounded(FBounded<?, ?> c) {
        @Untainted Object ok = c.get().get(0);
        // :: error: (assignment.type.incompatible)
        @Untainted Object o = c.get().get(0).val();
    }

    // An annotated direct bound of a type parameter whose bound is F-bounded: the annotation
    // applies to that use of T only, not to the reference to T in its own bound.
    abstract static class DirectFBounded<T extends Box<T>, U extends @Untainted T> {
        abstract U get();
    }

    void directFBounded(DirectFBounded<?, ?> c) {
        @Untainted Object a = c.get();
        // :: error: (assignment.type.incompatible)
        @Untainted Object b = c.get().val();
    }
}
