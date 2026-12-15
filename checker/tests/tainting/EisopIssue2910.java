import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue2910 {
    static class Box<B> {
        B b;

        Box(B b) {
            this.b = b;
        }
    }

    abstract static class Node<N extends Box<@Untainted N>> {
        abstract N get();

        Object self = this;

        void m(N t) {
            // :: error: (assignment.type.incompatible)
            @Untainted Object o = t;
            @Untainted Object p = t.b;
        }
    }

    <M extends @Untainted Box<@Tainted M>> void method(M m) {
        @Untainted Object o = m;
        // :: error: (assignment.type.incompatible)
        @Untainted Object p = m.b;
    }

    void captures(Node<?> n) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object o = n.get();
        @Untainted Object p = n.get().b;
    }
}
