/*
 * @test
 * @summary Test that the inferred type arguments of a diamond and of a constructor reference are
 * checked only for a class that -AonlyUses selects, as for written type arguments. An anonymous
 * class creation is not checked at all under -AonlyUses, so it is tested with -AskipUses only.
 *
 * @compile/fail/ref=DiamondOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AonlyUses=Checked -Anomsgtext DiamondOnlyUses.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;

public class DiamondOnlyUses {
    static class Box<E extends @Nullable Object> {}

    static class Clearer<@Nullable A extends @Nullable Object> {
        Clearer(Box<A> b) {}
    }

    static class CheckedClearer<@Nullable A extends @Nullable Object> {
        CheckedClearer(Box<A> b) {}
    }

    <T extends @Nullable Object> void test(Box<T> p) {
        new Clearer<>(p);
        new Clearer<T>(p);
        Function<Box<T>, Object> f = Clearer::new;
        Function<Box<T>, Object> g = Clearer<T>::new;

        new CheckedClearer<>(p);
        new CheckedClearer<T>(p);
        Function<Box<T>, Object> h = CheckedClearer::new;
        Function<Box<T>, Object> i = CheckedClearer<T>::new;
    }
}
