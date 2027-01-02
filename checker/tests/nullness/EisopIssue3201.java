// A postcondition about an argument does not hold for the expression of the argument if the
// evaluation of a later argument changes its value.
// See EisopIssue3201ImplicitCalls for later arguments that call a method implicitly.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.Map;

public class EisopIssue3201 {
    @Nullable Object field;
    static @Nullable Object staticField;
    int count;

    @EnsuresNonNull("#1")
    static void ensure(@Nullable Object o, @Nullable Object... others) {
        if (o == null) {
            throw new Error();
        }
    }

    static int clear() {
        staticField = null;
        return 0;
    }

    void localVariable(@Nullable Object o, @Nullable Object p, boolean b) {
        ensure(o, b ? "" : String.valueOf(o = p));
        // :: error: (dereference.of.nullable)
        o.toString();
        // Any of several variable-arity arguments.
        ensure(o, 1, o = p, 2);
        // :: error: (dereference.of.nullable)
        o.toString();
        ensure(o, p = null, clear(), count++);
        o.toString();
    }

    void operators(Map<String, String> m, String s, Map<Integer, String> n, Integer i) {
        m.put(s, s += "b");
        // :: error: (dereference.of.nullable)
        m.get(s).toString();
        m.putIfAbsent(s, s = "b");
        // :: error: (dereference.of.nullable)
        m.get(s).toString();
        n.put(i, "" + i++);
        // :: error: (dereference.of.nullable)
        n.get(i).toString();
        // An earlier argument, and an argument that is only read, do not matter.
        n.put(++i, "");
        n.put(i, "" + (i + 1));
        n.get(i).toString();
    }

    void heap(@Nullable Object[] a, @Nullable Object[] alias, EisopIssue3201 other) {
        ensure(field, other.field = null);
        // :: error: (dereference.of.nullable)
        field.toString();
        ensure(a[0], alias[0] = null);
        // :: error: (dereference.of.nullable)
        a[0].toString();
        ensure(getField(), other.field = null);
        // :: error: (dereference.of.nullable)
        getField().toString();
        ensure(staticField, clear());
        // :: error: (dereference.of.nullable)
        staticField.toString();
        // A side-effect-free method.
        ensure(staticField, String.valueOf(1));
        staticField.toString();
        // Unrelated assignments, and code that is not evaluated before the call.
        ensure(field, count = 5, a[0] = null, (Runnable) () -> field = null);
        field.toString();
    }

    @Pure
    @Nullable Object getField() {
        return field;
    }

    // The receiver.

    @EnsuresNonNull("field")
    void ensureField(@Nullable Object p) {
        field = "";
    }

    static void receiver(EisopIssue3201 a, EisopIssue3201 b) {
        a.ensureField(a = b);
        // :: error: (dereference.of.nullable)
        a.field.toString();
        a.ensureField(b = a);
        a.field.toString();
    }

    // A postcondition about a field or an array element of an argument.

    @EnsuresNonNull("#1.field")
    static void ensureFieldOf(EisopIssue3201 e, @Nullable Object other) {
        e.field = "";
    }

    static void fieldOfArgument(EisopIssue3201 a, EisopIssue3201 b) {
        ensureFieldOf(a, a = b);
        // :: error: (dereference.of.nullable)
        a.field.toString();
        ensureFieldOf(a, b = a);
        a.field.toString();
    }

    @EnsuresNonNull("#1[#2]")
    static void ensureElement(@Nullable Object[] a, int i, int other) {
        a[i] = "";
    }

    static void elementOfArgument(@Nullable Object[] a, int i, int j) {
        ensureElement(a, i, i = 3);
        // :: error: (dereference.of.nullable)
        a[i].toString();
        ensureElement(a, i, j = 3);
        a[i].toString();
    }

    // A conditional postcondition about an argument.

    @EnsuresNonNullIf(expression = "#1", result = true)
    static boolean isNonNull(@Nullable Object o, @Nullable Object other) {
        return o != null;
    }

    static void conditionalArgument(@Nullable Object o, @Nullable Object p) {
        if (isNonNull(o, p = o)) {
            o.toString();
        }
        if (isNonNull(o, o = p)) {
            // :: error: (dereference.of.nullable)
            o.toString();
        }
    }

    // A conditional postcondition, for which the argument is part of the expression.

    @Pure
    @Nullable Object get(int i) {
        return null;
    }

    @EnsuresNonNullIf(expression = "get(#1)", result = true)
    boolean has(int i, int other) {
        return get(i) != null;
    }

    void conditional(int i, int j) {
        if (has(i, i++)) {
            // :: error: (dereference.of.nullable)
            get(i).toString();
        }
        if (has(i, j++)) {
            get(i).toString();
        }
    }

    // The annotation of the postcondition mentions the first argument, its expression the second.

    @EnsuresKeyFor(value = "#2", map = "#1")
    static void add(Map<String, String> m, String k, @Nullable Object other) {
        m.put(k, "");
    }

    static void annotation(Map<String, String> m, Map<String, String> n, String k) {
        add(m, k, m = n);
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        add(m, k, n = m);
        m.get(k).toString();
    }

    // A constructor.

    EisopIssue3201() {}

    @EnsuresNonNull("#1")
    EisopIssue3201(@Nullable Object o, @Nullable Object p) {
        if (o == null) {
            throw new Error();
        }
    }

    class Inner {
        @EnsuresNonNull("#1")
        Inner(@Nullable Object o, @Nullable Object p) {
            if (o == null) {
                throw new Error();
            }
        }
    }

    static void anonymousClass(EisopIssue3201 outer, @Nullable Object o, @Nullable Object p) {
        outer.new Inner(o, o = p) {};
        // :: error: (dereference.of.nullable)
        o.toString();
        outer.new Inner(o, p = null) {};
        o.toString();
    }

    static void constructor(@Nullable Object o, @Nullable Object p) {
        new EisopIssue3201(o, o = p);
        // :: error: (dereference.of.nullable)
        o.toString();
        new EisopIssue3201(o, p = null);
        o.toString();
    }
}
