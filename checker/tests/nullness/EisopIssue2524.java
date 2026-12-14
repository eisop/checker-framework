// A method reference to a varargs method whose expanded varargs parameter is incompatible with a
// parameter of the function type, at an index past the declared parameters.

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

    static void va(String... xs) {}

    static void first(String f, String... xs) {}

    // :: error: (methodref.param.invalid)
    TwoNullable t = EisopIssue2524::va;

    // :: error: (methodref.param.invalid)
    Three three = EisopIssue2524::first;

    TwoNonNull ok = EisopIssue2524::va;
}
