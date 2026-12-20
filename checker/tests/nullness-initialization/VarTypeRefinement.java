// The type arguments of the type of a local variable declared using `var` are those of the type of
// its initializer without flow refinement, whether the type caches are used or not.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VarTypeRefinement {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    void refinedArgument(@Nullable String s) {
        if (s != null) {
            var x = single(s);
            // :: error: (assignment.type.incompatible)
            List<String> y = x;
            // :: error: (dereference.of.nullable)
            x.get(0).toString();
        }
    }

    void initializedLocal() {
        String s = "a";
        var x = single(s);
        // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
        x.get(0).toString();
        // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
        List<String> y = x;
    }

    void unrefinedArgument(@Nullable String s) {
        var x = single(s);
        // :: error: (assignment.type.incompatible)
        List<String> y = x;
    }

    void varFromVar(@Nullable String s) {
        if (s != null) {
            var x = single(s);
            var z = x;
            // :: error: (assignment.type.incompatible)
            List<String> y = z;
        }
    }

    void loop(boolean b) {
        String s = "a";
        while (b) {
            // In the first pass over the loop s is non-null, in the second it is not.
            var x = single(s);
            // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
            List<String> y = x;
            s = null;
        }
    }

    void conditional(@Nullable String s) {
        var x = s != null ? single(s) : single("");
        // :: error: (assignment.type.incompatible)
        List<String> y = x;
    }

    Object field =
            new Object() {
                void m(@Nullable String s) {
                    if (s != null) {
                        var x = single(s);
                        // :: error: (assignment.type.incompatible)
                        List<String> y = x;
                    }
                }
            };

    void loopLambda(boolean b, @Nullable String s) {
        while (b) {
            var x = single(s);
            Runnable r =
                    () -> {
                        // :: error: (assignment.type.incompatible)
                        List<String> y = x;
                    };
            s = "a";
        }
    }

    void loopUse(boolean b) {
        String s = "a";
        var x = single(s);
        while (b) {
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            x.get(0).toString();
            // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
            List<String> y = x;
        }
    }

    void loopAssignment(boolean b) {
        String s = "a";
        while (b) {
            var x = single(s);
            var y = x = x;
            // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
            List<String> z = y;
            s = null;
        }
    }

    void loopAssignmentDereference(boolean b) {
        String s = "a";
        while (b) {
            var x = single(s);
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            (x = x).get(0).toString();
            s = null;
        }
    }

    void loopBranch(boolean b, boolean c) {
        String s = "a";
        while (b) {
            var x = single(s);
            if (c) {
                var y = x.get(0);
                // :: error: (dereference.of.nullable)
                y.toString();
            }
            s = null;
        }
    }

    void chained(@Nullable String s) {
        if (s != null) {
            var x = single(s);
            s = null;
            var y = x.get(0);
            // :: error: (dereference.of.nullable)
            y.toString();
        }
    }

    void chainedConditional(@Nullable String s) {
        var x = s != null ? single(s) : single("");
        var y = x.get(0);
        // :: error: (dereference.of.nullable)
        y.toString();
    }

    void parenthesizedInitializer(@Nullable String s) {
        if (s != null) {
            var x = ((single(s)));
            s = null;
            var y = x.get(0);
            // :: error: (dereference.of.nullable)
            y.toString();
            // :: error: (assignment.type.incompatible)
            List<String> z = x;
        }
    }

    void inFinally(@Nullable String s, boolean b) {
        try {
            if (b) {
                throw new RuntimeException();
            }
        } finally {
            if (s != null) {
                var x = single(s);
                var y = x.get(0);
                // :: error: (dereference.of.nullable)
                y.toString();
            }
        }
    }

    static class Resource<T extends @Nullable Object> implements AutoCloseable {
        T value;

        Resource(T value) {
            this.value = value;
        }

        T get() {
            return value;
        }

        @Override
        public void close() {}
    }

    static <T extends @Nullable Object> Resource<T> resource(T value) {
        return new Resource<>(value);
    }

    void refinedResource(@Nullable String s) {
        if (s != null) {
            try (var x = resource(s)) {
                // :: error: (assignment.type.incompatible)
                Resource<String> z = x;
                // :: error: (dereference.of.nullable)
                x.get().toString();
            }
        }
    }

    void loopResource(boolean b) {
        String s = "a";
        while (b) {
            try (var x = resource(s)) {
                // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
                Resource<String> z = x;
                // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
                x.get().toString();
            }
            s = null;
        }
    }

    static <T extends @Nullable Object> List<T> single2(T t, Object o) {
        return Collections.singletonList(t);
    }

    // The store after the declaration is the same in each pass, but the type of x changes.
    void loopReassignedBeforeUse(boolean b) {
        String s = "a";
        while (b) {
            var x = single(s);
            s = null;
            var y = x.get(0);
            // :: error: (dereference.of.nullable)
            y.toString();
        }
    }

    void loopThreePasses(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single(s);
            s = null;
            var y = x.get(0);
            // :: error: (dereference.of.nullable)
            y.toString();
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            x.get(0).toString();
            s = t;
            t = null;
        }
    }

    void loopSameStoreAfterInitializer(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            x.get(0).toString();
            s = t;
            t = null;
        }
    }

    void nestedLoops(boolean b, boolean c) {
        String s = "a";
        outer:
        while (b) {
            var x = single(s);
            do {
                var y = x.get(0);
                // :: error: (dereference.of.nullable)
                y.toString();
                if (c) {
                    continue outer;
                }
                try {
                    var w = x.get(0);
                    // :: error: (dereference.of.nullable)
                    w.toString();
                } catch (RuntimeException ex) {
                    break outer;
                }
            } while (c);
            for (var q : x) {
                // :: error: (dereference.of.nullable)
                q.toString();
            }
            s = null;
        }
    }

    void loopEnhancedFor(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            for (var e : x) {
                // :: error: (dereference.of.nullable)
                e.toString();
            }
            for (@Nullable String e : x) {
                // :: error: (dereference.of.nullable)
                e.toString();
            }
            s = t;
            t = null;
        }
    }

    static <T extends @Nullable Object> T[] array2(T t, Object o) {
        throw new RuntimeException();
    }

    void loopEnhancedForArray(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = array2(s, s = "a");
            for (@Nullable String e : x) {
                // :: error: (dereference.of.nullable)
                e.toString();
            }
            s = t;
            t = null;
        }
    }

    @Nullable List<? extends Number> wildcardField;

    // The type of the initializer has a captured type variable, which is a new one each time the
    // type is computed.
    void capturedTypeInFinally() {
        try {
            single("");
        } finally {
            var x = this.wildcardField;
            if (x != null) {
                x.toString();
            }
        }
    }

    void capturedTypeInLoop(boolean b) {
        String s = null;
        while (b) {
            var x = this.wildcardField;
            var y = x;
            if (y != null) {
                var z = y.get(0);
                z.toString();
            }
            s = "a";
        }
    }

    void localClassNullable(@Nullable String s) {
        var x = single(s);
        class Local {
            void m() {
                var y = x.get(0);
                // :: error: (dereference.of.nullable)
                y.toString();
            }
        }
        Runnable r =
                () -> {
                    var y = x.get(0);
                    // :: error: (dereference.of.nullable)
                    y.toString();
                };
    }

    static List<String> staticField = new ArrayList<>();

    static {
        @Nullable String s = System.getProperty("a");
        if (s != null) {
            var x = single(s);
            // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
            staticField = x;
        } else {
            var x = single(s);
            // :: error: (assignment.type.incompatible) :: error: (assignment.type.incompatible)
            staticField = x;
        }
    }

    {
        @Nullable String s = System.getProperty("a");
        var x = single(s);
        var y = x.get(0);
        // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
        y.toString();
    }

    static class Outer<T extends @Nullable Object> {
        final T value;

        Outer(T v) {
            value = v;
        }

        class Inner {
            T get() {
                return value;
            }

            class Innermost {
                T get() {
                    return value;
                }
            }
        }
    }

    static <T extends @Nullable Object> Outer<T>.Inner inner(T t, Object o) {
        return new Outer<T>(t).new Inner();
    }

    static <T extends @Nullable Object> Outer<T>.Inner.Innermost innermost(T t, Object o) {
        return new Outer<T>(t).new Inner().new Innermost();
    }

    // Only the type argument of the enclosing type of the type of x changes.
    void loopEnclosingType(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = inner(s, s = "a");
            var y = x.get();
            // :: error: (dereference.of.nullable)
            y.toString();
            s = t;
            t = null;
        }
    }

    void loopEnclosingTypeDirect(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = inner(s, s = "a");
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            x.get().toString();
            s = t;
            t = null;
        }
    }

    void loopTwoEnclosingTypes(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = innermost(s, s = "a");
            // :: error: (dereference.of.nullable) :: error: (method.invocation.invalid)
            x.get().toString();
            s = t;
            t = null;
        }
    }

    void refinedEnclosingType(@Nullable String s) {
        if (s != null) {
            var x = inner(s, s = "a");
            var y = x.get();
            // :: error: (dereference.of.nullable)
            y.toString();
            var z = innermost(s, s = "a");
            // :: error: (dereference.of.nullable)
            z.get().toString();
        }
    }

    static class Box<T extends @Nullable Object> {
        T t;

        Box(T t) {
            this.t = t;
        }
    }

    static <T extends @Nullable Object> Box<T> pick(T t, Box<T> other) {
        return other;
    }

    static <T extends @Nullable Object> Box<T> pickReversed(Box<T> other, T t) {
        return other;
    }

    // The type arguments inferred for the initializer without refinement must not allow writing
    // null into a box of non-null elements.
    void aliasing(Box<String> nonNull) {
        String s = "a";
        var b = pick(s, nonNull);
        // :: error: (assignment.type.incompatible)
        b.t = null;
        var c = pickReversed(nonNull, s);
        // :: error: (assignment.type.incompatible)
        c.t = null;
    }

    // Declaring the type explicitly keeps the refined type arguments.
    void explicitType(@Nullable String s) {
        if (s != null) {
            List<String> x = single(s);
            x.get(0).toString();
        }
    }

    // The primary annotation of the type of the variable is refined as for any local variable.
    void primaryRefined(@Nullable String s) {
        var x = s;
        if (x != null) {
            x.toString();
        }
        var y = single(s).get(0);
        if (y != null) {
            y.toString();
        }
    }
}
