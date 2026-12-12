// @above-java25-jdk-skip-test javac 26 and later reject this code.

// The least upper bound of a conditional expression whose operands javac considers members of a raw
// type, but whose type arguments the Checker Framework knows, crashed. Now the errors are the same
// as without the conditional expression.

import java.util.ArrayList;
import java.util.List;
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

        class Two extends ArrayList<V> {
            Two self() {
                return this;
            }
        }
    }

    interface I {}

    interface J {}

    static void takeList(List<Integer> l) {}

    static void takeStrings(List<String> l) {}

    static <M extends Integer> void take(Supplier<M> s) {}

    <U extends Outer<Number>> void conditional(U u, boolean c) {
        // :: error: (type.arguments.not.inferred)
        take(c ? u.new One() : u.new One().self());
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = c ? u.new One() : u.new One().self();
    }

    // The type argument of the lub is a wildcard.
    <U extends Outer<Number>> void wildcardLub(U u, boolean c) {
        // :: error: (assignment.type.incompatible)
        Supplier<? extends Integer> s = c ? u.new One() : u.new One().self();
        Supplier<? super Integer> t = c ? u.new One() : u.new One().self();
    }

    // The known type argument is a type variable.
    <W extends Number, U extends Outer<W>> void typeVariableArgument(U u, boolean c) {
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = c ? u.new One() : u.new One().self();
    }

    // The known type argument is a wildcard.
    <U extends Outer<? extends Number>> void wildcardArgument(U u, boolean c) {
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = c ? u.new One() : u.new One().self();
    }

    // The known type argument is an array.
    <U extends Outer<Number[]>> void arrayArgument(U u, boolean c) {
        // :: error: (assignment.type.incompatible)
        Supplier<Integer[]> s = c ? u.new One() : u.new One().self();
    }

    // The type arguments differ only in a nested type argument.
    <U extends Outer<List<Number>>> void nestedArgument(U u, boolean c) {
        Supplier<List<Integer>> s = c ? u.new One() : u.new One().self();
    }

    // The lub is used as the argument and the returned expression, and its type argument is
    // invariant.
    <U extends Outer<Number>> void invariant(U u, boolean c) {
        takeList(c ? u.new Two() : u.new Two().self());
        takeList(u.new Two());
    }

    <U extends Outer<Number>> List<Integer> invariantReturn(U u, boolean c) {
        return c ? u.new Two() : u.new Two().self();
    }

    <U extends Outer<CharSequence>> void string(U u, boolean c) {
        takeStrings(c ? u.new Two() : u.new Two().self());
        takeStrings(u.new Two());
    }

    // Ordinary code without raw types: a type variable is a subtype of each of its bounds.
    <T extends I & J> void intersectionBound(List<T> a, List<J> b, boolean c) {
        (c ? a : b).get(0).toString();
    }

    <T extends I & J> void intersectionBoundArray(List<T[]> a, List<J[]> b, boolean c) {
        J[] ja = (c ? a : b).get(0);
    }

    <U extends Outer<Number>> void noConditional(U u) {
        // :: error: (type.arguments.not.inferred)
        take(u.new One());
        // :: error: (assignment.type.incompatible)
        Supplier<Integer> s = u.new One();
    }
}
