// Type argument inference for a lambda or method reference that returns a nested upper-bounded
// wildcard, where the type argument is the capture of a lower-bounded wildcard.

import java.io.Serializable;
import java.util.function.Function;

public class EisopIssue2875 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    interface Box<T> {
        T get();
    }

    static <B> Box<? extends Box<? extends B>> extBox2(Cell<B> c) {
        throw new Error();
    }

    static <B> Function<Function<Cell<B>, Box<? extends Box<? extends B>>>, Cell<B>> storeExt2(
            Cell<B> c) {
        return f -> c;
    }

    static void m(Cell<? super Integer> c) {
        storeExt2(c).apply(x -> extBox2(x));
    }

    static void methodReference(Cell<? super Integer> c) {
        storeExt2(c).apply(EisopIssue2875::extBox2);
    }

    static <Q> void typeVariable(Cell<? super Q> c) {
        storeExt2(c).apply(x -> extBox2(x));
    }

    // The capture of "? extends B" has the bound of the type parameter as another upper bound.
    interface SerializableBox<T extends Serializable> {
        T get();
    }

    interface ComparableBox<T extends Comparable<T>> {
        T get();
    }

    static <B> Box<? extends SerializableBox<? extends B>> extSerializable(Cell<B> c) {
        throw new Error();
    }

    static <B>
            Function<Function<Cell<B>, Box<? extends SerializableBox<? extends B>>>, Cell<B>>
                    storeSerializable(Cell<B> c) {
        return f -> c;
    }

    static <B> Box<? extends ComparableBox<? extends B>> extComparable(Cell<B> c) {
        throw new Error();
    }

    static <B>
            Function<Function<Cell<B>, Box<? extends ComparableBox<? extends B>>>, Cell<B>>
                    storeComparable(Cell<B> c) {
        return f -> c;
    }

    static void boundedTypeParameter(Cell<? super Integer> c) {
        storeSerializable(c).apply(x -> extSerializable(x));
        storeComparable(c).apply(x -> extComparable(x));
    }

    // The bound of the type parameter, Serializable, is a subtype of the lower bound of the
    // capture.
    static void boundedTypeParameterSuperBound(Cell<? super Serializable> c) {
        storeSerializable(c).apply(x -> extSerializable(x));
    }

    // A type variable without a lower bound: the capture of "? extends B" for a type parameter with
    // a bound has an intersection as its upper bound.
    static <Q> void ordinaryTypeVariable(Cell<Q> c) {
        storeExt2(c).apply(x -> extBox2(x));
        storeSerializable(c).apply(x -> extSerializable(x));
        storeComparable(c).apply(x -> extComparable(x));
        storeSerializable(c).apply(EisopIssue2875::extSerializable);
    }
}
