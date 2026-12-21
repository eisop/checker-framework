// The type of a local variable declared using `var` is the type of its initializer, with flow
// refinement, as computed the first time the initializer is analyzed. It is the same whether the
// type caches are used or not. The initializer is checked against that type as for a declaration
// with an explicit type, so where a later pass over a loop weakens the type of the initializer, the
// error is reported at the declaration.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

public class VarTypeRefinement {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    void refinedArgument(@Nullable String s) {
        if (s != null) {
            var x = single(s);
            List<String> y = x;
            x.get(0).toString();
        }
    }

    void initializedLocal() {
        String s = "a";
        var x = single(s);
        x.get(0).toString();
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
            List<String> y = z;
        }
    }

    void loop(boolean b) {
        String s = "a";
        while (b) {
            // In the first pass over the loop s is non-null, in the second it is not, so the
            // initializer does not have the type of x.
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            List<String> y = x;
            s = null;
        }
    }

    void conditional(@Nullable String s) {
        var x = s != null ? single(s) : single("");
        List<String> y = x;
    }

    Object field =
            new Object() {
                void m(@Nullable String s) {
                    if (s != null) {
                        var x = single(s);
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
            x.get(0).toString();
            List<String> y = x;
        }
    }

    void loopAssignment(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            var y = x = x;
            List<String> z = y;
            s = null;
        }
    }

    void loopAssignmentDereference(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            (x = x).get(0).toString();
            s = null;
        }
    }

    void loopBranch(boolean b, boolean c) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            if (c) {
                var y = x.get(0);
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
            y.toString();
        }
    }

    void chainedConditional(@Nullable String s) {
        var x = s != null ? single(s) : single("");
        var y = x.get(0);
        y.toString();
    }

    void parenthesizedInitializer(@Nullable String s) {
        if (s != null) {
            var x = ((single(s)));
            s = null;
            var y = x.get(0);
            y.toString();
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
                Resource<String> z = x;
                x.get().toString();
            }
        }
    }

    void loopResource(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            try (var x = resource(s)) {
                Resource<String> z = x;
                x.get().toString();
            }
            s = null;
        }
    }

    static <T extends @Nullable Object> List<T> single2(T t, Object o) {
        return Collections.singletonList(t);
    }

    // The store after the declaration is the same in each pass, but the type of the initializer
    // changes.
    void loopReassignedBeforeUse(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            s = null;
            var y = x.get(0);
            y.toString();
        }
    }

    void loopThreePasses(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            s = null;
            var y = x.get(0);
            y.toString();
            x.get(0).toString();
            s = t;
            t = null;
        }
    }

    void loopSameStoreAfterInitializer(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single2(s, s = "a");
            x.get(0).toString();
            s = t;
            t = null;
        }
    }

    void nestedLoops(boolean b, boolean c) {
        String s = "a";
        outer:
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single(s);
            do {
                var y = x.get(0);
                y.toString();
                if (c) {
                    continue outer;
                }
                try {
                    var w = x.get(0);
                    w.toString();
                } catch (RuntimeException ex) {
                    break outer;
                }
            } while (c);
            for (var q : x) {
                q.toString();
            }
            s = null;
        }
    }

    void loopEnhancedFor(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = single2(s, s = "a");
            for (var e : x) {
                e.toString();
            }
            for (@Nullable String e : x) {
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
            // :: error: (assignment.type.incompatible)
            var x = array2(s, s = "a");
            for (@Nullable String e : x) {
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
            staticField = x;
        } else {
            var x = single(s);
            // :: error: (assignment.type.incompatible)
            staticField = x;
        }
    }

    {
        @Nullable String s = System.getProperty("a");
        var x = single(s);
        var y = x.get(0);
        // :: error: (dereference.of.nullable)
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

    // Only the type argument of the enclosing type of the type of the initializer changes.
    void loopEnclosingType(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = inner(s, s = "a");
            var y = x.get();
            y.toString();
            s = t;
            t = null;
        }
    }

    void loopEnclosingTypeDirect(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = inner(s, s = "a");
            x.get().toString();
            s = t;
            t = null;
        }
    }

    void loopTwoEnclosingTypes(boolean b) {
        String s = "a", t = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = innermost(s, s = "a");
            x.get().toString();
            s = t;
            t = null;
        }
    }

    static Outer<@PolyNull String>.Inner polyInner(@PolyNull String s) {
        return new Outer<@PolyNull String>(s).new Inner();
    }

    static Outer<@PolyNull String>.Inner.Innermost polyInnermost(@PolyNull String s) {
        return new Outer<@PolyNull String>(s).new Inner().new Innermost();
    }

    static List<@PolyNull String> polyList(@PolyNull String s) {
        return Collections.singletonList(s);
    }

    // The Java type of the initializer is the declared return type in every pass; only the
    // annotation of the type argument of the enclosing type changes.
    void loopPolyEnclosingType(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = polyInner(s);
            x.get().toString();
            s = null;
        }
    }

    void loopPolyTwoEnclosingTypes(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = polyInnermost(s);
            x.get().toString();
            s = null;
        }
    }

    void loopPolyTypeArgument(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            var x = polyList(s);
            x.get(0).toString();
            s = null;
        }
    }

    void refinedPolyEnclosingType(@Nullable String s) {
        if (s != null) {
            var x = polyInner(s);
            x.get().toString();
            var z = polyInnermost(s);
            z.get().toString();
            var l = polyList(s);
            l.get(0).toString();
        }
    }

    void refinedEnclosingType(@Nullable String s) {
        if (s != null) {
            var x = inner(s, s = "a");
            var y = x.get();
            y.toString();
            var z = innermost(s, s = "a");
            z.get().toString();
        }
    }

    Outer<? extends @Nullable String>.@Nullable Inner nullableWildcardInner = null;

    Outer<? extends String>.Inner wildcardInner = inner("a", "");

    // The type argument of the enclosing type is a wildcard.
    void wildcardEnclosingType() {
        var x = this.nullableWildcardInner;
        if (x != null) {
            // :: error: (dereference.of.nullable)
            x.get().toString();
        }
        var y = this.wildcardInner;
        y.get().toString();
    }

    void wildcardEnclosingTypeInLoop(boolean b) {
        while (b) {
            var x = this.wildcardInner;
            x.get().toString();
            var y = this.nullableWildcardInner;
            if (y != null) {
                // :: error: (dereference.of.nullable)
                y.get().toString();
            }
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

    // The type arguments inferred for the initializer must not allow writing null into a box of
    // non-null elements.
    void aliasing(Box<String> nonNull) {
        String s = "a";
        var b = pick(s, nonNull);
        // :: error: (assignment.type.incompatible)
        b.t = null;
        var c = pickReversed(nonNull, s);
        // :: error: (assignment.type.incompatible)
        c.t = null;
    }

    // The same initializer with an explicit type.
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

    static Box<@PolyNull String> alias(@PolyNull String s, Box<@PolyNull String> b) {
        return b;
    }

    static Box<@PolyNull String> aliasReversed(Box<@PolyNull String> b, @PolyNull String s) {
        return b;
    }

    static List<Box<@PolyNull String>> nestedAlias(
            @PolyNull String s, List<Box<@PolyNull String>> l) {
        return l;
    }

    static <T extends @Nullable Object> void set(Box<T> b, T t) {
        b.t = t;
    }

    // The type of x is the type of the initializer, in which @PolyNull is resolved from the
    // refined argument, so x aliases a box of non-null elements and null must not be written.
    void polyAlias(@Nullable String s, Box<String> box) {
        if (s != null) {
            var x = alias(s, box);
            // :: error: (assignment.type.incompatible)
            x.t = null;
            var y = aliasReversed(box, s);
            // :: error: (assignment.type.incompatible)
            y.t = null;
            var z = alias(s, box);
            // :: error: (argument.type.incompatible)
            set(z, null);
            z.t.toString();
        }
    }

    void polyAliasLocal(Box<String> box) {
        String local = "a";
        var x = alias(local, box);
        x.t.toString();
        // :: error: (assignment.type.incompatible)
        x.t = null;
    }

    void polyAliasNested(@Nullable String s, List<Box<String>> boxes) {
        if (s != null) {
            var x = nestedAlias(s, boxes);
            // :: error: (assignment.type.incompatible)
            x.get(0).t = null;
        }
    }

    void polyAliasConditional(@Nullable String s, Box<String> box, boolean b) {
        if (s != null) {
            var x = b ? alias(s, box) : aliasReversed(box, s);
            // :: error: (assignment.type.incompatible)
            x.t = null;
        }
    }

    // A variable declared using var can be reassigned only to values of its type.
    void reassigned(@Nullable String s, List<@Nullable String> nullables) {
        if (s != null) {
            var x = single(s);
            x = single("a");
            // :: error: (assignment.type.incompatible)
            x = nullables;
        }
    }

    // A variable declared using var whose initializer has a nullable type argument.
    void nullableTypeArgument(@Nullable String s) {
        var x = single(s);
        x = single(null);
        List<@Nullable String> y = x;
    }

    static <T extends @Nullable Object> T call(Supplier<T> s) {
        return s.get();
    }

    // The inference of the invocation of call computes the type of x before the lambda is
    // analyzed.
    void inLambda() {
        String r =
                call(() -> {
                    String s = "a";
                    var x = single(s);
                    return x.get(0);
                });
    }

    void polyAliasInLambda(Box<String> box) {
        String r =
                call(() -> {
                    String s = "a";
                    var x = alias(s, box);
                    // :: error: (assignment.type.incompatible)
                    x.t = null;
                    return "";
                });
    }
}
