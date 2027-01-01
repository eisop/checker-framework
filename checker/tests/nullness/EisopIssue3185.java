// Test case for https://github.com/eisop/checker-framework/issues/3185 :
// a lambda expression or method reference is checked against the function type of an intersection
// type, whether or not one of its components is a functional interface.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;

public class EisopIssue3185 {
    interface C {
        void c();
    }

    interface A<T> extends C {
        T a(@Nullable String s);
    }

    interface B extends C {
        @Override
        default void c() {}
    }

    interface Functional<T> {
        T f(T t);
    }

    static @Nullable String identity(@Nullable String s) {
        return s;
    }

    static String dereference(String s) {
        return s.toString();
    }

    static String toNonNull(@Nullable String s) {
        return "";
    }

    static void noFunctionalComponent() {
        Object ok = (A<String> & B) EisopIssue3185::toNonNull;
        // :: error: (methodref.return.invalid)
        Object o1 = (A<String> & B) EisopIssue3185::identity;
        // :: error: (methodref.param.invalid)
        Object o2 = (A<String> & B) EisopIssue3185::dereference;
        // :: error: (return.type.incompatible)
        Object o3 = (A<String> & B) s -> s;
        // :: error: (dereference.of.nullable)
        Object o4 = (A<String> & B) s -> s.toString();
    }

    static void functionalComponent() {
        Object ok = (Serializable & Functional<String>) EisopIssue3185::toNonNull;
        // :: error: (methodref.return.invalid)
        Object o = (Serializable & Functional<String>) EisopIssue3185::identity;
    }

    static <T extends Object & A<String> & B> void consume(T t) {}

    static <T extends Object & Functional<String> & Serializable> void consumeFunctional(T t) {}

    static void typeVariable() {
        consume(EisopIssue3185::toNonNull);
        // :: error: (methodref.return.invalid)
        consume(EisopIssue3185::identity);
        consumeFunctional(EisopIssue3185::toNonNull);
        // :: error: (methodref.return.invalid)
        consumeFunctional(EisopIssue3185::identity);
    }
}
