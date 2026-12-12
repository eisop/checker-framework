// A member class named through a simple-name qualifier, as Inner.Deep<Integer>, or by its simple
// name in a subclass, as Inner, has the enclosing type that javac computes, not the raw Outer, with
// the annotations of the type arguments of the superclass.

import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2746 {
    static class Outer<V> {
        V field;

        Outer(V v) {
            field = v;
        }

        class Inner {
            V iv = field;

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

    static class CleanSub extends Outer<@Untainted String> {
        CleanSub(@Untainted String value) {
            super(value);
        }

        void use(Inner.Deep<Integer> d, Inner i) {
            @Untainted String clean = d.dv;
            @Untainted String inner = i.iv;
            Inner.Deep<Integer> local = d;
            @Untainted String fromLocal = local.dv;
        }
    }
}
