// The types of the parameters of implicitly typed lambdas, and the receivers of the invocations
// that
// enclose them, are computed once and reused while they cannot change. Each method checks that a
// reused type is the one for the current pass of the dataflow analysis. This test runs with and
// without -AatfDoNotCache.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class LambdaParameterReuse {

    static <T extends @Nullable Object> List<T> single(T t) {
        return Collections.singletonList(t);
    }

    static <T extends @Nullable Object, R extends @Nullable Object> R apply(
            List<T> list, Function<T, R> f) {
        return f.apply(list.get(0));
    }

    static <T extends @Nullable Object, R extends @Nullable Object> R applyLast(
            Object first, List<T> list, Function<T, R> f) {
        return f.apply(list.get(0));
    }

    static <T extends @Nullable Object, R extends @Nullable Object> R both(
            Supplier<T> s, Function<T, R> f) {
        return f.apply(s.get());
    }

    static <T extends @Nullable Object> void each(List<T> list, Consumer<T> c) {
        c.accept(list.get(0));
    }

    void stableChain(List<String> strings, boolean b) {
        while (b) {
            Stream<String> r =
                    strings.stream().map(e -> e.trim()).map(e -> e.trim()).map(e -> e.trim());
        }
    }

    void chainBecomesNullable(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            Stream<String> r = single(s).stream().map(e -> e).map(e -> e.trim());
            s = null;
        }
    }

    void refinedBeforeInvocation(@Nullable String s, boolean b) {
        while (b) {
            if (s != null) {
                Stream<String> r = single(s).stream().map(e -> e).map(e -> e.trim());
            }
            s = null;
        }
    }

    void lastArgument(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            String r = applyLast("x", single(s), e -> e.trim());
            s = null;
        }
    }

    void otherLambdaArgument(boolean b) {
        String s = "a";
        while (b) {
            String t = s;
            // :: error: (dereference.of.nullable)
            String r = both(() -> t, e -> e.trim());
            s = null;
        }
    }

    void outerParameterInNestedLambda(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            String r = apply(single(s), e -> apply(single("x"), g -> e.trim() + g.trim()));
            s = null;
        }
    }

    void assignedParameter(boolean b) {
        String s = "a";
        while (b) {
            String r =
                    apply(
                            single(s),
                            e -> {
                                e = "x";
                                return e.trim();
                            });
            s = null;
        }
    }

    void refinedParameter(boolean b) {
        String s = "a";
        while (b) {
            String r = apply(single(s), e -> e != null ? e.trim() : "");
            s = null;
        }
    }

    void multipleReturns(boolean b, boolean c) {
        String s = "a";
        while (b) {
            String r =
                    apply(
                            single(s),
                            e -> {
                                if (c) {
                                    return e;
                                }
                                return "x";
                            });
            // :: error: (dereference.of.nullable)
            r.trim();
            s = null;
        }
    }

    void wildcardReceivers(
            List<? extends @Nullable String> nullables, List<? extends String> strings, boolean b) {
        while (b) {
            // :: error: (dereference.of.nullable)
            Stream<String> r1 = nullables.stream().map(e -> e.trim());
            Stream<String> r2 = strings.stream().map(e -> e.trim());
        }
    }

    String targetTyped(boolean b, boolean c) {
        String s = "a";
        while (b) {
            if (c) {
                // :: error: (return.type.incompatible) :: error: (type.arguments.not.inferred)
                return apply(single(s), e -> e);
            }
            s = null;
        }
        return "";
    }

    String targetTypedStable(boolean b, boolean c) {
        String s = "a";
        while (b) {
            if (c) {
                return apply(single(s), e -> e);
            }
        }
        return "";
    }

    void voidAndNonVoid(boolean b) {
        String s = "a";
        while (b) {
            // :: error: (dereference.of.nullable)
            each(single(s), e -> e.trim());
            String r = apply(single("x"), e -> e.trim());
            s = null;
        }
    }

    void inFinally(boolean b) {
        String s = "a";
        try {
            s = null;
            if (b) {
                throw new RuntimeException();
            }
            s = "b";
        } finally {
            // :: error: (dereference.of.nullable)
            String r = apply(single(s), e -> e).trim();
        }
    }

    // The KeyFor Checker skips the dataflow analysis of this method; its lambda's parameter is
    // still a key of the map.
    void keys(Map<String, Object> m, Map<String, Object> other) {
        m.keySet().stream().map(k -> m.get(k).toString());
        // :: error: (dereference.of.nullable)
        m.keySet().stream().map(k -> other.get(k).toString());
    }
}
