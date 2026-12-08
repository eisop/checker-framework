// The function type of a lambda keeps the qualifiers of a result type that was inferred with a
// captured type variable. The cases without a Nullness error are in
// framework/tests/all-systems/EisopIssue2776.java.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;

public class EisopIssue2776 {
    interface Coll<T, A> {
        T first();
    }

    interface Str<T> {
        <R> Str<R> map(Function<? super T, ? extends R> f);

        T get();
    }

    static Coll<@Nullable String, ?> nullableColl() {
        throw new Error();
    }

    static Coll<String, ?> nonNullColl() {
        throw new Error();
    }

    static List<? extends @Nullable Number> nullableNumbers() {
        throw new Error();
    }

    static List<? extends Number> nonNullNumbers() {
        throw new Error();
    }

    void capturedResult(Str<List<? extends @Nullable Number>> s) {
        s.map(x -> x.get(0));
        s.map(x -> nullableNumbers().get(0));
        // :: error: (dereference.of.nullable)
        s.map(x -> x.get(0)).get().intValue();
        // :: error: (dereference.of.nullable)
        s.map(x -> nullableNumbers().get(0)).get().intValue();
        s.map(x -> nonNullNumbers().get(0)).get().intValue();
    }

    void nullableTypeArgument(Str<String> s) {
        // :: error: (dereference.of.nullable)
        s.map(x -> nullableColl()).get().first().toString();
        // :: error: (dereference.of.nullable)
        s.map(x -> nullableColl()).map(c -> c).get().first().toString();
    }

    void nonNullTypeArgument(Str<String> s) {
        s.map(x -> nonNullColl()).get().first().toString();
        s.map(x -> nonNullColl()).map(c -> c).get().first().toString();
    }

    Str<Coll<String, ?>> wrongTypeArgument(Str<String> s) {
        // :: error: (type.arguments.not.inferred)
        return s.map(x -> nullableColl()).map(c -> c);
    }
}
