// @below-java9-jdk-skip-test

// The inferred type arguments of a diamond and of a constructor reference are not checked for a
// class whose uses are skipped, as for written type arguments.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

class SkipUsesDiamond {
    static class Box<E extends @Nullable Object> {}

    static class SkipMeClearer<@Nullable A extends @Nullable Object> {
        SkipMeClearer(Box<A> b) {}
    }

    static class Clearer<@Nullable A extends @Nullable Object> {
        Clearer(Box<A> b) {}
    }

    <T extends @Nullable Object> void skipped(Box<T> p) {
        new SkipMeClearer<>(p);
        new SkipMeClearer<T>(p);
        new SkipMeClearer<>(p) {};
        new SkipMeClearer<T>(p) {};
        Function<Box<T>, Object> f = SkipMeClearer::new;
        Function<Box<T>, Object> g = SkipMeClearer<T>::new;
    }

    <T extends @Nullable Object> void checked(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p);
        // :: error: (type.argument.type.incompatible)
        new Clearer<T>(p);
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p) {};
        // :: error: (type.argument.type.incompatible)
        new Clearer<T>(p) {};
        // :: error: (type.argument.type.incompatible)
        Function<Box<T>, Object> f = Clearer::new;
        // :: error: (type.argument.type.incompatible)
        Function<Box<T>, Object> g = Clearer<T>::new;
    }
}
