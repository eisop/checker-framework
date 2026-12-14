// An inherited member class named through the subclass in the header of the subclass keeps the
// annotations of the superclass in a use of that name in the body of the subclass.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2746Recursive
        extends EisopIssue2746RecursiveBase<@Nullable String, EisopIssue2746Recursive.Inner> {
    void qualified(EisopIssue2746Recursive.Inner i) {
        // :: error: (dereference.of.nullable)
        i.get().length();
    }

    void simple(Inner i) {
        // :: error: (dereference.of.nullable)
        i.get().length();
    }
}

class EisopIssue2746RecursiveNonNull
        extends EisopIssue2746RecursiveBase<@NonNull String, EisopIssue2746RecursiveNonNull.Inner> {
    void qualified(EisopIssue2746RecursiveNonNull.Inner i) {
        i.get().length();
    }

    void simple(Inner i) {
        i.get().length();
    }
}

class EisopIssue2746RecursiveBase<V extends @Nullable Object, Q extends @NonNull Object> {
    class Inner {
        V get() {
            throw new Error();
        }
    }
}
