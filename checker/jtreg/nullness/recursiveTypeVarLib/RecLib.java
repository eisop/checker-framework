package recursiveTypeVarLib;

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class RecLib {
    public static class Box<B extends @Nullable Object> {
        public B b;

        public Box(B b) {
            this.b = b;
        }
    }

    public static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        public A first;
        public B second;

        public Pair(A first, B second) {
            this.first = first;
            this.second = second;
        }
    }

    public abstract static class Node<N extends Box<@Nullable N>> {
        public abstract N get();
    }

    public abstract static class Both<T extends Pair<@Nullable T, @NonNull T>> {
        public abstract T get();
    }

    public abstract static class Arr<T extends Box<@Nullable T[]>> {
        public abstract T get();
    }

    public abstract static class Two<T extends Box<@Nullable T>, U extends @NonNull T> {
        public abstract U u();
    }

    public static <M extends Pair<M, @Nullable M>> M meth(M m) {
        return m;
    }
}
