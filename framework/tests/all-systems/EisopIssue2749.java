// An inner class instance creation whose enclosing instance has a type variable type.
// EisopIssue2749Anonymous.java has the instance creations with a class body.

import java.io.Serializable;

public class EisopIssue2749 {
    static class Outer {
        class Inner {}
    }

    static class GOuter<V> {
        class GInner<W> {
            GInner(W w) {}
        }
    }

    <T extends Outer> Object typeVariable(T t) {
        return t.new Inner();
    }

    <T extends Outer & Serializable> Object intersection(T t) {
        return t.new Inner();
    }

    <U extends Outer, T extends U> Object nested(T t) {
        return t.new Inner();
    }

    <T extends GOuter<String>> Object diamond(T t) {
        return t.new GInner<>("");
    }

    <T extends GOuter<String> & Serializable> Object diamondIntersection(T t) {
        return t.new GInner<>("");
    }

    <T extends GOuter<String>> GOuter<String>.GInner<String> diamondTarget(T t) {
        return t.new GInner<>("");
    }
}
