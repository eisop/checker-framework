// The type of an unchecked invocation is the erasure of its return type, as in javac. The target
// type does not affect the type arguments.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

@SuppressWarnings({"unchecked", "rawtypes"})
public class EisopIssue2721 {
    static <T> T plain(List<T> c) {
        throw new Error();
    }

    static <T> T[] arr(List<T> c) {
        throw new Error();
    }

    static <T> T withArg(List<T> c, Object o) {
        throw new Error();
    }

    static <T extends Comparable<T>> T max(List<T> c) {
        throw new Error();
    }

    static <U> U id(U u) {
        return u;
    }

    static void take(Object o) {}

    @Nullable Object field;

    Object returnPlain(List c) {
        // :: error: (return.type.incompatible)
        return plain(c);
    }

    Object returnExplicit(List c) {
        return EisopIssue2721.<Object>plain(c);
    }

    Object[] returnArray(List c) {
        // :: error: (return.type.incompatible)
        return arr(c);
    }

    void local(List c) {
        @Nullable Object o = plain(c);
        // :: error: (assignment.type.incompatible)
        @NonNull Object nn = plain(c);
    }

    void argument(List c) {
        // :: error: (argument.type.incompatible)
        take(plain(c));
        field = plain(c);
    }

    Object nested(List c) {
        // :: error: (return.type.incompatible)
        return id(plain(c));
    }

    Object argumentsAreChecked(List c) {
        // :: error: (return.type.incompatible)
        // :: error: (argument.type.incompatible)
        return withArg(c, null);
    }

    void boundedTypeVariable(List c) {
        // The erasure of T is its bound, @NonNull Comparable, so no target type is needed.
        Comparable a = max(c);
        @NonNull Object o = max(c);
    }
}
