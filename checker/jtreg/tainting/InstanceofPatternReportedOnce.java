/*
 * @test
 * @summary An invalid type argument in the type of an instanceof pattern is reported once.
 * @requires jdk.version.major >= 16
 * @compile/fail/ref=InstanceofPatternReportedOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker InstanceofPatternReportedOnce.java
 */

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

public class InstanceofPatternReportedOnce {
    static class G<T extends @Untainted Object> {}

    static class H<T extends @Untainted Object> extends G<T> {}

    void use(G<@Untainted String> gu) {
        if (gu instanceof H<@Tainted String> h) {}
    }
}
