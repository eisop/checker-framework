// An expression in a dependent type annotation in an explicit type argument is standardized at the
// invocation, as "arr" to "this.arr", and reported if it cannot be parsed.

import org.checkerframework.checker.index.qual.IndexFor;

import java.util.List;

public class ExplicitTypeArgumentStandardization {
    int[] arr = new int[10];

    <T> T id(T t) {
        return t;
    }

    void field(List<@IndexFor("arr") Integer> l) {
        List<@IndexFor("arr") Integer> a = this.<List<@IndexFor("arr") Integer>>id(l);
        List<@IndexFor("this.arr") Integer> b = this.<List<@IndexFor("arr") Integer>>id(l);
        List<@IndexFor("arr") Integer> c = this.<List<@IndexFor("this.arr") Integer>>id(l);
    }

    void parameter(int[] p, List<@IndexFor("#1") Integer> l) {
        List<@IndexFor("p") Integer> a = this.<List<@IndexFor("p") Integer>>id(l);
        Runnable r =
                () -> {
                    List<@IndexFor("p") Integer> b = this.<List<@IndexFor("p") Integer>>id(l);
                };
    }

    void unparsable() {
        // :: error: (expression.unparsable.type.invalid)
        this.<List<@IndexFor("nonexistent") Integer>>id(null);
    }
}
