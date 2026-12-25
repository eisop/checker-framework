// @below-java21-jdk-skip-test

// The expression of a dependent type annotation on a record component denotes other components of
// the record. At a record pattern, they are the variables that the pattern binds to them.

import org.checkerframework.checker.index.qual.IndexFor;

public class RecordPatternComponentExpression {
    record ArrayIndex(int[] array, @IndexFor("array") int index) {}

    static void boundArray(Object o) {
        if (o instanceof ArrayIndex(var a, var i)) {
            a[i] = 0;
        }
    }

    static void otherArray(Object o, int[] array) {
        if (o instanceof ArrayIndex(var a, var i)) {
            // :: error: (array.access.unsafe.high)
            array[i] = 0;
        }
    }
}
