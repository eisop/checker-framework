import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

// An annotation on a use of a type variable in the bound of a type parameter, as @Untainted T in
// U extends Pair<T, @Untainted T>, does not apply to the other uses of the type variable when U is
// used without substitution: a field or method of the declaring class.
class EisopIssue2911Members {
    static class Pair<A, B> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    abstract static class Second<T, U extends Pair<T, @Untainted T>> {
        U f;

        Second(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            // :: error: (assignment.type.incompatible)
            @Untainted Object o1 = p.first;
            @Untainted Object o2 = p.second;
            // :: error: (assignment.type.incompatible)
            @Untainted Object o3 = f.first;
            @Untainted Object o4 = f.second;
            // :: error: (assignment.type.incompatible)
            @Untainted Object o5 = get().first;
            @Untainted Object o6 = get().second;
        }
    }

    abstract static class First<T extends @Untainted Object, U extends Pair<@Tainted T, T>> {
        U f;

        First(U u) {
            f = u;
        }

        abstract U get();

        void m(U p) {
            // :: error: (assignment.type.incompatible)
            @Untainted Object o1 = p.first;
            @Untainted Object o2 = p.second;
            // :: error: (assignment.type.incompatible)
            @Untainted Object o3 = f.first;
            @Untainted Object o4 = f.second;
            // :: error: (assignment.type.incompatible)
            @Untainted Object o5 = get().first;
            @Untainted Object o6 = get().second;
        }
    }
}
