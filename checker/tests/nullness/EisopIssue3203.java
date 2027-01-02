// @below-java10-jdk-skip-test

// An expression in an annotation, whether written or inferred, can call a private method that has
// overloads.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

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

    // The outer class, a class name, another receiver, and variable-arity methods.

    @Pure
    private static @Nullable Object join(String... s) {
        return null;
    }

    @Pure
    public static @Nullable Object join(Object... o) {
        return null;
    }

    @EnsuresNonNull("#1.map(#2).get(#3)")
    static void otherReceiver(EisopIssue3203 other, Integer i, Integer k) {
        if (other.map(i).get(k) == null) {
            throw new Error();
        }
    }

    static void useOtherReceiver(EisopIssue3203 other, Integer i, Boolean b, Integer k) {
        otherReceiver(other, i, k);
        other.map(i).get(k).toString();
        // :: error: (dereference.of.nullable)
        other.map(b).get(k).toString();
    }

    class Inner {
        @EnsuresNonNull("EisopIssue3203.join(#1, #2)")
        void ensureQualified(String s, String t) {
            if (EisopIssue3203.join(s, t) == null) {
                throw new Error();
            }
        }

        @EnsuresNonNull("join(#1, #2)")
        void ensureOuter(String s, String t) {
            if (join(s, t) == null) {
                throw new Error();
            }
        }

        void use(String s, String t, Object o) {
            ensureQualified(s, t);
            join(s, t).toString();
            // :: error: (dereference.of.nullable)
            join(s, o).toString();
            ensureOuter(t, s);
            join(t, s).toString();
        }
    }

    static class Generic<T> {
        @Pure
        private @Nullable T select(T t) {
            return null;
        }

        @Pure
        private <U> @Nullable U select(U u, String s) {
            return null;
        }

        @EnsuresNonNull("select(#1)")
        void ensure(T t) {
            if (select(t) == null) {
                throw new Error();
            }
        }

        @EnsuresNonNull("select(#1, #2)")
        <U> void ensure(U u, String s) {
            if (select(u, s) == null) {
                throw new Error();
            }
        }

        <U> void use(T t, U u, String s) {
            ensure(t);
            select(t).toString();
            ensure(u, s);
            select(u, s).toString();
        }
    }

    interface Interface {
        @Pure
        private @Nullable Object find(Integer i) {
            return null;
        }

        @Pure
        private @Nullable Object find(Boolean b) {
            return null;
        }

        @EnsuresNonNull("find(#1)")
        default void ensure(Integer i) {
            if (find(i) == null) {
                throw new Error();
            }
        }

        default void use(Integer i) {
            ensure(i);
            find(i).toString();
        }
    }

    // Classes in a method body.
    void bodies(Integer i, String s) {
        Runnable lambda =
                () -> {
                    for (var e : get(i, s).entrySet()) {
                        e.getValue().toString();
                    }
                };

        new Object() {
            @Pure
            private @Nullable Object find(Integer i) {
                return null;
            }

            @Pure
            private @Nullable Object find(Boolean b) {
                return null;
            }

            @EnsuresNonNull("find(#1)")
            void ensure(Integer i) {
                if (find(i) == null) {
                    throw new Error();
                }
            }

            void use(Integer i) {
                ensure(i);
                find(i).toString();
                for (var e : get(i, s).entrySet()) {
                    e.getValue().toString();
                }
            }
        }.use(i);

        class Local {
            private Map<Long, String> get(Integer i) {
                return new HashMap<>();
            }

            private Map<Long, String> get(Boolean b) {
                return new HashMap<>();
            }

            void use(Integer i) {
                for (var e : get(i).entrySet()) {
                    e.getValue().toString();
                }
            }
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

// The accessibility of the overloads determines which one a call selects.
class EisopIssue3203Mixed {
    private final Map<Integer, String> map1 = new HashMap<>();
    private final Map<Integer, String> map2 = new HashMap<>();

    @Pure
    private Map<Integer, String> map(Integer i) {
        return map1;
    }

    @Pure
    Map<Integer, String> map(Object o) {
        return map2;
    }

    @SuppressWarnings("purity.not.sideeffectfree.call") // `next` on a new iterator
    @SideEffectFree
    @KeyFor("map(#1)") Integer key(Integer i) {
        return map(i).keySet().iterator().next();
    }

    void use(Integer i, @KeyFor("map(#1)") Integer k) {
        map(i).get(k).toString();
    }

    void sameClass(Integer i) {
        map(i).get(key(i)).toString();
        use(i, key(i));
    }
}

class EisopIssue3203OtherClass {
    void use(EisopIssue3203Mixed m, Integer i) {
        // `m.map(i)` is a call of `map(Object)` in this class, but one of `map(Integer)` in `key`.
        // :: error: (dereference.of.nullable)
        m.map(i).get(m.key(i)).toString();
        // This is correct, but no expression in this class calls `map(Integer)`.
        // :: error: (expression.unparsable.type.invalid)
        // :: error: (argument.type.incompatible)
        m.use(i, m.key(i));
    }
}
