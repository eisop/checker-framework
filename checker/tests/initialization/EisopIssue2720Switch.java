// @below-java14-jdk-skip-test
// Test case for https://github.com/eisop/checker-framework/issues/2720
// An object under initialization passed through a switch expression to a constructor.

import org.checkerframework.checker.initialization.qual.UnknownInitialization;

public class EisopIssue2720Switch {
    static class Bar<T> {
        Bar(@UnknownInitialization Object owner, boolean b) {}
    }

    static class Baz<T> {
        Baz(@UnknownInitialization Bar<T> b) {}
    }

    Baz<String> assigned;

    EisopIssue2720Switch(int k, Bar<String> x) {
        assigned =
                // :: error: (assignment.type.incompatible)
                new Baz<String>(
                        switch (k) {
                            case 1 -> new Bar<String>(this, true);
                            default -> x;
                        });
    }

    EisopIssue2720Switch(long k, Bar<String> x) {
        assigned =
                // :: error: (assignment.type.incompatible)
                new Baz<String>(
                        switch ((int) k) {
                            case 1:
                                yield x;
                            default:
                                {
                                    Bar<String> y = x;
                                    yield new Bar<String>(this, true);
                                }
                        });
    }

    EisopIssue2720Switch(char k, Bar<String> x, Bar<String> y) {
        assigned =
                new Baz<String>(
                        switch (k) {
                            case 'a' -> x;
                            default -> y;
                        });
    }
}
