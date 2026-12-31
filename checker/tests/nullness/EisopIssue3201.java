// A postcondition about an argument does not hold for the expression of the argument if the
// evaluation of a later argument changes its value.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3201 {
    static Integer number = 0;
    static String name = "";

    static String changeName() {
        name = "b";
        return "v";
    }

    @Pure
    static String getName() {
        return name;
    }

    // Keys of maps.

    // The keys are of type Integer, because a key that is boxed for the call is never a known key.
    static void increment(Map<Integer, Integer> m, Integer i, Integer stable) {
        m.put(i, i++);
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
        m.put(i, ++i);
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
        m.putIfAbsent(i, i--);
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
        m.put(number, number++);
        // :: error: (dereference.of.nullable)
        m.get(number).toString();
        m.put(stable, i++);
        m.get(stable).toString();
        m.put(++i, 1);
        m.put(i, stable + 1);
        m.get(i).toString();
    }

    static void assignment(Map<String, String> m, String k, String[] a, boolean b) {
        m.put(k, k = "b");
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        m.put(k, k += "b");
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        m.put(k, b ? "x" : String.valueOf(k = "c"));
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        m.put(a[0], a[0] = "b");
        // :: error: (dereference.of.nullable)
        m.get(a[0]).toString();
        m.put(name, name = "b");
        // :: error: (dereference.of.nullable)
        m.get(name).toString();
    }

    static void call(Map<String, String> m, String k) {
        m.put(name, changeName());
        // :: error: (dereference.of.nullable)
        m.get(name).toString();
        m.put(getName(), changeName());
        // :: error: (dereference.of.nullable)
        m.get(getName()).toString();
        // A call cannot change a local variable.
        m.put(k, changeName());
        m.get(k).toString();
        m.put(name, k.trim());
        m.get(name).toString();
    }

    static void lambda(Map<String, Runnable> m) {
        // The body of the lambda is not evaluated.
        m.put(name, () -> name = "b");
        m.get(name).run();
    }

    static void receiver(Map<String, String> m, Map<String, String> other, String k) {
        m.put(k, (m = other).toString());
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
    }

    // Other postconditions.

    @Nullable String[] array = new @Nullable String[3];
    @Nullable Object field;

    EisopIssue3201() {}

    @EnsuresNonNull("#1")
    EisopIssue3201(@Nullable Object o, @Nullable Object p) {
        if (o == null) {
            throw new Error();
        }
    }

    @Pure
    @Nullable String get(int i) {
        return array[i];
    }

    @EnsuresNonNull("get(#1)")
    void ensureElement(int i, int other) {
        array[i] = "";
        if (get(i) == null) {
            throw new Error();
        }
    }

    @EnsuresNonNullIf(expression = "get(#1)", result = true)
    boolean hasElement(int i, int other) {
        return get(i) != null;
    }

    @EnsuresNonNull("#1")
    static void ensureNonNull(@Nullable Object o, @Nullable Object p) {
        if (o == null) {
            throw new Error();
        }
    }

    @EnsuresNonNull("this.field")
    void ensureField(@Nullable Object p) {
        field = "";
    }

    void element(int i, int j) {
        ensureElement(i, i++);
        // :: error: (dereference.of.nullable)
        get(i).toString();
        if (hasElement(j, j++)) {
            // :: error: (dereference.of.nullable)
            get(j).toString();
        }
        if (hasElement(j, j + 1)) {
            get(j).toString();
        }
    }

    static void nonNull(@Nullable Object o, @Nullable Object p, @Nullable Object q) {
        ensureNonNull(o, o = q);
        // :: error: (dereference.of.nullable)
        o.toString();
        ensureNonNull(p, q = null);
        p.toString();
    }

    static @Nullable Object staticField;
    int count;

    void unrelated(int[] ints, @Nullable Object[] objects) {
        ensureNonNull(staticField, count = 5);
        staticField.toString();
        ensureNonNull(field, count++);
        field.toString();
        ensureNonNull(field, ints[0] = 1);
        field.toString();
        ensureNonNull(objects[0], count++);
        objects[0].toString();
    }

    static void alias(
            @Nullable Object[] a, @Nullable Object[] b, EisopIssue3201 c, EisopIssue3201 d) {
        ensureNonNull(a[0], b[0] = null);
        // :: error: (dereference.of.nullable)
        a[0].toString();
        ensureNonNull(c.field, d.field = null);
        // :: error: (dereference.of.nullable)
        c.field.toString();
        ensureNonNull(c.get(0), b[0] = null);
        // :: error: (dereference.of.nullable)
        c.get(0).toString();
    }

    static void constructor(@Nullable Object o, @Nullable Object p) {
        new EisopIssue3201(p, null);
        p.toString();
        new EisopIssue3201(o, o = null);
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    static void receiverField(EisopIssue3201 a, EisopIssue3201 b) {
        a.ensureField(null);
        a.field.toString();
        a.ensureField(a = b);
        // :: error: (dereference.of.nullable)
        a.field.toString();
    }

    final Map<String, String> map = new HashMap<>();

    @EnsuresKeyFor(value = "#1", map = "map")
    void add(String k, int i, int j) {
        map.put(k, "");
    }

    void otherArgument(String k, String l, String other, int e) {
        // `e` occurs in the contract annotation, but not as an expression.
        add(k, e, e++);
        map.get(k).toString();
        add(l, e, (l = other).length());
        // :: error: (dereference.of.nullable)
        map.get(l).toString();
    }

    public static void main(String[] args) {
        increment(new HashMap<>(), 0, 0);
    }
}
