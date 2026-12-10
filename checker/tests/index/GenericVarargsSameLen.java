// The SameLen Checker converts the expressions of an assignment to strings and parses them again,
// also a call to a variable-arity method whose variable-arity parameter has a type variable as its
// element type.

import java.util.List;

public class GenericVarargsSameLen<E> {
    @SafeVarargs
    static <T> String join(T... a) {
        return "";
    }

    @SafeVarargs
    final <T> String joinInstance(T... a) {
        return "";
    }

    @SafeVarargs
    final String add(E... es) {
        return "";
    }

    static String usage = join("a", "b");

    static String mixed = join("a", 1);

    static String none = join();

    String instance = joinInstance(1, 2);

    static String list(GenericVarargsSameLen<String> g) {
        String s = g.add("a", "b");
        return s;
    }

    static List<String> asList = java.util.Arrays.asList("a", "b");
}
