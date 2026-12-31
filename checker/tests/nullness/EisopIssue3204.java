// Test case for https://github.com/eisop/checker-framework/issues/3204 :
// if a later operand can change the value of an earlier one, then a fact about the earlier operand
// is
// not a fact about its expression.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue3204 {
    @Nullable Object field;
    @Nullable EisopIssue3204 next;

    @SideEffectFree
    void call(@Nullable Object o) {}

    static Object nonNull(@Nullable Object o) {
        return "";
    }

    static void requireNonNull(Object o, @Nullable Object other) {}

    @Nullable Object unlink() {
        next = null;
        return null;
    }

    @SideEffectFree
    @Nullable Object noSideEffects() {
        return null;
    }

    // The receiver and the arguments of a call are non-null.

    static void receiver(EisopIssue3204 a, @Nullable EisopIssue3204 b) {
        @Nullable EisopIssue3204 r = a;
        r.call(r = b);
        // :: error: (dereference.of.nullable)
        r.toString();
    }

    static void receiverUnchanged(EisopIssue3204 a, @Nullable EisopIssue3204 b) {
        @Nullable EisopIssue3204 r = a;
        r.call(b = r);
        r.toString();
    }

    static void receiverField(EisopIssue3204 a) {
        if (a.next != null) {
            a.next.call(a.noSideEffects());
            a.next.toString();
            a.next.call(a.unlink());
            // :: error: (dereference.of.nullable)
            a.next.toString();
        }
    }

    static void argument(Object a, @Nullable Object b) {
        @Nullable Object o = a;
        requireNonNull(o, o = b);
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    // The type of the argument is that of the passed value.
    void passedValue() {
        field = "";
        requireNonNull(field, unlink());
    }

    // The left-hand side of an assignment is evaluated before the right-hand side.

    static void assignedField(EisopIssue3204 a, EisopIssue3204 b) {
        a.field = nonNull(b);
        a.field.toString();
        a.field = nonNull(a = b);
        // :: error: (dereference.of.nullable)
        a.field.toString();
    }

    static void assignedArrayElement(@Nullable Object[] array, int i) {
        array[i] = nonNull(null);
        array[i].toString();
        array[i] = nonNull(i = 1);
        // :: error: (dereference.of.nullable)
        array[i].toString();
    }

    static void compoundAssignment(@Nullable String[] array, int i) {
        array[i] += nonNull(null);
        array[i].toString();
        array[i] += nonNull(i++);
        // :: error: (dereference.of.nullable)
        array[i].toString();
    }
}
