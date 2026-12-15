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

    interface Unbound {
        void run(EisopIssue2524 receiver, String a, @Nullable String b);
    }

    interface Constructor {
        Object make(String a, @Nullable String b);
    }

    static void va(String... xs) {}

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

    TwoNonNull ok = EisopIssue2524::va;
}
