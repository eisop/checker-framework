// @above-java25-jdk-skip-test javac 26 and later reject this code.

// The lub of a conditional expression whose operands javac considers members of a raw type has the
// qualifiers of the type arguments that the Checker Framework knows.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2870 {
    static class Outer<V> {
        class Two extends ArrayList<V> {
            Two self() {
                return this;
            }
        }
    }

    static void takeTainted(List<@Tainted Integer> l) {}

    static void takeUntainted(List<@Untainted Integer> l) {}

    <U extends Outer<@Untainted Number>> void untainted(U u, boolean c) {
        // :: error: (argument.type.incompatible)
        takeTainted(c ? u.new Two() : u.new Two().self());
        // :: error: (argument.type.incompatible)
        takeTainted(u.new Two());
        takeUntainted(c ? u.new Two() : u.new Two().self());
        takeUntainted(u.new Two());
    }

    <U extends Outer<@Tainted Number>> void tainted(U u, boolean c) {
        takeTainted(c ? u.new Two() : u.new Two().self());
        takeTainted(u.new Two());
        // :: error: (argument.type.incompatible)
        takeUntainted(c ? u.new Two() : u.new Two().self());
        // :: error: (argument.type.incompatible)
        takeUntainted(u.new Two());
    }
}
