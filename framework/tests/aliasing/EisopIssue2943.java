// @below-java10-jdk-skip-test `var` is Java 10 syntax.

// The type of a `var` variable whose initializer has a captured type is the capture, not the
// array or parameterized type of the variable's tree.

import java.util.List;

public class EisopIssue2943 {
    void array(List<? extends int[]> l) {
        var a = l.get(0);
    }

    void parameterized(List<? extends List<String>> l) {
        var a = l.get(0);
    }
}
