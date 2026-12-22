// The types of the parameters of an implicitly typed lambda are inferred from the enclosing
// expression, whose type can change from one pass of the dataflow analysis over a loop to the
// next. The body of the lambda must be checked with the types of the last pass, whether types are
// cached or not.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

public class LambdaParameterInLoop {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object, R> R apply(List<T> l, Function<T, R> f) {
        throw new UnsupportedOperationException();
    }

    Object field;

    {
        String s = "a";
        while (field == null) {
            // :: error: (dereference.of.nullable)
            Stream<String> y = single(s).stream().map(e -> e.toString());
            s = null;
        }
        field = "";
    }

    LambdaParameterInLoop() {
        field = "";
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

    static void mayThrow() {}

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
