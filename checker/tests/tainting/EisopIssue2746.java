// A generic member class named through a simple-name qualifier, as Inner.Deep<Integer>, has the
// enclosing type that javac computes, Outer<String>.Inner, not the raw Outer, so V is String.

import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2746 {
    static class Outer<V> {
        V field;

        Outer(V v) {
            field = v;
        }

        class Inner {
            class Deep<W> {
                V dv = field;
            }
        }
    }

    static class Sub extends Outer<String> {
        Sub() {
            super("");
        }

        void simpleName(Inner.Deep<Integer> d) {
            // :: error: (assignment.type.incompatible)
            @Untainted String u = d.dv;
        }
    }
}
