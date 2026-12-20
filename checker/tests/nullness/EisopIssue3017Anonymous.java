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

    static class GenericConstructor<@Nullable A extends @Nullable Object> {
        <B> GenericConstructor(Box<A> b, B other) {}
    }

    static class Dependent<A extends @Nullable Object, B extends A> {
        Dependent(Box<A> a, Box<B> b) {}
    }

    interface Sink<@Nullable A extends @Nullable Object> {}

    <T extends @Nullable Object> void typeVariable(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p) {};
        // :: error: (type.argument.type.incompatible)
        new Clearer<T>(p) {};
    }

    <T extends @Nullable Object> void genericConstructor(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new GenericConstructor<>(p, "") {};
    }

    <T extends @Nullable Object, S extends T> void dependent(Box<T> p, Box<S> q) {
        new Dependent<>(p, q) {};
    }

    <T extends @Nullable Object> void anInterface() {
        // The declared type argument T is reported, too.
        // :: error: (type.argument.type.incompatible) :: error: (type.argument.type.incompatible)
        Sink<T> s = new Sink<>() {};
    }

    void nullable(Box<@Nullable String> p) {
        new Clearer<>(p) {};
        new GenericConstructor<>(p, "") {};
        Sink<@Nullable String> s = new Sink<>() {};
    }
}
