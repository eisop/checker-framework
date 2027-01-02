// A precondition whose annotation mentions an argument that another argument changes.  There is one
// error, for the precondition, and none for the expression in the annotation.

import org.checkerframework.checker.nullness.qual.EnsuresKeyFor;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.framework.qual.PreconditionAnnotation;
import org.checkerframework.framework.qual.QualifierArgument;

import java.util.Map;

public class ChangedOperandPrecondition {
    @PreconditionAnnotation(qualifier = KeyFor.class)
    @interface RequiresKeyFor {
        String[] value();

        @QualifierArgument("value")
        String[] map();
    }

    @RequiresKeyFor(value = "#3", map = "#1")
    static void requires(Map<String, String> m, Object other, String k) {
        m.get(k).toString();
    }

    @EnsuresKeyFor(value = "#3", map = "#1")
    static void ensures(Map<String, String> m, Object other, String k) {
        m.put(k, "");
    }

    static void changed(
            Map<String, String> m, Map<String, String> n, @KeyFor({"#1", "#2"}) String k) {
        requires(m, n = m, k);
        // :: error: (contracts.precondition.not.satisfied)
        requires(m, m = n, k);
    }

    static void twoCalls(Map<String, String> m, Map<String, String> n, String k) {
        ensures(m, m = n, k);
        // :: error: (contracts.precondition.not.satisfied)
        requires(m, m = n, k);
    }
}
