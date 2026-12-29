// @below-java22-jdk-skip-test

// The type of an unnamed variable is not checked, even if an annotation on a type argument of the
// record component cannot be expressed, because the pattern binds no variable to `map`.

import org.checkerframework.checker.nullness.qual.KeyFor;

import java.util.List;
import java.util.Map;

public class UnnamedRecordPatternVariable {
    record Keys(Map<String, Integer> map, List<@KeyFor("map") String> keys) {}

    static void m(Object o) {
        if (o instanceof Keys(var _, var _)) {}
        if (o instanceof Keys(_, _)) {}
        if (o instanceof Keys(var m, var _)) {}
        // :: error: (expression.unparsable.type.invalid)
        if (o instanceof Keys(var _, var keys)) {}
        // :: error: (expression.unparsable.type.invalid)
        if (o instanceof Keys(_, var keys)) {}
    }
}
