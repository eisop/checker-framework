// @below-java10-jdk-skip-test

// The type of the variable is the intersection type `B & @Fenum("A") Named`.

import org.checkerframework.checker.fenum.qual.Fenum;
import org.checkerframework.checker.fenum.qual.FenumTop;

public class EisopIssue3161Var {
    interface Named {}

    interface Box<T extends @Fenum("A") Named> {
        T get();
    }

    static <B extends @FenumTop Object> B inferred(Box<? extends B> b) {
        var y = b.get();
        return y;
    }
}
