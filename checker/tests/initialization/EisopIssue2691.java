// @below-java9-jdk-skip-test
// Test case for https://github.com/eisop/checker-framework/issues/2691
// An anonymous class created with a diamond as the argument of a constructor invocation whose type
// arguments are inferred together with it.

import org.checkerframework.checker.initialization.qual.UnknownInitialization;

import java.util.function.Supplier;

public class EisopIssue2691 {
    static class Bar<T> {
        Bar() {}

        Bar(T t) {}

        Bar(@UnknownInitialization Object owner, boolean b) {}
    }

    static class Baz<T> {
        Baz(@UnknownInitialization Bar<T> b) {}
    }

    static <T> Baz<T> make(Bar<T> b) {
        return new Baz<>(b);
    }

    static final Baz<String> STATIC_FIELD = new Baz<>(new Bar<>() {});

    final Baz<String> instanceField = new Baz<>(new Bar<>() {});

    final Baz<String> withArgument = new Baz<>(new Bar<>("x") {});

    final Baz<String> parenthesized = new Baz<>((new Bar<>() {}));

    final Baz<String> anonymousOuter = new Baz<>(new Bar<>() {}) {};

    final Baz<Baz<String>> nested = new Baz<>(new Bar<>(new Baz<>(new Bar<>() {}) {}) {});

    final Baz<String> viaMethod = make(new Bar<>() {});

    class Inner {
        final Baz<String> innerField = new Baz<>(new Bar<>() {});
    }

    Baz<Object> assigned;

    EisopIssue2691() {
        assigned = new Baz<>(new Bar<>() {});
    }

    EisopIssue2691(int i) {
        // The anonymous class creation is under initialization because its argument is, and so is
        // the outer creation.
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<>(new Bar<>(this, true) {});
    }

    EisopIssue2691(boolean b) {
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<>(new Bar<>(new Bar<>(this, true) {}, true) {});
    }

    EisopIssue2691(long l) {
        // A class instance creation with a diamond that is not anonymous is a poly expression.
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<>(new Bar<>(this, true));
    }

    EisopIssue2691(char c) {
        // :: error: (assignment.type.incompatible)
        assigned = new Baz<>((new Bar<>(new Bar<>(this, true), true)));
    }

    void method() {
        Baz<String> local = new Baz<>(new Bar<>() {});
        Supplier<Baz<String>> s = () -> new Baz<>(new Bar<>() {});
        Object o = new Baz<>(new Bar<>() {});
    }
}
