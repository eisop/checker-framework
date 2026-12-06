// A lambda body that returns an invocation whose return type has a wildcard type argument, inferred
// against a target that contains the capture of that return type.

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2743 {
    interface Coll<T, A, R> {}

    interface Box<T> {}

    interface Str<T> {
        <R> Str<R> map(Function<? super T, ? extends R> f);

        <R> Str<R> mapExact(Function<T, R> f);

        <R> Str<R> mapBoxSuper(Function<? super T, ? extends Box<? super R>> f);

        <R> Str<R> mapCollSuper(Function<? super T, Coll<Object, ? super R, List<Object>>> f);
    }

    static <T> Coll<T, ?, List<T>> toList() {
        throw new Error();
    }

    static <T> Coll<T, ? extends Number, List<T>> toListExtends() {
        throw new Error();
    }

    static <T> Coll<T, ? super Integer, List<T>> toListSuper() {
        throw new Error();
    }

    static <T> Box<? extends T> box() {
        throw new Error();
    }

    static <T> Box<?> anyBox() {
        throw new Error();
    }

    static <T> List<Box<?>> boxes() {
        throw new Error();
    }

    static <R> R id(R r) {
        return r;
    }

    static Coll<Object, ?, List<Object>> toListOf(String s) {
        return toList();
    }

    static <T, K> Coll<T, ?, Map<K, List<T>>> gb(Function<? super T, ? extends K> f) {
        throw new Error();
    }

    static <R> R sup(Supplier<? extends R> f) {
        throw new Error();
    }

    Object wildcardFunction(Str<String> s) {
        return s.map(x -> toList());
    }

    Object block(Str<String> s) {
        return s.map(x -> {
            return toList();
        });
    }

    Object exact(Str<String> s) {
        return s.mapExact(x -> toList());
    }

    Object upperBounded(Str<String> s) {
        return s.map(x -> toListExtends());
    }

    Object lowerBounded(Str<String> s) {
        return s.map(x -> toListSuper());
    }

    Object typeVariableBound(Str<String> s) {
        return s.map(x -> box());
    }

    Object lowerBoundBox(Str<String> s) {
        return s.mapBoxSuper(x -> box());
    }

    Object lowerBoundColl(Str<String> s) {
        return s.mapCollSuper(x -> toList());
    }

    Object lambdaInLambda(Str<String> s) {
        return s.map(x -> s.map(y -> toList()));
    }

    Object unboundedBox(Str<String> s) {
        return s.map(x -> anyBox());
    }

    Object wildcardTypeArgument(Str<String> s) {
        return s.map(x -> boxes());
    }

    Object nestedInvocation(Str<String> s) {
        return s.map(x -> id(toList()));
    }

    Object conditional(Str<String> s, boolean b) {
        return s.map(x -> b ? toList() : toList());
    }

    Object methodReference(Str<String> s) {
        return s.map(EisopIssue2743::toListOf);
    }

    Object nested(Str<String> ss) {
        return ss.map(x -> gb((String e) -> e));
    }

    Object supplier() {
        return sup(() -> toList());
    }

    Str<Coll<Object, ?, List<Object>>> withTarget(Str<String> s) {
        return s.map(x -> toList());
    }

    void variable(Str<String> s) {
        Function<String, Coll<Object, ?, List<Object>>> f = x -> toList();
        s.map(f);
    }
}
