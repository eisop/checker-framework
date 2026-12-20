// Test case for the types of variables declared using `var`, whose types are computed from the
// refined types of their initializers, when the analysis must visit an initializer or a use of
// such a variable again although the store before it did not change.

// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class VarTypeRefinementOperands {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> List<T> single2(T t, Object o) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> List<T> single3(T t, Object o, Object p) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object> List<T> two(List<T> a, List<T> b) {
        return a;
    }

    static <T extends @Nullable Object> List<T> empty() {
        return new ArrayList<>();
    }

    static <T extends @Nullable Object> T id(T t) {
        return t;
    }

    static void foo() {}

    @Nullable String f;

    Object compute() {
        return "";
    }

    // The call of compute() removes the refinement of f in every pass, so the store before the
    // invocation of single2 is the same in each pass, although the value of its argument f
    // changed.
    void fieldThenCall(boolean b) {
        f = "a";
        while (b) {
            var x = single2(f, compute());
            // :: error: (dereference.of.nullable)
            x.get(0).toString();
            f = null;
        }
    }

    void fieldThenCallAssign(boolean b) {
        f = "a";
        while (b) {
            var x = single2(f, compute());
            // :: error: (assignment.type.incompatible)
            List<String> y = x;
            f = null;
        }
    }

    void fieldThenCallRefined() {
        f = "a";
        var x = single2(f, compute());
        x.get(0).toString();
        List<String> y = x;
    }

    // The invocation of id ends a block between the read of s and the invocation of single3.
    void blockBetweenArguments(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single3(s, id("b"), s = "a");
            // :: error: (dereference.of.nullable)
            x.get(0).toString();
            s = t;
            t = null;
        }
    }

    // The type of an assignment is the type of the variable assigned, so the type of y is that of
    // x.
    void assignmentInitializer(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            var y = x = x;
            foo();
            // :: error: (dereference.of.nullable)
            y.get(0).toString();
            s = t;
            t = null;
        }
    }

    void assignmentInitializerChain(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            var y = x = x;
            var z = y.get(0);
            foo();
            // :: error: (dereference.of.nullable)
            z.toString();
            s = t;
            t = null;
        }
    }

    static <T extends @Nullable Object> List<T>[] arrayOfSingle(T t, Object o) {
        throw new UnsupportedOperationException();
    }

    void arrayAssignmentInitializer(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var a = arrayOfSingle(s, s = "a");
            var y = a[0] = a[0];
            foo();
            // :: error: (dereference.of.nullable)
            y.get(0).toString();
            s = t;
            t = null;
        }
    }

    void assignmentInitializerRefined(@Nullable String s) {
        if (s != null) {
            var x = single2(s, s = "a");
            var y = x = x;
            y.get(0).toString();
        }
    }

    // x is only assigned in the expression whose value is used.
    void assignmentValueUsed(boolean b) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            foo();
            // :: error: (dereference.of.nullable)
            (x = empty()).get(0).toString();
            s = t;
            t = null;
        }
    }

    // The type of the parameter of the lambda is inferred from the type of x.
    void lambdaParameter(boolean b) {
        String s = "a";
        while (b) {
            var x = single2(s, "a");
            // :: error: (dereference.of.nullable)
            Stream<String> y = x.stream().map(e -> e.toString());
            s = null;
        }
    }

    void lambdaParameterWithoutVar(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            Stream<String> y = single2(s, "a").stream().map(e -> e.toString());
            s = null;
        }
    }

    void lambdaParameterRefined(@Nullable String s) {
        if (s != null) {
            var x = single2(s, "a");
            Stream<String> y = x.stream().map(e -> e.toString());
        }
    }

    // Each variable depends on the two before it. The analysis of the enclosing method computes
    // the type of the returned expression without recorded types of the initializers, and must
    // compute each of them once, not once per path through these dependencies.
    void chainInLambda(String s) {
        Supplier<List<String>> r =
                () -> {
                    var a0 = single(s);
                    var a1 = two(a0, a0);
                    var a2 = two(a1, a0);
                    var a3 = two(a2, a1);
                    var a4 = two(a3, a2);
                    var a5 = two(a4, a3);
                    var a6 = two(a5, a4);
                    var a7 = two(a6, a5);
                    var a8 = two(a7, a6);
                    var a9 = two(a8, a7);
                    var a10 = two(a9, a8);
                    var a11 = two(a10, a9);
                    var a12 = two(a11, a10);
                    var a13 = two(a12, a11);
                    var a14 = two(a13, a12);
                    var a15 = two(a14, a13);
                    var a16 = two(a15, a14);
                    var a17 = two(a16, a15);
                    var a18 = two(a17, a16);
                    var a19 = two(a18, a17);
                    var a20 = two(a19, a18);
                    var a21 = two(a20, a19);
                    var a22 = two(a21, a20);
                    var a23 = two(a22, a21);
                    return a23;
                };
    }
}
