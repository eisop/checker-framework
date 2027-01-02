// A captured wildcard type argument of the return type of a generic method keeps the bound of the
// wildcard when the invocation is an argument of another generic method.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2740 {
    interface Coll<T, A, R> {}

    interface Str<T> {
        <R, A> A collectA(Coll<? super T, A, R> c);
    }

    static <T> Coll<T, ? extends List<T>, List<T>> toListB() {
        throw new Error();
    }

    static <T> Coll<T, ? super List<T>, List<T>> toListSuper() {
        throw new Error();
    }

    static <K, V> Map.Entry<K, ? extends V> entryF(Supplier<K> k, Function<K, V> v) {
        throw new Error();
    }

    static <T> List<? extends T> ext(T t) {
        throw new Error();
    }

    static <T> List<? super T> sup(T t) {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static @Nullable String orNull() {
        return null;
    }

    Object upper(Str<String> s) {
        return s.collectA(toListB()).get(0).length();
    }

    void upperNullable(Str<@Nullable String> s) {
        // :: error: (dereference.of.nullable)
        s.collectA(toListB()).get(0).length();
    }

    void lower(Str<String> s, List<String> l) {
        Object o = s.collectA(toListSuper());
        id(sup("a")).add("b");
        // :: error: (argument.type.incompatible)
        id(sup("a")).add(null);
        id(sup(orNull())).add(null);
    }

    static <T> List<? super T> same(List<T> l) {
        return l;
    }

    static <A> void addTo(List<? super A> l, A a) {
        l.add(a);
    }

    static <T> Consumer<? super T> consumer(T t) {
        throw new Error();
    }

    static <A> void accept(Consumer<? super A> c, A a) {
        c.accept(a);
    }

    void lowerThroughOtherVariable(List<String> strings) {
        addTo(same(strings), "b");
        // :: error: (argument.type.incompatible)
        addTo(same(strings), null);
        accept(consumer("a"), "b");
        // :: error: (argument.type.incompatible)
        accept(consumer("a"), null);
    }

    int entry() {
        return id(entryF(() -> "a", k -> k.length())).getValue().intValue();
    }

    int entryNullable() {
        // :: error: (dereference.of.nullable)
        return id(entryF(() -> "a", k -> orNull())).getValue().length();
    }

    void ext() {
        id(ext("a")).get(0).length();
        // :: error: (dereference.of.nullable)
        id(ext(orNull())).get(0).length();
        ext("a").get(0).length();
        // :: error: (dereference.of.nullable)
        ext(orNull()).get(0).length();
    }
}
