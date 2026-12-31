// Test case for https://github.com/eisop/checker-framework/issues/3256 :
// if a later argument changes the value of an argument, then the result of the test is not about
// the
// new value.

import org.checkerframework.checker.regex.util.RegexUtil;

import java.util.regex.Pattern;

class EisopIssue3256 {
    void m(String s, String other) {
        if (RegexUtil.isRegex(s, (other = s).length())) {
            Pattern.compile(s);
        }
        if (RegexUtil.isRegex(s, (s = other).length())) {
            // :: error: (argument.type.incompatible)
            Pattern.compile(s);
        }
    }
}
