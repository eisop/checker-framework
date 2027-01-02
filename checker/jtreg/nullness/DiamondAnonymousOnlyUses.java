/*
 * @test
 * @summary Test that the inferred type arguments of a diamond anonymous class creation are checked
 * only for a class that -AonlyUses selects, by the class that the anonymous class extends.
 * @requires jdk.version.major >= 9
 *
 * @compile/fail/ref=DiamondAnonymousOnlyUses.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AonlyUses=Checked -Anomsgtext DiamondAnonymousOnlyUses.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;

public class DiamondAnonymousOnlyUses {
    static class Box<E extends @Nullable Object> {}

    static class Clearer<@Nullable A extends @Nullable Object> {
        Clearer(Box<A> b) {}
    }

    static class CheckedClearer<@Nullable A extends @Nullable Object> {
        CheckedClearer(Box<A> b) {}
    }

    <T extends @Nullable Object> void test(Box<T> p) {
        new Clearer<>(p) {};
        new CheckedClearer<>(p) {};
    }
}
