// The annotations in the explicit type arguments of a method or constructor invocation are checked.

import org.checkerframework.checker.lock.qual.GuardSatisfied;

public class EisopIssue2904 {
    <T> EisopIssue2904() {}

    <T> void m() {}

    void use() {
        // :: error: (guardsatisfied.location.disallowed)
        // :: error: (type.argument.type.incompatible)
        this.<@GuardSatisfied Object>m();
        // :: error: (guardsatisfied.location.disallowed)
        // :: error: (type.argument.type.incompatible)
        new <@GuardSatisfied Object>EisopIssue2904();
    }
}
