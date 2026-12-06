// The function type of a method reference or lambda whose target type is a wildcard-parameterized
// functional interface keeps the qualifiers of the wildcards in the inferred type argument.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class EisopIssue2762 {
    static class Elem {}

    static List<? extends @Nullable Elem> nullables(Elem e) {
        throw new Error();
    }

    static List<? extends @Nullable Elem> nullables() {
        throw new Error();
    }

    static <T, R> R apply(T t, Function<? super T, ? extends R> f) {
        return f.apply(t);
    }

    static <R> R get(Supplier<? extends R> s) {
        return s.get();
    }

    void methodReferences(Stream<Elem> elems, Elem e) {
        elems.map(EisopIssue2762::nullables);
        apply(e, EisopIssue2762::nullables);
        get(EisopIssue2762::nullables);
        List<? extends @Nullable Elem> l = get(EisopIssue2762::nullables);
    }

    void lambdas(Stream<Elem> elems, Elem e) {
        elems.map(x -> nullables(x));
        apply(e, x -> nullables(x));
        get(() -> nullables());
    }

    void elementsAreNullable(Stream<Elem> elems, Elem e) {
        // :: error: (dereference.of.nullable)
        elems.map(EisopIssue2762::nullables).forEach(l -> l.get(0).toString());
        // :: error: (dereference.of.nullable)
        apply(e, EisopIssue2762::nullables).get(0).toString();
        // :: error: (dereference.of.nullable)
        get(() -> nullables()).get(0).toString();
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        List<? extends Elem> l = get(EisopIssue2762::nullables);
    }
}
