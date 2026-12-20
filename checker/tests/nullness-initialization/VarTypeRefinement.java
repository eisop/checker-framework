// The type of a local variable declared using `var` is computed from the refined type of its
// initializer, whether the type caches are used or not.
// @below-java10-jdk-skip-test

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;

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
            // In the first pass over the loop s is non-null, in the second it is not.
            var x = single(s);
            // :: error: (assignment.type.incompatible)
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
}
