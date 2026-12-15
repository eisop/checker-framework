// A method reference to a varargs method whose expanded varargs parameter is incompatible with a
// parameter of the function type, at an index past the declared parameters.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2524 {
    interface TwoNullable {
        void run(String a, @Nullable String b);
    }

    interface Three {
        void run(String a, String b, @Nullable String c);
    }

    interface TwoNonNull {
        void run(String a, String b);
    }

    interface Unbound {
        void run(EisopIssue2524 receiver, String a, @Nullable String b);
    }

    interface Constructor {
        Object make(String a, @Nullable String b);
    }

    interface NullableResult {
        @NonNull String get(String a, @Nullable String b);
    }

    static void va(String... xs) {}

    static void nullableArray(String @Nullable ... xs) {}

    static void nonNullElements(@NonNull String... xs) {}

    static void nullableElements(@Nullable String... xs) {}

    static @Nullable String nullableReturn(String... xs) {
        return null;
    }

    void instance(String... xs) {}

    EisopIssue2524(String... xs) {}

    static void first(String f, String... xs) {}

    // :: error: (methodref.param.invalid)
    TwoNullable t = EisopIssue2524::va;

    // :: error: (methodref.param.invalid)
    Three three = EisopIssue2524::first;

    // :: error: (methodref.param.invalid)
    Unbound unbound = EisopIssue2524::instance;

    // :: error: (methodref.param.invalid)
    Constructor constructor = EisopIssue2524::new;

    // :: error: (methodref.param.invalid)
    TwoNullable nullableArrayRef = EisopIssue2524::nullableArray;

    // :: error: (methodref.param.invalid)
    TwoNullable nonNullElementsRef = EisopIssue2524::nonNullElements;

    // :: error: (methodref.param.invalid) :: error: (methodref.return.invalid)
    NullableResult nullableReturnRef = EisopIssue2524::nullableReturn;

    TwoNullable nullableElementsRef = EisopIssue2524::nullableElements;

    TwoNonNull ok = EisopIssue2524::va;
}
