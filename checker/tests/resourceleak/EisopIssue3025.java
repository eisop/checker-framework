// The Resource Leak Checker looks up the results of the Must Call Checker by the blocks of its own
// control flow graph, so the two checkers must share the graph also when caching is disabled.
// ResourceLeakDoNotCacheTest checks this file with -AatfDoNotCache.

import java.util.Optional;

class EisopIssue3025 {
    void m(boolean b, Object l) {
        while (b) {
            l = Optional.of(l).get();
        }
    }
}
