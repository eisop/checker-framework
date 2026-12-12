// An inherited member class named by its simple name in a subclass that gives the type variable of
// the declaring class a qualifier, as Inner in a class that extends EisopIssue2745<@Nullable T>,
// has that qualifier on the enclosing type argument, in the method body and in the signature.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2745<T extends @Nullable Object> {
    class Inner {
        void set(T value) {}

        T get() {
            throw new RuntimeException();
        }
    }

    class NullableSub extends EisopIssue2745<@Nullable T> {
        void call(EisopIssue2745<@Nullable T>.Inner inner) {
            inheritedName(inner);
        }

        void inheritedName(Inner inner) {
            inner.set(null);
        }

        void explicitName(EisopIssue2745<@Nullable T>.Inner inner) {
            inner.set(null);
        }
    }

    class NonNullSub extends EisopIssue2745<@NonNull T> {
        void call(EisopIssue2745<@NonNull T>.Inner inner) {
            safe(inner);
        }

        void safe(Inner inner) {
            inner.get().toString();
        }

        void explicitSafe(EisopIssue2745<@NonNull T>.Inner inner) {
            inner.get().toString();
        }

        void rejectsNull(Inner inner) {
            // :: error: (argument.type.incompatible)
            inner.set(null);
        }
    }

    void inDeclaringClass(Inner inner, T value) {
        inner.set(value);
        // :: error: (argument.type.incompatible)
        inner.set(null);
    }
}
