// @below-java10-jdk-skip-test `var` is Java 10 syntax.

// The type of a variable declared using `var` is the upper bound of a captured type variable that
// is the component type of the type of its initializer, so an assignment to the variable is
// checked against that bound.

public class EisopIssue3038 {
    static class R<T extends CharSequence> {
        T[] a;

        R(T[] a) {
            this.a = a;
        }
    }

    void arrayOfCapture(R<?> r) {
        var a = r.a;
        a = new String[0];
    }
}
