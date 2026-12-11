// Cases of EisopIssue2815Unchecked.java that need the annotated type of a local variable declared
// with `var`, which has the type arguments of the bound of U, while javac's type of the variable is
// a member type of a raw type.
// @below-java10-jdk-skip-test
// @above-java25-jdk-skip-test

import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2815UncheckedVar {
    static class Outer<V> {
        class Inner {
            class Deeper implements Supplier<V> {
                public V get() {
                    throw new Error();
                }

                <M extends V> M pick(M m) {
                    return m;
                }

                Deeper[] array() {
                    throw new Error();
                }
            }
        }
    }

    static <M extends Integer> void take(Supplier<M> s) {}

    static <T> void consume(Supplier<T> s) {}

    <U extends Outer<Number>> void locals(U u, Object o) {
        var d = u.new Inner().new Deeper();
        // :: error: (type.arguments.not.inferred)
        d.pick(o);
        d.pick(1);
        // :: error: (type.arguments.not.inferred)
        take(d);
        var ds = u.new Inner().new Deeper().array();
        // :: error: (type.arguments.not.inferred)
        ds[0].pick(o);
        ds[0].pick(1);
        // :: error: (type.arguments.not.inferred)
        consume(() -> d.pick(o));
        consume(() -> d.pick(1));
    }
}
