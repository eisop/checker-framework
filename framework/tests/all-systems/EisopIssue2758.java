// A generic method invocation with an argument and a lambda or method reference as the operands
// of a conditional expression that is itself an argument of a generic method invocation.

import java.util.function.Function;
import java.util.function.Supplier;

class EisopIssue2758 {
    static <T> T id(T t) {
        return t;
    }

    static <T> T get(Supplier<T> t) {
        return t.get();
    }

    static <T> Supplier<T> sup(T t) {
        return () -> t;
    }

    @SafeVarargs
    static <T> T first(T... ts) {
        throw new Error();
    }

    static class Const<T> implements Function<Object, T> {
        final T t;

        Const(T t) {
            this.t = t;
        }

        @Override
        public T apply(Object o) {
            return t;
        }
    }

    static String str() {
        return "a";
    }

    void take(Supplier<String> s) {}

    Supplier<String> lambdaSecond(boolean b, Supplier<String> s) {
        return id(b ? id(s) : () -> "a");
    }

    Supplier<String> lambdaFirst(boolean b, Supplier<String> s) {
        return id(b ? () -> "a" : id(s));
    }

    Supplier<String> methodRef(boolean b, Supplier<String> s) {
        return id(b ? id(s) : EisopIssue2758::str);
    }

    Supplier<String> methodRefFirst(boolean b, Supplier<String> s) {
        return id(b ? EisopIssue2758::str : id(s));
    }

    Supplier<String> parenthesized(boolean b, Supplier<String> s) {
        return id((b ? (id(s)) : (() -> "a")));
    }

    Supplier<String> nestedConditional(boolean b, boolean c, Supplier<String> s) {
        return id(b ? (c ? id(s) : () -> "b") : () -> "a");
    }

    Supplier<String> nestedInvocations(boolean b, boolean c, Supplier<String> s) {
        return id(id(b ? id(c ? id(id(s)) : () -> "b") : () -> "a"));
    }

    Supplier<Supplier<String>> inLambda(boolean b, Supplier<String> s) {
        return id(() -> id(b ? id(s) : () -> "a"));
    }

    Runnable voidLambda(boolean b, Runnable r) {
        return id(b ? id(r) : () -> {});
    }

    String functionalParameter(boolean b, Supplier<String> s) {
        return get(b ? id(s) : () -> "a");
    }

    void otherContexts(boolean b, Supplier<String> s) {
        Supplier<String> local = id(b ? id(s) : () -> "a");
        take(id(b ? id(s) : () -> "a"));
        Supplier<String> explicit = EisopIssue2758.<Supplier<String>>id(b ? id(s) : () -> "a");
    }

    Supplier<String> resultFromArgument(boolean b) {
        return id(b ? sup("x") : () -> "a");
    }

    Function<Object, String> diamond(boolean b) {
        return id(b ? new Const<>("x") : o -> "a");
    }

    Supplier<String> varargs(boolean b, Supplier<String> s) {
        return id(b ? first(s, s) : () -> "a");
    }

    Function<String, String> implicitParameter(boolean b, Function<String, String> f) {
        return id(b ? id(f) : x -> x);
    }
}
