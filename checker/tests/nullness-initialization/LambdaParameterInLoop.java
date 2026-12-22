// The types of the parameters of an implicitly typed lambda are inferred from the enclosing
// expression, whose type can change from one pass of the dataflow analysis over a loop to the
// next, and between the copies of a finally block. The body of the lambda, and the expressions
// that use its result, must be checked with the types of the last pass, whether types are cached
// or not. This test runs with and without -AatfDoNotCache.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

public class LambdaParameterInLoop {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object, R extends @Nullable Object> R apply(
            List<T> list, Function<T, R> f) {
        return f.apply(list.get(0));
    }

    static void mayThrow() {}

    Object field;

    Object field2;

    {
        String s = "a";
        while (field == null) {
            // :: error: (dereference.of.nullable)
            Stream<String> y = single(s).stream().map(e -> e.toString());
            s = null;
        }
        field = "";
    }

    {
        @Nullable String s = "a";
        while (field2 == null) {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
        field2 = "";
    }

    LambdaParameterInLoop() {
        field = "";
        field2 = "";
    }

    // The result of the lambda is used after the invocation.
    void resultInLoop(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void resultOfAssignmentInLoop(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t = apply(single(s), e -> (e = e));
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void resultOfBlockInLoop(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t =
                    apply(
                            single(s),
                            e -> {
                                String u = e;
                                return u;
                            });
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void resultInDoWhile(boolean b) {
        @Nullable String s = "a";
        do {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        } while (b);
    }

    void resultInFor(int n) {
        @Nullable String s = "a";
        for (int i = 0; i < n; i++) {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void resultInEnhancedFor(List<String> list) {
        @Nullable String s = "a";
        for (String x : list) {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    // The inner lambda returns the parameter of the outer one.
    void nestedResult(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t = apply(single(s), e -> apply(single("x"), g -> e));
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void resultInFinally() {
        @Nullable String s = "a";
        try {
            mayThrow();
            s = null;
            mayThrow();
            s = "b";
        } finally {
            @Nullable String t = apply(single(s), e -> e);
            // :: error: (dereference.of.nullable)
            t.length();
        }
    }

    void guardedLoop(boolean b) {
        @Nullable String s = "a";
        while (b) {
            if (s != null) {
                @Nullable String t = apply(single(s), e -> e);
                t.length();
                apply(single(s), e -> e.length());
            }
            s = null;
        }
    }

    void guardedFinally() {
        @Nullable String s = "a";
        try {
            mayThrow();
            s = null;
            mayThrow();
            s = "b";
        } finally {
            if (s != null) {
                @Nullable String t = apply(single(s), e -> e);
                t.length();
                apply(single(s), e -> e.length());
            }
        }
    }

    // A loop that does not change the argument.
    void unchangedInLoop(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t = apply(single(s), e -> e);
            t.length();
            apply(single(s), e -> e.length());
        }
    }

    void explicitlyTypedResult(boolean b) {
        @Nullable String s = "a";
        while (b) {
            @Nullable String t = apply(single(s), (@Nullable String e) -> e);
            // :: error: (dereference.of.nullable)
            t.length();
            s = null;
        }
    }

    void map(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            Stream<String> y = single(s).stream().map(e -> e.toString());
            s = null;
        }
    }

    void apply(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            String y = apply(single(s), e -> e.toString());
            s = null;
        }
    }

    void nested(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            Integer y = apply(single(s), e -> apply(single(e), g -> g.length()));
            s = null;
        }
    }

    void capturedLocal(boolean b) {
        String s = "a";
        while (b) {
            String t = s;
            // :: error: (dereference.of.nullable)
            Runnable r = () -> t.length();
            s = null;
        }
    }

    void anonymousClassCapturedLocal(boolean b) {
        String s = "a";
        while (b) {
            String t = s;
            Runnable r =
                    new Runnable() {
                        public void run() {
                            // :: error: (dereference.of.nullable)
                            t.length();
                        }
                    };
            s = null;
        }
    }

    // The finally block is analyzed once for each way of leaving the try statement.
    void inFinally() {
        String s = "a";
        try {
            mayThrow();
            s = null;
            mayThrow();
            s = "b";
        } finally {
            // :: error: (dereference.of.nullable)
            Stream<String> y = single(s).stream().map(e -> e.toString());
        }
    }

    void refined(@Nullable String s) {
        if (s != null) {
            Stream<String> y = single(s).stream().map(e -> e.toString());
            String z = apply(single(s), e -> e.toString());
        }
    }

    void explicitlyTyped(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (type.arguments.not.inferred)
            Stream<String> y = single(s).stream().map((String e) -> e.toString());
            s = null;
        }
    }
}
