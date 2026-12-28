// @below-java10-jdk-skip-test

// An expression in an annotation, whether written or inferred, can call a private method that has
// overloads.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

class EisopIssue3203 {
    private Map<Long, String> get(Integer i, String s) {
        return new HashMap<>();
    }

    private Map<Long, String> get(Boolean b, String s) {
        return new HashMap<>();
    }

    void inferred(Integer i, Boolean b, List<Integer> l, String s) {
        for (var e : get(i, s).entrySet()) {
            e.getValue().toString();
        }
        for (var e : get(b, s).entrySet()) {
            e.getValue().toString();
        }
        for (Integer j : l) {
            for (var e : get(j, s).entrySet()) {
                e.getValue().toString();
            }
        }
        var entries = get(i, s).entrySet();
        var keys = this.get(b, s).keySet();
    }

    private final Map<Integer, String> map1 = new HashMap<>();
    private final Map<Integer, String> map2 = new HashMap<>();

    @Pure
    private Map<Integer, String> map(Integer i) {
        return i > 0 ? map1 : map2;
    }

    @Pure
    private Map<Integer, String> map(Boolean b) {
        return b ? map1 : map2;
    }

    void written(Integer i, Boolean b, @KeyFor("map(#1)") Integer k, @KeyFor("map(#2)") Integer l) {
        map(i).get(k).toString();
        map(b).get(l).toString();
        // :: error: (dereference.of.nullable)
        map(i).get(l).toString();
        // :: error: (dereference.of.nullable)
        map(b).get(k).toString();
    }

    static class Nested {
        @Pure
        private @Nullable Object find(Integer i) {
            return null;
        }

        @Pure
        private @Nullable Object find(Boolean b) {
            return null;
        }

        // Overloads that differ in their accessibility.
        @Pure
        private @Nullable Object find(String s) {
            return null;
        }

        @Pure
        public @Nullable Object find(Object o) {
            return null;
        }

        @EnsuresNonNull("find(#1)")
        void ensure(Integer i) {
            if (find(i) == null) {
                throw new Error();
            }
        }

        @EnsuresNonNullIf(expression = "find(#1)", result = true)
        boolean has(String s) {
            return find(s) != null;
        }

        void use(Integer i, Boolean b, String s, Object o) {
            ensure(i);
            find(i).toString();
            if (has(s)) {
                find(s).toString();
                // :: error: (dereference.of.nullable)
                find(o).toString();
            }
            // :: error: (dereference.of.nullable)
            find(b).toString();
        }
    }

    void outer(Nested n, Integer i, String s) {
        n.ensure(i);
        n.find(i).toString();
        if (n.has(s)) {
            n.find(s).toString();
        }
    }

    // A private method of a superclass that is not enclosed by the same class is not accessible.
    static class Sub extends EisopIssue3203Super {
        @EnsuresNonNull("lookup(#1)")
        void ensure(String s) {
            if (lookup(s) == null) {
                throw new Error();
            }
        }

        void use(String s) {
            ensure(s);
            lookup(s).toString();
        }
    }
}

class EisopIssue3203Super {
    @Pure
    private @Nullable Object lookup(String s) {
        return null;
    }

    @Pure
    @Nullable Object lookup(Object o) {
        return null;
    }
}
