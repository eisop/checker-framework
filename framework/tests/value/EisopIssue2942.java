// A Value annotation that does not fit the Java type of an expression, as @IntVal on an Object or
// @StringVal on an Integer, does not crash a conversion of the expression; a string conversion
// gives an unknown value.

import org.checkerframework.common.value.qual.IntVal;
import org.checkerframework.common.value.qual.StringVal;

import java.io.Serializable;

public class EisopIssue2942 {
    void object(@IntVal(3) Object x, @IntVal(3) String s) {
        // :: error: (assignment.type.incompatible)
        @StringVal("a3") String a = "a" + x;
        // :: error: (assignment.type.incompatible)
        @StringVal("a3") String b = "a" + s;
    }

    <X> void unbounded(@IntVal(3) X x) {
        // :: error: (assignment.type.incompatible)
        @StringVal("a3") String a = "a" + x;
        String b = String.valueOf(x);
    }

    <X extends Number> void number(@IntVal(3) X x) {
        // :: error: (assignment.type.incompatible)
        @StringVal("a3") String a = "a" + x;
        String b = String.valueOf(x);
    }

    <X extends Serializable & Comparable<Integer>> void intersection(@IntVal(3) X x) {
        // :: error: (assignment.type.incompatible)
        @StringVal("a3") String a = "a" + x;
        String b = String.valueOf(x);
    }

    <X extends Boolean> void bool(@IntVal(1) X x) {
        boolean b = (boolean) x;
    }

    <X extends Integer> void stringOnInteger(@StringVal("a") X x) {
        // The unboxing x.intValue() cannot be evaluated for the value "a".
        // :: warning: (method.evaluation.exception)
        int i = (int) x;
        Object o = (Integer) x;
    }
}
