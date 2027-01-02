/*
 * @test
 * @summary javac has no line numbers with -g:none. Test that the value of an operand that another
 * argument changes does not cause a crash, and that the changed operands of two calls differ.
 *
 * @compile/fail/ref=ChangedOperandWithoutLineMap.out -XDrawDiagnostics -g:none -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ChangedOperandWithoutLineMap.java
 * @compile/fail/ref=ChangedOperandWithoutLineMap.out -XDrawDiagnostics -g -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ChangedOperandWithoutLineMap.java
 */

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ChangedOperandWithoutLineMap {
    static List<@KeyFor("#1") String> keys(Map<String, String> m, Object other) {
        return new ArrayList<>(m.keySet());
    }

    static void use(Map<String, String> m, Object other, List<@KeyFor("#1") String> keysOfM) {}

    static void valid(Map<String, String> m, Map<String, String> n) {
        keys(m, m = n);
        use(m, n = m, keys(m, n));
    }

    static void twoCalls(Map<String, String> m, Map<String, String> n, Map<String, String> p) {
        use(m, m = p, keys(n, n = p)); // error
    }
}
