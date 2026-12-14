// Test case for https://github.com/eisop/checker-framework/issues/2720
// An object under initialization passed through a conditional expression to a constructor.

import org.checkerframework.checker.initialization.qual.UnknownInitialization;

public class EisopIssue2720 {
    static class Bar<T> {
        Bar(@UnknownInitialization Object owner, boolean b) {}
    }

    static class Baz<T> {
        Baz(@UnknownInitialization Bar<T> b) {}
    }

    static class Qux {
        Qux(@UnknownInitialization Object owner) {}
    }

    static void take(Qux q) {}

    Baz<String> assigned;

    EisopIssue2720(boolean b, Bar<String> x) {
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<String>(b ? new Bar<String>(this, true) : x);
    }

    EisopIssue2720(int i, Bar<String> x) {
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<>(i > 0 ? x : new Bar<>(this, true));
    }

    EisopIssue2720(long l, Bar<String> x, Bar<String> y) {
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<String>(l > 0 ? x : (l < -1 ? y : new Bar<String>(this, true)));
    }

    EisopIssue2720(char c, Bar<String> x, Bar<String> y) {
        assigned = new Baz<String>(c > 0 ? x : y);
    }

    EisopIssue2720(short s, Bar<String> x) {
        // :: error: (argument.type.incompatible)
        take(new Qux(s > 0 ? this : x));
        assigned = new Baz<String>(x);
    }
}
