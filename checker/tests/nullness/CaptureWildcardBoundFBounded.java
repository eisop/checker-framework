// Invocations of F-bounded generic methods whose return type has a wildcard type argument, where
// the capture of that wildcard is inferred from another invocation.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

public class CaptureWildcardBoundFBounded {
    interface Coll<T, A, R> {
        A a();
    }

    static <T extends Comparable<T>>
            Coll<T, ? extends List<@Nullable T>, List<T>> extendsNullable() {
        throw new Error();
    }

    static <T extends Comparable<T>>
            Coll<T, ? extends List<? extends @Nullable T>, List<T>> extendsExtendsNullable() {
        throw new Error();
    }

    static <T extends Comparable<T>> Coll<T, ? super T, List<T>> superT() {
        throw new Error();
    }

    static <X> X id(X x) {
        return x;
    }

    static <U, A, R> A second(Coll<? extends U, A, R> c) {
        throw new Error();
    }

    static <U, A, R> A secondWithFunction(Coll<? extends U, A, R> c, Function<U, ?> f) {
        throw new Error();
    }

    Object identity() {
        return id(extendsNullable());
    }

    void dereference() {
        // :: error: (dereference.of.nullable)
        id(extendsNullable()).a().get(0).toString();
    }

    void dereferenceExtends() {
        // :: error: (dereference.of.nullable)
        id(extendsExtendsNullable()).a().get(0).toString();
    }

    void assignment() {
        Coll<?, ? extends List<? extends @Nullable Object>, ?> c = id(extendsNullable());
        // :: error: (dereference.of.nullable)
        c.a().get(0).toString();
    }

    void argument() {
        Object o = second(extendsNullable());
    }

    void argumentSuper() {
        Object o = second(superT());
    }

    void argumentWithFunction() {
        Object o = secondWithFunction(extendsNullable(), x -> x.toString());
    }

    void argumentSuperWithFunction() {
        Object o = secondWithFunction(superT(), x -> x.toString());
    }

    static <N extends Comparable<N>> List<? super N> listSuper() {
        throw new Error();
    }

    static <L> void take(Collection<? extends L> c) {}

    void superToExtends() {
        take(listSuper());
        Object o = new ArrayList<>(listSuper());
    }
}
