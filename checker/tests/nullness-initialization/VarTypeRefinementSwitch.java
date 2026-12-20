// The uses of a variable declared using `var` are analyzed again when the type of its initializer
// changes in a loop, also where a switch expression passes the variable on: the control flow graph
// reads it through an artificial variable for the result of the switch expression.
// @below-java14-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;

public class VarTypeRefinementSwitch {

    static <T extends @Nullable Object> List<T> single2(T t, Object o) {
        return Collections.singletonList(t);
    }

    void switchReceiver(boolean b, int k) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            (switch (k) {
                        default -> x;
                    })
                    .get(0)
                    // :: error: (dereference.of.nullable)
                    .toString();
            s = t;
            t = null;
        }
    }

    void nestedSwitchReceiver(boolean b, int k) {
        String s = "a", t = "a";
        while (b) {
            var x = single2(s, s = "a");
            (switch (k) {
                        case 1 -> x;
                        default -> {
                            yield switch (k) {
                                case 2:
                                    yield x;
                                default:
                                    yield x;
                            };
                        }
                    })
                    .get(0)
                    // :: error: (dereference.of.nullable)
                    .toString();
            s = t;
            t = null;
        }
    }

    static <T extends @Nullable Object> List<T> two(List<T> a, List<T> b) {
        return a;
    }

    // Each variable depends on the two before it, and the type of an initializer that is a switch
    // expression is not recorded. Its type must be computed once, not once per path through these
    // dependencies.
    void switchChain(String s, int k) {
        var a0 = Collections.singletonList(s);
        var a1 = two(a0, a0);
        var a2 =
                switch (k) {
                    case 1 -> two(a1, a0);
                    default -> a1;
                };
        var a3 =
                switch (k) {
                    case 1 -> two(a2, a1);
                    default -> a2;
                };
        var a4 =
                switch (k) {
                    case 1 -> two(a3, a2);
                    default -> a3;
                };
        var a5 =
                switch (k) {
                    case 1 -> two(a4, a3);
                    default -> a4;
                };
        var a6 =
                switch (k) {
                    case 1 -> two(a5, a4);
                    default -> a5;
                };
        var a7 =
                switch (k) {
                    case 1 -> two(a6, a5);
                    default -> a6;
                };
        var a8 =
                switch (k) {
                    case 1 -> two(a7, a6);
                    default -> a7;
                };
        var a9 =
                switch (k) {
                    case 1 -> two(a8, a7);
                    default -> a8;
                };
        var a10 =
                switch (k) {
                    case 1 -> two(a9, a8);
                    default -> a9;
                };
        var a11 =
                switch (k) {
                    case 1 -> two(a10, a9);
                    default -> a10;
                };
        var a12 =
                switch (k) {
                    case 1 -> two(a11, a10);
                    default -> a11;
                };
        var a13 =
                switch (k) {
                    case 1 -> two(a12, a11);
                    default -> a12;
                };
        var a14 =
                switch (k) {
                    case 1 -> two(a13, a12);
                    default -> a13;
                };
        var a15 =
                switch (k) {
                    case 1 -> two(a14, a13);
                    default -> a14;
                };
        var a16 =
                switch (k) {
                    case 1 -> two(a15, a14);
                    default -> a15;
                };
        var a17 =
                switch (k) {
                    case 1 -> two(a16, a15);
                    default -> a16;
                };
        var a18 =
                switch (k) {
                    case 1 -> two(a17, a16);
                    default -> a17;
                };
        var a19 =
                switch (k) {
                    case 1 -> two(a18, a17);
                    default -> a18;
                };
        a19.get(0).toString();
    }
}
