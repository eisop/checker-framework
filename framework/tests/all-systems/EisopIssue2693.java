// The constraints of an invocation in a lambda that is an argument of an invocation in another
// lambda are part of the inference problem of the outermost invocation. In each method below, R is
// inferred as Baz from the innermost lambda rather than resolved to its bound Bar.

import java.util.function.Function;
import java.util.function.Supplier;

class EisopIssue2693 {
    interface Bar {}

    interface Baz extends Bar {}

    static class Box<R extends Bar> {
        R get() {
            throw new RuntimeException();
        }
    }

    static class Wrap<T> {
        <U> Wrap<U> map(Function<T, U> f) {
            return new Wrap<>();
        }
    }

    static <T> Wrap<T> wrap(Supplier<Wrap<T>> s) {
        return s.get();
    }

    <R extends Bar> Wrap<Box<R>> run(Function<String, Wrap<Box<R>>> f) {
        return new Wrap<>();
    }

    <R extends Bar> Wrap<Box<R>> runSupplier(Supplier<Wrap<Box<R>>> f) {
        return new Wrap<>();
    }

    Wrap<Baz> make() {
        return new Wrap<>();
    }

    Wrap<Baz> methodReference() {
        return run(s -> wrap(() -> make().map(x -> new Box<Baz>()))).map(Box::get);
    }

    Wrap<Baz> lambda() {
        return run(s -> wrap(() -> make().map(x -> new Box<Baz>()))).map(b -> b.get());
    }

    Wrap<Baz> supplier() {
        return runSupplier(() -> wrap(() -> make().map(x -> new Box<Baz>()))).map(Box::get);
    }

    Wrap<Baz> fourLevels() {
        return run(s -> wrap(() -> wrap(() -> make().map(x -> new Box<Baz>())))).map(Box::get);
    }
}
