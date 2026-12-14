// A lambda or method reference whose function type has a result type that was inferred with a
// captured type variable.

import java.util.List;
import java.util.function.Function;

public class EisopIssue2776 {
    interface Coll<T, A, R> {}

    interface Pair<A, B> {}

    class Outer<X> {
        class Inner {}
    }

    interface Str<T> {
        <R> Str<R> map(Function<? super T, ? extends R> f);
    }

    static <T> Coll<T, ?, List<T>> toList() {
        throw new Error();
    }

    static <T> Coll<T, ?, List<T>> toListFrom(String s) {
        throw new Error();
    }

    static <T> List<Coll<T, ?, List<T>>> toLists() {
        throw new Error();
    }

    static <T> Coll<T, ?, List<T>>[] toArray() {
        throw new Error();
    }

    static <U> List<Pair<U, ?>> wrapWildcard(U u) {
        throw new Error();
    }

    static <U> List<Pair<U, ? super Integer>> wrapSuper(U u) {
        throw new Error();
    }

    <U> Outer<U>.Inner inner(U u) {
        throw new Error();
    }

    Object chain(Str<String> s) {
        return s.map(x -> toList()).map(c -> c);
    }

    Object chainBlock(Str<String> s) {
        return s.map(x -> toList())
                .map(c -> {
                    return c;
                });
    }

    Object chainTwice(Str<String> s) {
        return s.map(x -> toList()).map(c -> c).map(c -> c);
    }

    Object chainNested(Str<String> s) {
        return s.map(x -> toLists()).map(c -> c);
    }

    Object chainArray(Str<String> s) {
        return s.map(x -> toArray()).map(c -> c);
    }

    Object chainNextToWildcard(Str<String> s) {
        return s.map(x -> wrapWildcard(toList())).map(c -> c);
    }

    Object chainNextToSuperWildcard(Str<String> s) {
        return s.map(x -> wrapSuper(toList())).map(c -> c);
    }

    Object chainEnclosingType(Str<String> s) {
        return s.map(x -> inner(toList())).map(c -> c);
    }

    Object genericMethodReference(Str<String> s) {
        return s.map(EisopIssue2776::toListFrom);
    }

    Object chainMethodReference(Str<String> s) {
        return s.map(EisopIssue2776::toListFrom).map(c -> c);
    }
}
