// The type of a local variable declared using `var` whose initializer is a switch expression is
// computed with the refinements of the result expressions.
// @below-java14-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

import java.util.Collections;
import java.util.List;

public class VarTypeRefinementSwitch {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    void refined(@Nullable String s, int k) {
        if (s != null) {
            var x =
                    switch (k) {
                        case 0 -> single(s);
                        default -> single("");
                    };
            var y = x.get(0);
            y.toString();
        }
    }

    void yield(int k) {
        String s = "a";
        var x =
                switch (k) {
                    case 0 -> {
                        var z = single(s);
                        yield z;
                    }
                    default -> single("b");
                };
        List<String> l = x;
    }

    void nested(int k) {
        String s = "a";
        var x =
                switch (k) {
                    case 0 ->
                            switch (k) {
                                default -> single(s);
                            };
                    default -> single(s);
                };
        List<String> l = x;
    }

    void unrefined(@Nullable String s, int k) {
        var x =
                switch (k) {
                    case 0 -> single(s);
                    // :: error: (switch.expression.type.incompatible)
                    default -> single("");
                };
        // :: error: (assignment.type.incompatible)
        List<String> l = x;
    }

    void loop(int k, boolean b) {
        String s = "a";
        while (b) {
            // In the second pass over the loop s is null.
            var x =
                    // :: error: (assignment.type.incompatible)
                    switch (k) {
                        case 0 -> single(s);
                        // :: error: (switch.expression.type.incompatible)
                        default -> single("b");
                    };
            List<String> l = x;
            s = null;
        }
    }

    static class Box<T extends @Nullable Object> {
        T t;

        Box(T t) {
            this.t = t;
        }
    }

    static Box<@PolyNull String> alias(@PolyNull String s, Box<@PolyNull String> b) {
        return b;
    }

    void polyAlias(@Nullable String s, Box<String> box, int k) {
        if (s != null) {
            var x =
                    switch (k) {
                        case 0 -> alias(s, box);
                        default -> box;
                    };
            // :: error: (assignment.type.incompatible)
            x.t = null;
        }
    }
}
