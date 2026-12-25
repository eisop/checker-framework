// @below-java21-jdk-skip-test

// A pattern variable whose pattern matches every value of its record component has the qualifier
// of the component, unless a qualifier is written on the pattern.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.Unsigned;

public class RecordPatternVariables {
    record Pair<A, B>(A a, B b) {}

    record Ints(@Unsigned Integer unsigned, Integer signed) {}

    static void signed(@Signed Object x) {}

    static void unsigned(@Unsigned Object x) {}

    static void captured(Object o) {
        if (o instanceof Pair<?, ?>(var a, var b)) {
            // :: error: (argument.type.incompatible)
            signed(a);
        }
        if (o instanceof Pair<?, ?>(Object a, Object b)) {
            // :: error: (argument.type.incompatible)
            signed(b);
        }
        if (o instanceof Pair<?, ?> p) {
            Object a = p.a();
            // :: error: (argument.type.incompatible)
            signed(a);
        }
    }

    static void explicitType(Ints i, Integer other) {
        if (i instanceof Ints(Integer unsigned, Integer signed)) {
            unsigned(unsigned);
            // :: error: (argument.type.incompatible)
            signed(unsigned);
            signed(signed);
            // :: error: (argument.type.incompatible)
            unsigned(signed);
            // The type of the variable is that of the component.
            // :: error: (assignment.type.incompatible)
            unsigned = other;
            signed = other;
        }
    }

    static void varType(Ints i) {
        if (i instanceof Ints(var unsigned, var signed)) {
            unsigned(unsigned);
            // :: error: (argument.type.incompatible)
            signed(unsigned);
            signed(signed);
            // :: error: (argument.type.incompatible)
            unsigned(signed);
        }
    }

    static String inSwitch(Object o) {
        return switch (o) {
            case Ints(Integer unsigned, var signed) -> {
                // :: error: (argument.type.incompatible)
                signed(unsigned);
                signed(signed);
                yield "ints";
            }
            case Pair<?, ?>(Object a, var b) -> {
                // :: error: (argument.type.incompatible)
                signed(a);
                // :: error: (argument.type.incompatible)
                signed(b);
                yield "pair";
            }
            default -> "";
        };
    }

    // A written qualifier is the type of the variable and is checked against the component.
    static void written(Ints i) {
        // :: error: (assignment.type.incompatible)
        if (i instanceof Ints(@Signed Integer unsigned, @Signed Integer signed)) {
            signed(unsigned);
        }
        // :: error: (assignment.type.incompatible)
        if (i instanceof Ints(@Unsigned Integer unsigned, @Unsigned Integer signed)) {
            unsigned(signed);
        }
    }
}
