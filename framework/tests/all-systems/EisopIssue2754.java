// A diamond creation of an inner class with an explicit enclosing instance, as an argument of a
// generic method.

import java.util.List;
import java.util.function.Supplier;

public class EisopIssue2754 {
    class Inner<T> {
        Inner() {}

        Inner(T t) {}
    }

    class Gen<T> {
        class Deep<U> {}
    }

    static <K> K just(K k) {
        return k;
    }

    static <K> List<K> list(K k) {
        throw new Error();
    }

    Inner<String> explicitThis() {
        return just(this.new Inner<>());
    }

    Inner<String> otherInstance(EisopIssue2754 o) {
        return just(o.new Inner<>());
    }

    Inner<String> implicitThis() {
        return just(new Inner<>());
    }

    Inner<String> constructorArgument() {
        return just(this.new Inner<>("x"));
    }

    List<Inner<String>> nested() {
        return list(this.new Inner<>());
    }

    Gen<String>.Deep<Integer> genericEnclosingInstance(Gen<String> g) {
        return just(g.new Deep<>());
    }

    Supplier<Inner<String>> lambda() {
        return () -> just(this.new Inner<>());
    }

    Object anonymous() {
        return just(this.new Inner<String>() {});
    }
}
