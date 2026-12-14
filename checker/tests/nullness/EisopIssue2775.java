// The type argument that is inferred for the capture of a bounded wildcard has the bound of the
// wildcard, with its qualifier. The cases without a Nullness error are in
// framework/tests/all-systems/EisopIssue2775.java.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class EisopIssue2775 {
    interface Box<T> {
        T get();
    }

    interface Str<T> {
        <R> Str<R> map(Function<? super T, ? extends R> f);

        <R> Str<R> mapBoxSuper(Function<? super T, Box<? super R>> f);

        T get();
    }

    static Box<? extends Number> numberBox() {
        throw new Error();
    }

    static Box<? extends @Nullable Number> nullableNumberBox() {
        throw new Error();
    }

    void nonNullBound(Str<String> s) {
        s.map(x -> numberBox()).get().get().intValue();
        s.mapBoxSuper(x -> numberBox()).get().intValue();
    }

    void nullableBound(Str<String> s) {
        // :: error: (dereference.of.nullable)
        s.map(x -> nullableNumberBox()).get().get().intValue();
        // :: error: (dereference.of.nullable)
        s.mapBoxSuper(x -> nullableNumberBox()).get().intValue();
    }
}
