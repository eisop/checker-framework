// @below-java10-jdk-skip-test
// An operand whose type is the capture of a wildcard with a primary Value annotation.

import org.checkerframework.common.value.qual.IntVal;

import java.util.List;

public class EisopIssue2913Var {
    @IntVal(-3) int capture(List<? extends @IntVal(3) Integer> l) {
        var x = l.get(0);
        @IntVal(-3) int r = -x;
        return r;
    }
}
