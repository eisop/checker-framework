// Invocations whose return type has a lower-bounded wildcard type argument, `? super T`, where the
// capture of that wildcard is inferred from another invocation or from a lambda body.

import java.util.List;
import java.util.function.Function;

public class CaptureWildcardBoundSuper {
    interface Coll<T, A, R> {}

    interface Str<T> {
        <R> Str<R> mapColl(Function<? super T, List<R>> f);

        <R> Str<R> mapCollSuper(Function<? super T, Coll<Object, ? super R, List<Object>>> f);
    }

    static <T> List<? super T> listSuper() {
        throw new Error();
    }

    static <T extends Number> List<? super T> listSuperNumber() {
        throw new Error();
    }

    static <T, N extends Number> Coll<T, ? super N, List<T>> collSuperTypeVariable() {
        throw new Error();
    }

    static <T> Coll<T, ? super T, List<T>> collSuper() {
        throw new Error();
    }

    static <T extends Number> Coll<T, ? super T, List<T>> collSuperNumber() {
        throw new Error();
    }

    static <A> A first(List<A> c) {
        throw new Error();
    }

    static <U, A, R> A second(Coll<? extends U, A, R> c) {
        throw new Error();
    }

    static <U, A, R> A secondWithFunction(Coll<? extends U, A, R> c, Function<U, ?> f) {
        throw new Error();
    }

    Object lambdaList(Str<String> s) {
        return s.mapColl(x -> listSuper());
    }

    Object lambdaListNumber(Str<String> s) {
        return s.mapColl(x -> listSuperNumber());
    }

    Object lambdaColl(Str<String> s) {
        return s.mapCollSuper(x -> collSuperTypeVariable());
    }

    void argumentList() {
        Object o = first(listSuperNumber());
    }

    void argumentColl() {
        Object o = second(collSuperNumber());
    }

    void argumentCollWithFunction() {
        Object o = secondWithFunction(collSuper(), x -> "");
    }
}
