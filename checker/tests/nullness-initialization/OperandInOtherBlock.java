// The value of an operand can change from one pass over a loop to the next while the input of the
// block of the expression that uses it does not, when the operand is in another block. The
// expression must be analyzed again with the new value.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;

public class OperandInOtherBlock {

    static <T extends @Nullable Object> List<T> single2(T t, Object o) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> List<T> single3(T t, Object o, Object p) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> List<T> two(T t, Object o, T u, Object p) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    @Nullable String f;

    Object compute() {
        return "";
    }

    // compute() removes the refinement of f in every pass, so the store before the invocation of
    // single2 is the same in each pass, although the value of its argument f changed.
    void fieldThenCall(boolean b) {
        f = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single2(f, compute()).get(0).toString();
            f = null;
        }
    }

    void fieldThenCallRefined() {
        f = "a";
        single2(f, compute()).get(0).toString();
    }

    // The assignment s = "a" makes the store after the arguments the same in each pass.
    void assignmentInArgument(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single2(s, s = "a").iterator().next().toString();
            s = t;
            t = null;
        }
    }

    // The invocation of id ends a block between the read of s and the invocation of single3.
    void blockBetweenArguments(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single3(s, id("b"), s = "a").get(0).toString();
            s = t;
            t = null;
        }
    }

    // The example from the issue: the store after the arguments is the same in each pass.
    void exactIssue3024(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single2(s, s = "a").get(0).toString();
            s = t;
            t = null;
        }
    }

    // Both reads of s are in other blocks than the invocation of two.
    void severalChangedOperands(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            two(s, id("b"), s, s = "a").get(0).toString();
            s = t;
            t = null;
        }
    }

    @Nullable String g;

    // The assignment to g is in the block of s, and the invocation of single3 in another one.
    // compute() removes the refinement of g.
    void sameBlockIntermediate(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single3(g = s, compute(), s = "a").get(0).toString();
            s = t;
            t = null;
        }
    }

    // The operands of the conditional expression are in other blocks than single2.
    void conditionalOperand(boolean b, boolean c) {
        f = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single2(c ? f : "b", compute()).get(0).toString();
            f = null;
        }
    }

    // Two equal expressions are distinct nodes.
    void equalExpressions(boolean b) {
        f = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            single2(f, compute()).get(0).toString();
            // :: error: (dereference.of.nullable)
            single2(f, compute()).get(0).toString();
            f = null;
        }
    }

    // f is non-null in every pass.
    void refinedInEveryPass(boolean b) {
        while (b) {
            f = "a";
            single2(f, compute()).get(0).toString();
        }
    }
}
