// @below-java21-jdk-skip-test

// A pattern variable declared using `var` has the type of the record component that it is bound
// to, including its type arguments, as does the variable of an enhanced for loop declared using
// `var` whose element type is a member class type.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Supplier;

class EisopIssue2821 {
    static class Super<T extends @Nullable Object> {
        class Inner {
            T t() {
                throw new Error();
            }
        }
    }

    static class Sub<A, B extends @Nullable Object> extends Super<B> {}

    record Rec(Sub<Integer, @Nullable String>.Inner f) {}

    record Rec2(Super<@Nullable String>.Inner f) {}

    record P(List<@Nullable String> l) {}

    record Q(List<String> l) {}

    record Outer(P p) {}

    void loops(
            List<Sub<Integer, @Nullable String>.Inner> l, List<Super<@Nullable String>.Inner> l2) {
        for (var e : l) {
            // :: error: (dereference.of.nullable)
            e.t().length();
        }
        for (var e : l2) {
            // :: error: (dereference.of.nullable)
            e.t().length();
        }
    }

    void patterns(Object o) {
        if (o instanceof Rec(var p)) {
            // :: error: (dereference.of.nullable)
            p.t().length();
        }
        if (o instanceof Rec2(var p)) {
            // :: error: (dereference.of.nullable)
            p.t().length();
        }
        if (o instanceof P(var l)) {
            l.add(null);
            // :: error: (assignment.type.incompatible)
            List<@NonNull String> nonNull = l;
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
        if (o instanceof Q(var l)) {
            // :: error: (argument.type.incompatible)
            l.add(null);
            l.get(0).length();
        }
        if (o instanceof Outer(P(var l))) {
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
    }

    void inSwitch(Object o) {
        switch (o) {
            case P(var l) -> l.add(null);
            case Q(var l) ->
                    // :: error: (argument.type.incompatible)
                    l.add(null);
            default -> {}
        }
    }

    record Box<T extends @Nullable Object>(T v) {}

    static <T extends @Nullable Object> Box<T> box(T t) {
        return new Box<>(t);
    }

    static <T extends @Nullable Object> List<T> single(T t) {
        throw new Error();
    }

    // The type arguments of the record pattern are inferred from the refined type of the operand.
    void refinedOperand(@Nullable String s) {
        if (s != null) {
            if (box(single(s)) instanceof Box(var l)) {
                l.get(0).length();
            }
            switch (box(single(s))) {
                case Box(var l) -> l.get(0).length();
            }
            int n =
                    switch (box(single(s))) {
                        case Box(var l) -> l.get(0).length();
                    };
        }
        if (box(single(s)) instanceof Box(var l)) {
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
    }

    // In the second pass over the loop, s is null. The type of l is computed in the first pass,
    // and the record component type of the second pass is checked against it.
    void refinedOperandInLoop(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (assignment.type.incompatible)
            if (box(single(s)) instanceof Box(var l)) {
                l.get(0).length();
            }
            switch (box(single(s))) {
                // :: error: (assignment.type.incompatible)
                case Box(var l) -> l.get(0).length();
            }
            s = null;
        }
    }

    interface Bound<A extends @Nullable Object, E> {
        A get();
    }

    record FBounded<E extends Bound<@Nullable String, E>>(E value) {}

    // The component type is a captured type variable whose bound mentions it. javac projects the
    // type of x to Bound<String, ?>, but the type of x keeps the annotations of the component type.
    void fBounded(FBounded<?> r) {
        if (r instanceof FBounded(var x)) {
            @Nullable String s = x.get();
            // :: error: (dereference.of.nullable)
            x.get().length();
        }
    }

    @Nullable String fBoundedSwitch(FBounded<?> r) {
        return switch (r) {
            case FBounded(var x) -> x.get();
        };
    }

    record ListBox<T extends @Nullable Object>(List<T> l) {}

    void lowerBounded(ListBox<? super String> b, ListBox<? super @Nullable String> n) {
        if (b instanceof ListBox(var x)) {
            x.add("s");
            // :: error: (argument.type.incompatible)
            x.add(null);
        }
        if (n instanceof ListBox(var x)) {
            x.add(null);
            // :: error: (dereference.of.nullable)
            x.get(0).toString();
        }
    }

    static <T extends @Nullable Object> T call(Supplier<T> s) {
        return s.get();
    }

    // The lambda is analyzed again when its result type changes, and the types of the pattern
    // variables are computed again.
    String inLambda() {
        return call(
                () -> {
                    String s = "a";
                    if (box(single(s)) instanceof Box(var l)) {
                        return l.get(0);
                    }
                    return switch (box(single(s))) {
                        case Box(var l) -> l.get(0);
                    };
                });
    }

    void inLambdaNullable(@Nullable String n) {
        call(
                () -> {
                    if (box(single(n)) instanceof Box(var l)) {
                        // :: error: (dereference.of.nullable)
                        return l.get(0).length();
                    }
                    return 0;
                });
    }

    void conditionalOperand(boolean b, @Nullable String s, @Nullable String t) {
        if (s != null && t != null) {
            if ((b ? box(single(s)) : box(single(t))) instanceof Box(var l)) {
                l.get(0).length();
            }
        }
        if ((b ? box(single(s)) : box(single(t))) instanceof Box(var l)) {
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
    }

    // The type of t is the upper bound of the captured component type, List<String>, against which
    // an assignment is checked.
    void reassignCapture(Box<? extends List<String>> r, List<@Nullable String> o, boolean b) {
        if (r instanceof Box(var t)) {
            if (b) {
                // :: error: (assignment.type.incompatible)
                t = o;
            }
            t.get(0).length();
        }
    }
}
