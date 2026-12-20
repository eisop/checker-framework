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
}
