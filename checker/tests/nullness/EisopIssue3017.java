// The inferred type arguments of a class instance creation with a diamond, and of a constructor
// reference such as Clearer::new, are within the bounds of the type parameters of the class. Type
// argument inference can infer a type variable whose lower bound is below the lower bound of the
// type parameter. The anonymous-class case is in EisopIssue3017Anonymous.java.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

class EisopIssue3017 {
    static class Box<E extends @Nullable Object> {
        E val;

        Box(E e) {
            val = e;
        }
    }

    // The lower bound of A is @Nullable, so the constructor may store null.
    static class Clearer<@Nullable A extends @Nullable Object> {
        Clearer(Box<A> b) {
            b.val = null;
        }
    }

    static class TwoParameters<B, @Nullable A extends @Nullable Object> {
        TwoParameters(B b, Box<A> box) {}
    }

    static class Plain<A extends @Nullable Object> {
        Plain(Box<A> b) {}
    }

    static class NonNullBound<A extends @NonNull Object> {
        NonNullBound(A a) {}
    }

    // The constructor's own type parameter B is inferred together with A.
    static class GenericConstructor<@Nullable A extends @Nullable Object> {
        <B> GenericConstructor(Box<A> b, B other) {}
    }

    static class Dependent<A extends @Nullable Object, B extends A> {
        Dependent(Box<A> a, Box<B> b) {}
    }

    class Inner<@Nullable A extends @Nullable Object> {
        Inner(Box<A> b) {}
    }

    interface Consumer2<A extends @Nullable Object> {
        void accept(Box<A> b, String s);
    }

    static <@Nullable A extends @Nullable Object> void clear(Box<A> b) {}

    void capture(Box<? extends @Nullable List<String>> p) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p);
        // :: error: (type.argument.type.incompatible)
        new TwoParameters<>("", p);
        // :: error: (type.argument.type.incompatible)
        clear(p);
    }

    <T extends @Nullable Object> void typeVariable(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(p);
        // :: error: (type.argument.type.incompatible)
        new Clearer<T>(p);
    }

    void otherCaptures(Box<? super String> s, Box<?> u) {
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(s);
        // :: error: (type.argument.type.incompatible)
        new Clearer<>(u);
    }

    <T extends @Nullable Object> void constructorReference(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        Function<Box<T>, Object> f = Clearer::new;
        // :: error: (type.argument.type.incompatible)
        Function<Box<T>, Object> g = Clearer<T>::new;
        Function<Box<@Nullable String>, Object> h = Clearer::new;
    }

    void constructorReferenceCapture(Box<? extends @Nullable List<String>> p) {
        // :: error: (type.argument.type.incompatible)
        Function<Box<? extends @Nullable List<String>>, Object> f = Clearer::new;
    }

    <T extends @Nullable Object> void genericConstructor(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new GenericConstructor<>(p, "");
        // :: error: (type.argument.type.incompatible)
        BiFunction<Box<T>, String, Object> f = GenericConstructor::new;
        // The constructed object is discarded, but the type arguments are still checked.
        // :: error: (type.argument.type.incompatible)
        Consumer2<T> g = GenericConstructor::new;
        // :: error: (type.argument.type.incompatible)
        new Inner<>(p);
        // :: error: (type.argument.type.incompatible)
        Function<Box<T>, Object> h = Inner::new;
    }

    <@Nullable T extends @Nullable Object> void nullableTypeVariable(Box<T> p) {
        new GenericConstructor<>(p, "");
        BiFunction<Box<T>, String, Object> f = GenericConstructor::new;
        Consumer2<T> g = GenericConstructor::new;
        new Inner<>(p);
        Function<Box<T>, Object> h = Inner::new;
    }

    <T extends @Nullable Object, S extends T> void dependent(Box<T> p, Box<S> q) {
        new Dependent<>(p, q);
        BiFunction<Box<T>, Box<S>, Object> f = Dependent::new;
    }

    void nullable(Box<@Nullable List<String>> p) {
        new Clearer<>(p);
        new TwoParameters<>("", p);
    }

    void plain(Box<? extends @Nullable List<String>> p, Box<List<String>> q) {
        new Plain<>(p);
        new Plain<>(q);
    }

    void nonNull(String s, @Nullable String n) {
        new NonNullBound<>(s);
        // :: error: (type.arguments.not.inferred)
        new NonNullBound<>(n);
    }
}
