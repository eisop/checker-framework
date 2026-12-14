import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

// An annotation on a use of a type variable in the bound of a type parameter, as @Nullable T in
// U extends Pair<T, @Nullable T>, does not apply to the other uses of the type variable when U is
// used without substitution: a field or method of the declaring class.
class EisopIssue2911Members {
    static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    abstract static class Second<T extends Object, U extends Pair<T, @Nullable T>> {
        U f;

        Second(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            p.first.hashCode();
            // :: error: (dereference.of.nullable)
            p.second.hashCode();
            f.first.hashCode();
            // :: error: (dereference.of.nullable)
            f.second.hashCode();
            get().first.hashCode();
            // :: error: (dereference.of.nullable)
            get().second.hashCode();
        }
    }

    abstract static class First<T extends Object, U extends Pair<@Nullable T, T>> {
        U f;

        First(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            // :: error: (dereference.of.nullable)
            p.first.hashCode();
            p.second.hashCode();
            // :: error: (dereference.of.nullable)
            f.first.hashCode();
            f.second.hashCode();
            // :: error: (dereference.of.nullable)
            get().first.hashCode();
            get().second.hashCode();
        }
    }

    abstract static class NonNullFirst<T extends @Nullable Object, U extends Pair<@NonNull T, T>> {
        U f;

        NonNullFirst(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            p.first.hashCode();
            // :: error: (dereference.of.nullable)
            p.second.hashCode();
            f.first.hashCode();
            // :: error: (dereference.of.nullable)
            f.second.hashCode();
            get().first.hashCode();
            // :: error: (dereference.of.nullable)
            get().second.hashCode();
        }
    }

    abstract static class NonNullSecond<T extends @Nullable Object, U extends Pair<T, @NonNull T>> {
        U f;

        NonNullSecond(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            // :: error: (dereference.of.nullable)
            p.first.hashCode();
            p.second.hashCode();
            // :: error: (dereference.of.nullable)
            f.first.hashCode();
            f.second.hashCode();
            // :: error: (dereference.of.nullable)
            get().first.hashCode();
            get().second.hashCode();
        }
    }
}
