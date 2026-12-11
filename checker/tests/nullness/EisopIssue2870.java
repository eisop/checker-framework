// @above-java25-jdk-skip-test javac 26 and later reject this code.

// The least upper bound of a conditional expression whose operands javac considers members of a raw
// type, but whose type arguments the Checker Framework knows, crashed. Now the errors are the same
// as without the conditional expression.

import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2870 {
    static class Outer<V> {
        class One implements Supplier<V> {
            public V get() {
                throw new Error();
            }

            One self() {
                return this;
            }
        }
    }

    static <M extends Integer> void take(Supplier<M> s) {}

    <U extends Outer<Number>> void conditional(U u, boolean c) {
        // :: error: (type.arguments.not.inferred)
        take(c ? u.new One() : u.new One().self());
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = c ? u.new One() : u.new One().self();
    }

    <U extends Outer<Number>> void noConditional(U u) {
        // :: error: (type.arguments.not.inferred)
        take(u.new One());
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = u.new One();
    }
}
