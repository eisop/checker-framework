// The annotations in the explicit type arguments of a method or constructor invocation are checked.

import org.checkerframework.common.value.qual.ArrayLen;
import org.checkerframework.common.value.qual.IntRange;
import org.checkerframework.common.value.qual.MatchesRegex;

public class EisopIssue2904 {
    <T> EisopIssue2904() {}

    <T> void m() {}

    void use() {
        // :: error: (from.greater.than.to)
        this.<@IntRange(from = 10, to = 0) Integer>m();
        // :: error: (from.greater.than.to)
        new <@IntRange(from = 10, to = 0) Integer>EisopIssue2904();
        // :: warning: (negative.arraylen)
        this.<int @ArrayLen(-1) []>m();
        // :: warning: (invalid.matches.regex)
        this.<@MatchesRegex("(") String>m();
        this.<@IntRange(from = 0, to = 10) Integer>m();
    }
}
