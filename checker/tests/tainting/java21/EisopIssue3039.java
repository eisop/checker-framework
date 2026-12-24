// @below-java21-jdk-skip-test

// A pattern variable with a type tree in a record pattern, whose Java type is a supertype of the
// type of the record component, is checked against the type of the component, including its
// primary qualifier.

import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue3039 {
    record Box(String s) {}

    record UntaintedBox(@Untainted String s) {}

    static void primaryQualifier(Object o) {
        // :: error: (assignment.type.incompatible)
        if (o instanceof Box(@Untainted String s)) {}
        if (o instanceof UntaintedBox(@Untainted String s)) {}
        if (o instanceof UntaintedBox(String s)) {
            @Untainted String u = s;
        }
    }
}
