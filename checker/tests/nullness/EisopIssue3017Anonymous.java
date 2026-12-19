// @below-java9-jdk-skip-test

// The inferred type arguments of an anonymous class creation with a diamond are within the bounds
// of the type parameters of the class. javac infers only denotable type arguments for it, but
// these can be type variables whose lower bound is below the lower bound of the type parameter.

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue3017Anonymous {
    static class Box<E extends @Nullable Object> {
        E val;

        Box(E e) {
            val = e;
        }
    }

    static class Clearer<@Nullable A extends @Nullable Object> {
        Clearer(Box<A> b) {
            b.val = null;
        }
    }

    interface Sink<@Nullable A extends @Nullable Object> {}

    <T extends @Nullable Object> void typeVariable(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p) {};
        // :: error: (type.argument.type.incompatible)
        new Clearer<T>(p) {};
    }

    <T extends @Nullable Object> void anInterface() {
        // The declared type argument T is reported, too.
        // :: error: (type.argument.type.incompatible) :: error: (type.argument.type.incompatible)
        Sink<T> s = new Sink<>() {};
    }

    void nullable(Box<@Nullable String> p) {
        new Clearer<>(p) {};
        Sink<@Nullable String> s = new Sink<>() {};
    }
}
