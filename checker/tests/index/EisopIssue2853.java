// The SameLen Checker crashed on `==` between a value of a type variable and another value. The
// value of a type variable without a refinement has the annotation of its upper bound.

import org.checkerframework.checker.index.qual.SameLen;

import java.util.List;

public class EisopIssue2853<B extends @SameLen("this.f") String> {
    final String f = "abc";

    static <T extends String> boolean literal(T t) {
        return t == "a";
    }

    static <T extends String> boolean literalReversed(T t) {
        return "a" == t;
    }

    static <T extends String> boolean notEqual(T t, String s) {
        return t != s || s != t;
    }

    static <T extends String, S extends String> boolean twoTypeVariables(T t, S s) {
        return t == s;
    }

    static <T> boolean unbounded(T t, String s, int[] a) {
        return t == s || a == t;
    }

    static <T extends CharSequence & Comparable<T>> boolean intersection(T t, String s) {
        return t == s;
    }

    static <T extends String> void refine(T t, String s) {
        if (t == s) {
            @SameLen("t") String y = s;
        }
        // :: error: (assignment.type.incompatible)
        @SameLen("t") String bad = s;
    }

    static <T extends String> void refineNotEqual(T t, String s) {
        if (s != t) {
            // :: error: (assignment.type.incompatible)
            @SameLen("t") String bad = s;
        } else {
            @SameLen("t") String y = s;
        }
    }

    static <T extends String> void assignmentInCondition(T t, T u, String s) {
        if ((u = t) == s) {
            @SameLen({"t", "u"}) String y = s;
        }
    }

    static void capturedArray(List<? extends int[]> l, int[] a, int[] b) {
        boolean r = l.get(0) == a || a != l.get(0);
        int[] e = l.get(0);
        if (e == a && a == b) {
            int @SameLen("e") [] c = b;
        }
    }

    // Uses the annotation of the type variable's upper bound.
    void boundAnnotation(B t, String s) {
        if (t == s) {
            @SameLen("f") String y = s;
        }
    }
}
