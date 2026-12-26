// @below-java21-jdk-skip-test

// The expression of a dependent type annotation on a record component denotes other components of
// the record. At a record pattern, they are the variables that the pattern binds to them.

import org.checkerframework.checker.index.qual.IndexFor;
import org.checkerframework.checker.index.qual.LTLengthOf;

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

    record Offset(int[] array, int offset, @LTLengthOf(value = "array", offset = "offset") int i) {}

    static void offset(Object o, int[] array, int offset) {
        if (o instanceof Offset(var a, var n, var i)) {
            @LTLengthOf(value = "a", offset = "n") int j = i;
            // :: error: (assignment.type.incompatible)
            @LTLengthOf(value = "array", offset = "n") int k = i;
            // :: error: (assignment.type.incompatible)
            @LTLengthOf(value = "a", offset = "offset") int l = i;
        }
    }

    record Generic<T>(int[] array, T value) {}

    final int[] array = new int[10];

    // The annotation is on the type argument, so it does not refer to the component `array`.
    void typeArgument(Generic<@IndexFor("this.array") Integer> g) {
        if (g instanceof Generic(var a, var i)) {
            this.array[i] = 0;
            // :: error: (array.access.unsafe.high)
            a[i] = 0;
        }
    }
}
