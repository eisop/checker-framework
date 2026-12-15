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

    interface NullableIntegers {
        void run(@Nullable Integer a, @Nullable Integer b);
    }

    interface NullableArray {
        void run(String @Nullable [] a);
    }

    interface NullableArrayElements {
        void run(@Nullable String[] a);
    }

    static void va(String... xs) {}

    static void nullableArray(String @Nullable ... xs) {}

    static void nonNullElements(@NonNull String... xs) {}

    static void nullableElements(@Nullable String... xs) {}

    static @Nullable String nullableReturn(String... xs) {
        return null;
    }

    @SafeVarargs
    static <T> void generic(T... xs) {}

    static void ints(int... xs) {}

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

    TwoNullable genericRef = EisopIssue2524::generic;

    // An expanded int varargs parameter unboxes a @Nullable Integer.
    // :: error: (methodref.param.invalid)
    NullableIntegers intsRef = EisopIssue2524::ints;

    // A function type with an array parameter does not expand the varargs parameter.
    // :: error: (methodref.param.invalid)
    NullableArray arrayRef = EisopIssue2524::va;

    // :: error: (methodref.param.invalid)
    NullableArrayElements arrayElementsRef = EisopIssue2524::va;

    TwoNonNull ok = EisopIssue2524::va;
}
