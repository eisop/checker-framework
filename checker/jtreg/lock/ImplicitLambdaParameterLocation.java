/*
 * @test
 * @summary Test that the Lock Checker enforces the permitted locations of a qualifier for an
 * explicitly typed lambda parameter only: the type of an implicitly typed lambda parameter is the
 * parameter type of the function type, which can have a qualifier such as NewObject from type
 * argument inference. (The Lock Checker's JUnit tests ignore the permitted locations.)
 *
 * @compile/fail/ref=ImplicitLambdaParameterLocation.out -XDrawDiagnostics -processor org.checkerframework.checker.lock.LockChecker ImplicitLambdaParameterLocation.java
 */

import org.checkerframework.checker.lock.qual.NewObject;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public class ImplicitLambdaParameterLocation {
    static <K, V> V app(K k, Function<K, V> f) {
        return f.apply(k);
    }

    static void takeNew(Consumer<@NewObject String> c) {}

    static void takeSuper(Consumer<? super String> c) {}

    String inferred() {
        return app("x", s -> s);
    }

    String inferredVar() {
        return app("x", (var s) -> s);
    }

    String explicitType() {
        return app("x", (String s) -> s);
    }

    void fromTargetType() {
        takeNew(s -> {});
        takeSuper(s -> {});
    }

    void explicitAnnotation() {
        // The only error.
        takeNew((@NewObject String s) -> {});
    }

    void multipleParameters() {
        BiConsumer<@NewObject String, String> c = (x, y) -> {};
    }

    void assignmentContext() {
        Consumer<@NewObject String> c = s -> {};
    }
}
