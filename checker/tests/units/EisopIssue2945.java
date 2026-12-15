// Test case for EISOP issue 2945:
// https://github.com/eisop/checker-framework/issues/2945

import org.checkerframework.checker.units.qual.m;
import org.checkerframework.checker.units.qual.s;

public class EisopIssue2945 {
    <X extends Boolean> boolean logical(X x, boolean b) {
        b &= x;
        return b;
    }

    <X extends Integer> int bitwise(X x, int i) {
        i &= x;
        return i;
    }

    <X extends @m Integer> void meters(X x, @m int i, @s int t) {
        @m int r = x + i;
        @m int r2 = i - x;
        @m int r3 = x * 2;
        @m int r4 = x / 2;
        @m int r5 = x % 3;
        i += x;
        // :: error: (assignment.type.incompatible)
        @s int bad = x + i;
        // :: error: (assignment.type.incompatible)
        @m int mixed = x + t;
        // :: error: (compound.assignment.type.incompatible)
        t += x;
    }

    <X extends @m Integer> void unary(X x, @s int t) {
        @m int neg = -x;
        @m int pos = +x;
        @m int comp = ~x;
        // :: error: (assignment.type.incompatible)
        @s int bad = -x;
        X inc = x++;
        X dec = --x;
    }

    <X extends @m Integer> X increment(X x) {
        return x++;
    }

    <Y extends Integer> void scalar(Y y, @m int i) {
        @m int r = i * y;
        @m int r2 = i / y;
        i *= y;
    }

    <W extends @m Integer> void wildcard(java.util.List<? extends W> l, @m int i) {
        @m int r = l.get(0) + i;
    }
}
