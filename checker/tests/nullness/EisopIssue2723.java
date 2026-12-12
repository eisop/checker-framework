// An annotation on one use of a type variable in the bound of another type parameter applies to
// that use only, not to the other uses or to the bound of the type variable.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2723 {
    static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        final A first;
        final B second;

        Pair(A first, B second) {
            this.first = first;
            this.second = second;
        }
    }

    static class Reader<T extends Object, U extends Pair<T, @Nullable T>> {
        int hash(U pair) {
            return pair.first.hashCode();
        }

        int hashSecond(U pair) {
            // :: error: (dereference.of.nullable)
            return pair.second.hashCode();
        }

        T notNull(T t) {
            t.hashCode();
            return t;
        }
    }

    static void wrong() {
        Pair<@Nullable String, @Nullable String> pair =
                new Pair<@Nullable String, @Nullable String>(null, null);
        // :: error: (type.argument.type.incompatible)
        new Reader<String, Pair<@Nullable String, @Nullable String>>().hash(pair);
    }

    static void correct() {
        Pair<String, @Nullable String> pair = new Pair<String, @Nullable String>("a", null);
        new Reader<String, Pair<String, @Nullable String>>().hash(pair);
    }

    static class NonNullPair<A extends Object, B extends @Nullable Object> {}

    static class Holder<T extends Object, U extends NonNullPair<T, @Nullable T>> {}

    static <T extends Object, U extends Pair<@Nullable T, T>> void method(U pair, T t) {
        pair.second.hashCode();
        // :: error: (dereference.of.nullable)
        pair.first.hashCode();
    }

    // An inner class with a type parameter bounded by uses of a type variable of the outer class.
    static class Outer<T extends Object> {
        class Inner<U extends Pair<T, @Nullable T>> {
            int hashFirst(U u) {
                return u.first.hashCode();
            }
        }

        void use(Inner<Pair<T, @Nullable T>> ok) {}
    }
}
