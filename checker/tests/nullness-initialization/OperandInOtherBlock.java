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
}
