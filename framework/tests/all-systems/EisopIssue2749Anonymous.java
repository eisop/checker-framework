// An anonymous class instance creation whose enclosing instance has a type variable type.

// javac 9 through 12 crash in code generation for such an instance creation, also without an
// annotation processor; javac 8 and javac 13 and later compile it.
// @below-java14-jdk-skip-test

import java.io.Serializable;

public class EisopIssue2749Anonymous {
    static class Outer {
        class Inner {}
    }

    <T extends Outer> Object typeVariable(T t) {
        return t.new Inner() {};
    }

    <T extends Outer & Serializable> Object intersection(T t) {
        return t.new Inner() {};
    }

    <U extends Outer, T extends U> Object nested(T t) {
        return t.new Inner() {};
    }
}
