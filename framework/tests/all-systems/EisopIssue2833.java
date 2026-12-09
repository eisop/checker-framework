import java.io.Serializable;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

@SuppressWarnings("all") // Just check for crashes.
public class EisopIssue2833 {
    static class Cell<B> {
        B b;

        Cell(B b) {
            this.b = b;
        }

        Cell(Cell<B> other) {
            this.b = other.b;
        }

        B value() {
            return b;
        }

        <C> C pick(Cell<C> c) {
            return c.b;
        }

        static <B> Cell<B> copy(Cell<B> c) {
            return c;
        }
    }

    static <B> B staticValue(Cell<B> c) {
        return c.b;
    }

    static <B> B first(List<Cell<B>> cs) {
        return cs.get(0).b;
    }

    static <B> Function<Function<Cell<B>, B>, Cell<B>> store(Cell<B> c) {
        throw new Error();
    }

    static <B> Function<Function<Cell<B>, Cell<B>>, Cell<B>> storeCell(Cell<B> c) {
        throw new Error();
    }

    static <B> Function<Function<List<Cell<B>>, B>, Cell<B>> storeList(Cell<B> c) {
        throw new Error();
    }

    static <B> B supply(Supplier<B> s) {
        return s.get();
    }

    static void captureSuper(Cell<? super Integer> cs, Cell<String> other) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        store(cs).apply(Cell::value);
        store(cs).apply(c -> c.value());
        store(cs).apply(other::pick);
        store(cs).apply(c -> other.pick(c));
        storeCell(cs).apply(Cell::copy);
        storeCell(cs).apply(c -> Cell.copy(c));
        storeCell(cs).apply(Cell::new);
        storeCell(cs).apply(c -> new Cell<>(c));
        storeList(cs).apply(EisopIssue2833::first);
        storeList(cs).apply(l -> first(l));
        Object o = supply(cs::value);
    }

    static void captureExtends(Cell<? extends Integer> cs, Cell<String> other) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        store(cs).apply(Cell::value);
        store(cs).apply(other::pick);
        storeCell(cs).apply(Cell::copy);
        storeCell(cs).apply(Cell::new);
        storeList(cs).apply(EisopIssue2833::first);
    }

    static void captureUnbounded(Cell<?> cs, Cell<String> other) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        store(cs).apply(Cell::value);
        store(cs).apply(other::pick);
        storeCell(cs).apply(Cell::copy);
        storeCell(cs).apply(Cell::new);
        storeList(cs).apply(EisopIssue2833::first);
    }

    static void captureNested(Cell<? super List<? super Integer>> cs, Cell<String> other) {
        store(cs).apply(EisopIssue2833::staticValue);
        store(cs).apply(c -> staticValue(c));
        store(cs).apply(Cell::value);
        store(cs).apply(other::pick);
        storeCell(cs).apply(Cell::copy);
        storeCell(cs).apply(Cell::new);
        storeList(cs).apply(EisopIssue2833::first);
    }

    // The greatest lower bound of a captured type variable with a lower bound and a class.

    static class AClass implements Serializable {}

    interface Other {}

    static <T extends Serializable> T serializable(Class<? super T> e) {
        throw new Error();
    }

    static <T extends AClass> T aClass(Class<? super T> e) {
        throw new Error();
    }

    static <T extends AClass & Other> T both(Class<? super T> e) {
        throw new Error();
    }

    static <T extends Serializable & Other> T interfaces(Class<? super T> e) {
        throw new Error();
    }

    static <T extends Number> T number(Class<? super T> e) {
        throw new Error();
    }

    static <T extends Comparable<T>> T comparable(Class<? super T> e) {
        throw new Error();
    }

    static <T> T unbounded(Class<? super T> e) {
        throw new Error();
    }

    static <T extends AClass> void typeVariable(Class<? super T> x) {
        AClass a = serializable(x);
        Serializable s = aClass(x);
        Object o = serializable(x);
        AClass a2 = unbounded(x);
        Object o2 = unbounded(x);
        unbounded(x);
        serializable(x);
        aClass(x);
    }

    static <T extends AClass & Other> void intersection(Class<? super T> x) {
        AClass a = both(x);
        Other o = both(x);
        AClass a2 = interfaces(x);
        both(x);
        interfaces(x);
    }

    static void declared(Class<? super Integer> x) {
        Number n = number(x);
        Integer i = number(x);
        Object o = number(x);
        Number n3 = serializable(x);
        Serializable s = number(x);
        Comparable<Integer> c = number(x);
        number(x);
    }
}
