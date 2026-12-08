// The receiver of an unbound method reference is a subtype of the reference type as written,
// including its wildcards.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class EisopIssue2805 {
    static class FB<T extends Comparable<T>> {
        T top() {
            throw new Error();
        }
    }

    static class Box<T extends @Nullable Object> {
        T get() {
            throw new Error();
        }
    }

    static <A extends @Nullable Object, R extends @Nullable Object> R app(A a, Function<A, R> f) {
        throw new Error();
    }

    Object fBounded(FB<?> fb) {
        return app(fb, FB<?>::top);
    }

    Object nonNull(Box<? extends String> b) {
        return app(b, Box<? extends String>::get);
    }

    Object nullable(Box<? extends @Nullable String> b) {
        // :: error: (return.type.incompatible) :: error: (type.arguments.not.inferred)
        return app(b, Box<? extends @Nullable String>::get);
    }

    <E extends Comparable<E>> Object fBoundedTypeVariable(FB<? extends E> fb) {
        return app(fb, FB<? extends E>::top);
    }

    Iterator<?> collectionOfAny(List<Integer> li) {
        return app(li, Collection<?>::iterator);
    }

    void entryKey(Map<String, ? extends Number> m) {
        m.entrySet().stream().sorted(Comparator.comparing(Map.Entry<String, ?>::getKey));
    }
}
