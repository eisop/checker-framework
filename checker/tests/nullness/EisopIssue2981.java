// Type argument inference gives the type variable that it creates for the capture of a wildcard
// the lower bound of that capture, so the argument and the parameter types below are the same.

import org.checkerframework.checker.nullness.qual.KeyForBottom;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.function.Function;

class EisopIssue2981 {
    static class Box<E> {}

    static <T> List<? extends List<T>> gen() {
        throw new Error();
    }

    static <T> List<? super List<T>> genSuper() {
        throw new Error();
    }

    static <T> Box<? extends List<T>> genBox() {
        throw new Error();
    }

    static <A> A first(List<A> l) {
        return l.get(0);
    }

    static <@KeyForBottom A> A firstBottom(List<A> l) {
        return l.get(0);
    }

    static <A> void box(Box<A> b) {}

    <R> R mapColl(Function<String, R> f) {
        return f.apply("");
    }

    // The lower bound of the type parameter of List is @KeyForBottom in the annotated JDK, and so
    // is the lower bound of the capture.  The lower bound of A defaults to @UnknownKeyFor, which
    // the type argument check compares with the lower bound of the capture.
    Object jdkWildcard() {
        // :: error: (type.argument.type.incompatible)
        return first(gen());
    }

    Object jdkWildcardBottom() {
        return firstBottom(gen());
    }

    void jdkWildcardStatement() {
        // :: error: (type.argument.type.incompatible)
        first(gen());
        firstBottom(gen());
    }

    static class First<A> {
        First(List<A> l) {}
    }

    static class FirstBottom<@KeyForBottom A> {
        FirstBottom(List<A> l) {}
    }

    // A diamond is checked as a generic method is.
    void jdkWildcardDiamond() {
        // :: error: (type.argument.type.incompatible)
        new First<>(gen());
        new FirstBottom<>(gen());
    }

    void superWildcard() {
        first(genSuper());
        firstBottom(genSuper());
    }

    // The lower bounds of E and of the capture are @UnknownKeyFor.
    void sourceWildcard() {
        box(genBox());
    }

    void lambda() {
        Object o = mapColl(x -> gen());
    }

    // In the Nullness hierarchy, the capture of `@Nullable ? extends @Nullable List<T>` has a
    // `@Nullable` lower bound.
    static class NBox<E extends @Nullable Object> {
        E get() {
            throw new Error();
        }
    }

    static <T> NBox<@Nullable ? extends @Nullable List<T>> exact() {
        throw new Error();
    }

    static <A extends @Nullable Object> A getN(NBox<A> b) {
        return b.get();
    }

    void exactWildcard() {
        getN(exact());
    }

    void exactWildcardDereference() {
        // :: error: (dereference.of.nullable)
        getN(exact()).toString();
    }

    // The lower bound of A is @Nullable, so the constructor may store null.
    static class NClearer<@Nullable A extends @Nullable Object> {
        NClearer(NBox<A> b) {}
    }

    static <T> NBox<? extends @Nullable List<T>> inexact() {
        throw new Error();
    }

    static <@Nullable A extends @Nullable Object> void nclear(NBox<A> b) {}

    void exactWildcardMethod() {
        nclear(exact());
        // :: error: (type.argument.type.incompatible)
        nclear(inexact());
    }

    void exactWildcardDiamond() {
        new NClearer<>(exact());
        // The capture of `? extends @Nullable List<T>` has a non-null lower bound.
        // :: error: (type.argument.type.incompatible)
        new NClearer<>(inexact());
    }
}
