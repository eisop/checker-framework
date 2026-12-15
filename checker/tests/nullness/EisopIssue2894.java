// @above-java25-jdk-skip-test javac 26 and later reject this code.

// The lub of a conditional expression whose operands javac considers members of a raw type, when
// the type argument of the lub is a type variable with an intersection bound, which the known type
// argument cannot be viewed as.

import java.util.function.Supplier;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2894 {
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

    <U extends Outer<String>, X extends Object & Comparable<X>> Supplier<X> declaredArgument(
            U u, boolean c) {
        return c ? u.new One() : u.new One().self();
    }

    <U extends Outer<String>, X extends Comparable<X> & CharSequence>
            Supplier<? extends X> wildcardLub(U u, boolean c) {
        return c ? u.new One() : u.new One().self();
    }

    <W extends Comparable<W>, U extends Outer<W>, X extends Comparable<X> & CharSequence>
            Supplier<X> typeVariableArgument(U u, boolean c) {
        return c ? u.new One() : u.new One().self();
    }

    <W, U extends Outer<W>, X> Supplier<X> unboundedTypeVariables(U u, boolean c) {
        return c ? u.new One() : u.new One().self();
    }
}
