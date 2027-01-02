// @below-java9-jdk-skip-test
// Test case for https://github.com/eisop/checker-framework/issues/3185 :
// a lambda expression or method reference is checked against the function type of an intersection
// type, whether or not one of its components is a functional interface.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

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

    interface Accept<T> extends C {
        void accept(T t);
    }

    // The function type of a component with a wildcard type argument is the one of its non-wildcard
    // parameterization (JLS 9.9).

    static <T extends Consumer<? super String> & Serializable> void consumeSuper(T t) {}

    static <T extends Object & Function<? super String, ? extends @Nullable String> & Serializable>
            void consumeExtends(T t) {}

    static <T extends Object & Supplier<?> & Serializable> void consumeUnbounded(T t) {}

    static void take(String s) {}

    static void wildcards() {
        consumeSuper(EisopIssue3185::take);
        consumeSuper(s -> s.toString());
        consumeExtends(EisopIssue3185::identity);
        consumeExtends(s -> null);
        consumeUnbounded(() -> null);

        Object ok1 = (Accept<? super String> & B) EisopIssue3185::take;
        Object ok2 = (Accept<? super String> & B) s -> s.toString();
        Object ok3 = (A<? extends String> & B) EisopIssue3185::toNonNull;
        // :: error: (methodref.return.invalid)
        Object o1 = (A<? extends String> & B) EisopIssue3185::identity;
        // :: error: (return.type.incompatible)
        Object o2 = (A<? extends String> & B) s -> s;
        // :: error: (methodref.param.invalid)
        Object o3 = (Accept<? super @Nullable String> & B) EisopIssue3185::take;
        // :: error: (dereference.of.nullable)
        Object o4 = (Accept<? super @Nullable String> & B) s -> s.toString();
    }

    // Test case for https://github.com/eisop/checker-framework/issues/3272 :
    // the type arguments of the method reference are inferred.

    static <V> V generic(V v) {
        return v;
    }

    static void inference() {
        Object ok1 = (Functional<String> & Serializable) EisopIssue3185::generic;
        Object ok2 = (Serializable & Supplier<List<String>>) ArrayList::new;
        // :: error: (type.arguments.not.inferred)
        Object o = (A<String> & B) EisopIssue3185::generic;
        Object ok3 = (A<@Nullable String> & B) EisopIssue3185::generic;
        consumeFunctional(EisopIssue3185::generic);
        // :: error: (type.arguments.not.inferred)
        consume(EisopIssue3185::generic);
    }
}
