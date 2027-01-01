// Test case for https://github.com/eisop/checker-framework/issues/3261 :
// on JDK 11 and later, the constructor of an anonymous class with an enclosing expression has the
// enclosing instance as an additional first parameter, which a contract does not count.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue3261 {
    static class Box {
        @Nullable Object f;
    }

    class VariableArity {
        @EnsuresNonNull("#1")
        VariableArity(@Nullable Object o, int... rest) {
            if (o == null) {
                throw new Error();
            }
        }
    }

    class TwoBeforeVariableArity {
        @EnsuresNonNull("#1")
        TwoBeforeVariableArity(@Nullable Object o, int i, int... rest) {
            if (o == null) {
                throw new Error();
            }
        }
    }

    class FieldOfParameter {
        @EnsuresNonNull("#1.f")
        FieldOfParameter(Box b, @Nullable Object other) {
            if (b.f == null) {
                throw new Error();
            }
        }
    }

    static class NoEnclosingInstance {
        @EnsuresNonNull("#2")
        NoEnclosingInstance(@Nullable Object other, @Nullable Object o) {
            if (o == null) {
                throw new Error();
            }
        }
    }

    static void noVariableArguments(EisopIssue3261 outer, @Nullable Object o) {
        outer.new VariableArity(o) {};
        o.toString();
    }

    static void variableArguments(EisopIssue3261 outer, @Nullable Object o) {
        outer.new VariableArity(o, 1, 2) {};
        o.toString();
    }

    static void existingArray(EisopIssue3261 outer, @Nullable Object o, int[] array) {
        outer.new VariableArity(o, array) {};
        o.toString();
    }

    static void twoParameters(EisopIssue3261 outer, @Nullable Object o) {
        outer.new TwoBeforeVariableArity(o, 0) {};
        o.toString();
    }

    static void fieldOfParameter(EisopIssue3261 outer, Box b, Box other) {
        outer.new FieldOfParameter(b, null) {};
        b.f.toString();
        // :: error: (dereference.of.nullable)
        other.f.toString();
    }

    static void changedArgument(EisopIssue3261 outer, Box b, Box other) {
        outer.new FieldOfParameter(b, b = other) {};
        // :: error: (dereference.of.nullable)
        b.f.toString();
    }

    static void noEnclosingInstance(@Nullable Object o1, @Nullable Object o2) {
        new NoEnclosingInstance(o1, o2) {};
        o2.toString();
        // :: error: (dereference.of.nullable)
        o1.toString();
    }

    // Each argument is converted to the type of its own parameter.

    class Primitive {
        Primitive(long l, Object o) {}
    }

    static void unboxing(EisopIssue3261 outer, Integer i, @Nullable Integer nullable) {
        outer.new Primitive(i, "") {};
        // :: error: (unboxing.of.nullable)
        outer.new Primitive(nullable, "") {};
    }
}
