// The annotations in the explicit type arguments of a method or constructor invocation are checked.

import org.checkerframework.checker.signedness.qual.Unsigned;

public class EisopIssue2904 {
    <T> EisopIssue2904() {}

    <T> void m() {}

    void use() {
        // :: error: (anno.on.irrelevant)
        this.<@Unsigned String>m();
        // :: error: (anno.on.irrelevant)
        new <@Unsigned String>EisopIssue2904();
        this.<@Unsigned Integer>m();
    }
}
