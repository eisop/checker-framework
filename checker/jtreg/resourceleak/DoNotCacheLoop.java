/*
 * @test
 * @summary Test that the Resource Leak Checker does not crash with -AatfDoNotCache: it looks up
 * the results of the Must Call Checker by the blocks of its own control flow graph, so the two
 * checkers must share the graph also when caching is disabled.
 *
 * @compile -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AatfDoNotCache DoNotCacheLoop.java
 * @compile -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker DoNotCacheLoop.java
 */

import java.util.Optional;

class DoNotCacheLoop {
    void m(boolean b, Object l) {
        while (b) {
            l = Optional.of(l).get();
        }
    }
}
