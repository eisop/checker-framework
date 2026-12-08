// The function type of a method reference whose target type is a wildcard-parameterized functional
// interface keeps the qualifiers of the wildcards in the inferred type argument.  The lambdas are
// for comparison.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class EisopIssue2762 {
    static class Elem {}

    static List<? extends @Nullable Elem> nullables(Elem e) {
        throw new Error();
    }

    static List<? extends @Nullable Elem> nullables() {
        throw new Error();
    }

    static List<? super Elem> supers() {
        throw new Error();
    }

    static List<? extends List<? extends @Nullable Elem>> nested() {
        throw new Error();
    }

    static Map<? extends @Nullable Elem, ? super Elem> map() {
        throw new Error();
    }

    static <T, R> R apply(T t, Function<? super T, ? extends R> f) {
        return f.apply(t);
    }

    static <R> R get(Supplier<? extends R> s) {
        return s.get();
    }

    static <T> void consumeFirst(Consumer<? extends T> c, Supplier<? extends T> s) {}

    static <T> void supplyFirst(Supplier<? extends T> s, Consumer<? extends T> c) {}

    void methodReferences(Stream<Elem> elems, Elem e) {
        elems.map(EisopIssue2762::nullables);
        apply(e, EisopIssue2762::nullables);
        get(EisopIssue2762::nullables);
        List<? extends @Nullable Elem> l = get(EisopIssue2762::nullables);
        List<? extends @Nullable Object> o = get(EisopIssue2762::nullables);
        List<? extends List<? extends @Nullable Elem>> n = get(EisopIssue2762::nested);
        Map<? extends @Nullable Elem, ? super Elem> m = get(EisopIssue2762::map);
        List<? super Elem> s = get(EisopIssue2762::supers);
    }

    void streams(Stream<Elem> elems, Optional<Elem> opt) {
        opt.map(EisopIssue2762::nullables);
        List<List<? extends @Nullable Elem>> l =
                elems.map(EisopIssue2762::nullables).collect(Collectors.toList());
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

    void lambdaParameters() {
        // :: error: (dereference.of.nullable)
        consumeFirst(l -> l.get(0).toString(), EisopIssue2762::nullables);
        // :: error: (dereference.of.nullable)
        supplyFirst(EisopIssue2762::nullables, l -> l.get(0).toString());
    }

    void stillErrors() {
        // :: error: (dereference.of.nullable)
        get(EisopIssue2762::nested).get(0).get(0).toString();
        // :: error: (argument.type.incompatible)
        get(EisopIssue2762::supers).add(null);
        // :: error: (methodref.return.invalid)
        Supplier<? extends List<? extends Elem>> s = EisopIssue2762::nullables;
    }
}
