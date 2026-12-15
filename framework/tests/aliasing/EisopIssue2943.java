// @below-java10-jdk-skip-test `var` is Java 10 syntax.

// The component types of a variable are checked in its annotated type, not in its type tree: the
// type of a `var` variable whose initializer has a captured type is the capture, not the array or
// parameterized type of the variable's tree.

import org.checkerframework.common.aliasing.qual.MaybeAliased;
import org.checkerframework.common.aliasing.qual.Unique;

import java.util.List;

public class EisopIssue2943 {
    abstract static class Source {
        @SuppressWarnings("type.argument.type.incompatible")
        abstract List<@Unique Object> uniqueElements();
    }

    void capturedArray(List<? extends int[]> l) {
        var a = l.get(0);
    }

    void capturedParameterized(List<? extends List<String>> l) {
        var a = l.get(0);
    }

    void varArray() {
        // :: error: (unique.location.forbidden)
        var a = new @Unique Object[1];
    }

    void varParameterized(Source s) {
        // :: error: (unique.location.forbidden)
        var l = s.uniqueElements();
    }

    void annotatedArrayTree() {
        // :: error: (unique.location.forbidden)
        @Unique Object @MaybeAliased [] arr;
    }
}
