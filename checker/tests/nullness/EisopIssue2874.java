// A constructor reference to a generic class without type arguments, as NullBoxImpl::new, is
// checked with the type arguments that are inferred for it, as for a diamond; its result was the
// raw type, whose type arguments are not checked.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public class EisopIssue2874 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }
    }

    interface Box<T> {
        T get();
    }

    static class NullBoxImpl<T> implements Box<@Nullable T> {
        NullBoxImpl(Cell<T> c) {}

        NullBoxImpl() {}

        public @Nullable T get() {
            return null;
        }
    }

    static class BoxImpl<T> implements Box<T> {
        BoxImpl(Cell<T> c) {}

        public T get() {
            throw new Error();
        }
    }

    // Must be rejected: the result is a Box<@Nullable Integer>, whose get() returns null.
    void rejected() {
        // :: error: (methodref.return.invalid)
        Function<Cell<Integer>, Box<Integer>> f1 = NullBoxImpl::new;
        // :: error: (methodref.return.invalid)
        Supplier<Box<Integer>> f2 = NullBoxImpl::new;
        // :: error: (methodref.return.invalid)
        Function<Cell<Integer>, Box<Integer>> f3 = NullBoxImpl<Integer>::new;
    }

    // Must remain accepted.
    void accepted() {
        Function<Cell<Integer>, Box<@Nullable Integer>> f1 = NullBoxImpl::new;
        Supplier<Box<@Nullable Integer>> f2 = NullBoxImpl::new;
        Function<Cell<Integer>, Box<Integer>> f3 = BoxImpl::new;
        Supplier<List<String>> f4 = ArrayList::new;
        Function<Integer, List<String>> f5 = ArrayList::new;
    }
}
