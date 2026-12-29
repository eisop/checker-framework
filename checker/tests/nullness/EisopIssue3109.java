// Each evaluation of `m(i)` for a primitive `i` and a parameter of a reference type can box `i` to
// another object. A fact about the object that was passed is not a fact about `i`, and two calls
// can return different values.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

import java.util.IdentityHashMap;
import java.util.Map;

public class EisopIssue3109 {
    static final Map<Object, String> map = new IdentityHashMap<>();

    // The keys of a map.

    static void put(Map<Integer, String> m, int i, Integer boxed) {
        m.put(i, "");
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
        m.put(boxed, "");
        m.get(boxed).toString();
    }

    static void putIfAbsent(Map<Integer, String> m, int i) {
        m.putIfAbsent(i, "");
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
    }

    static void containsKey(Map<Integer, String> m, int i, Integer boxed) {
        if (m.containsKey(i)) {
            // :: error: (dereference.of.nullable)
            m.get(i).toString();
        }
        if (m.containsKey(boxed)) {
            m.get(boxed).toString();
        }
    }

    static void identityMap(IdentityHashMap<Long, String> m, long l) {
        m.put(l, "");
        // :: error: (dereference.of.nullable)
        m.get(l).toString();
    }

    // The value of the key is different after the call.

    static void changedKey(Map<Integer, Integer> m, int i) {
        m.put(i, i++);
        // :: error: (dereference.of.nullable)
        m.get(i).toString();
        m.put(m.size(), 1);
        // :: error: (dereference.of.nullable)
        m.get(m.size()).toString();
    }

    // Calls of a pure method.

    @Pure
    static @Nullable String get(Object o) {
        return map.get(o);
    }

    @Pure
    static @Nullable String getFirst(Object... os) {
        return map.get(os[0]);
    }

    @Pure
    static @Nullable String positive(int i) {
        return i > 0 ? "" : null;
    }

    static void pureMethod(int i, Object o) {
        if (get(i) != null) {
            // :: error: (dereference.of.nullable)
            get(i).toString();
        }
        if (get(o) != null) {
            get(o).toString();
        }
    }

    static void arrays(int i, Object o) {
        if (getFirst(i) != null) {
            // :: error: (dereference.of.nullable)
            getFirst(i).toString();
        }
        if (getFirst(new Object[] {i}) != null) {
            // :: error: (dereference.of.nullable)
            getFirst(new Object[] {i}).toString();
        }
        if (getFirst(o) != null) {
            getFirst(o).toString();
        }
    }

    // Unboxing the same object always leads to the same value.
    static void unboxing(Integer boxed, @Nullable Integer nullable) {
        if (positive(boxed) != null) {
            positive(boxed).toString();
        }
        if (positive(boxed + 1) != null) {
            positive(boxed + 1).toString();
        }
        // :: error: (unboxing.of.nullable)
        if (positive(nullable) != null) {
            positive(nullable).toString();
        }
    }

    // Contracts.

    EisopIssue3109() {}

    @EnsuresNonNull("get(#1)")
    EisopIssue3109(Object o) {
        ensure(o);
    }

    @EnsuresNonNull("get(#1)")
    static void ensure(Object o) {
        map.put(o, "");
        if (get(o) == null) {
            throw new Error();
        }
    }

    @RequiresNonNull("get(#1)")
    static void require(Object o) {
        get(o).toString();
    }

    static void postcondition(int i, Object o) {
        ensure(i);
        // :: error: (dereference.of.nullable)
        get(i).toString();
        new EisopIssue3109(i);
        // :: error: (dereference.of.nullable)
        get(i).toString();
        ensure(o);
        get(o).toString();
    }

    static void precondition(int i, Object o) {
        if (get(i) != null) {
            // :: error: (contracts.precondition.not.satisfied)
            require(i);
        }
        if (get(o) != null) {
            require(o);
        }
    }

    public static void main(String[] args) {
        // Throws a NullPointerException.
        put(new IdentityHashMap<>(), 1000, 1000);
    }
}
