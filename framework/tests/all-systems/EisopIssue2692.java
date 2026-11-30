// A wildcard type argument nested in the type of a method argument, or in its array component
// type, is not captured during type argument inference. Capturing it inferred a capture variable
// instead of V for T in combine and combineArray, and comparing that capture variable with V
// crashed. The ? super and invariant shapes reduce without that capture.

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

class EisopIssue2692 {
    static class Bar<T> {}

    static <T> Bar<List<T>> combine(Iterable<? extends Bar<? extends T>> xs) {
        return new Bar<>();
    }

    static <T> Bar<List<T>> combineSuper(Iterable<? extends Bar<? super T>> xs) {
        return new Bar<>();
    }

    static <T> Bar<List<T>> combineList(List<Bar<? extends T>> xs) {
        return new Bar<>();
    }

    static <T> Bar<List<T>> combineArray(Bar<? extends T>[] xs) {
        return new Bar<>();
    }

    static <T> void onResult(Bar<T> b, Consumer<? super T> c) {}

    static <V> void extendsBound(Consumer<List<V>> sink) {
        List<Bar<? extends V>> list = new ArrayList<>();
        onResult(combine(list), values -> sink.accept(values));
        Bar<List<V>> r = combine(list);
    }

    static <V> void superBound(Consumer<List<V>> sink) {
        List<Bar<? super V>> list = new ArrayList<>();
        onResult(combineSuper(list), values -> sink.accept(values));
        Bar<List<V>> r = combineSuper(list);
    }

    static <V> void invariant(Consumer<List<V>> sink) {
        List<Bar<? extends V>> list = new ArrayList<>();
        onResult(combineList(list), values -> sink.accept(values));
    }

    static <V> void arrayComponent(Consumer<List<V>> sink, Bar<? extends V>[] array) {
        onResult(combineArray(array), values -> sink.accept(values));
        Bar<List<V>> r = combineArray(array);
    }
}
