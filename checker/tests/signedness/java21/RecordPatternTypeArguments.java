// @below-java21-jdk-skip-test

// The type arguments written in a record pattern cannot be annotated. Their qualifiers are those of
// the matched value, as if the type arguments were not written.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.Unsigned;

import java.util.List;

public class RecordPatternTypeArguments {
    sealed interface Sup<T> permits Box {}

    record Box<T>(T value) implements Sup<T> {}

    static void signed(@Signed Object x) {}

    static void unsigned(@Unsigned Object x) {}

    static void inferred(Box<@Unsigned Integer> b) {
        if (b instanceof Box(var x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
    }

    static void written(Box<@Unsigned Integer> b) {
        if (b instanceof Box<Integer>(var x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
        if (b instanceof Box<Integer>(Integer x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
    }

    static void inSwitch(Box<@Unsigned Integer> b) {
        switch (b) {
            case Box<Integer>(var x) -> {
                unsigned(x);
                // :: error: (argument.type.incompatible)
                signed(x);
            }
        }
    }

    static void supertype(Sup<@Unsigned Integer> s) {
        if (s instanceof Box<Integer>(var x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
    }

    static void nested(Box<Box<@Unsigned Integer>> b) {
        if (b instanceof Box<Box<Integer>>(Box<Integer>(var x))) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
    }

    // The written type argument is a wildcard, and that of the value is a type.
    static void wildcard(Box<@Unsigned Integer> b, Box<List<@Unsigned Integer>> list) {
        if (b instanceof Box<? extends Integer>(var x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
        if (b instanceof Box<? extends Number>(Number x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
        if (b instanceof Box<?>(var x)) {
            unsigned(x);
            // :: error: (argument.type.incompatible)
            signed(x);
        }
        if (list instanceof Box<? extends Iterable<Integer>>(var x)) {
            // :: error: (argument.type.incompatible)
            signed(x.iterator().next());
        }
    }

    static void array(Box<@Unsigned Integer[]> b) {
        if (b instanceof Box<Integer[]>(var x)) {
            unsigned(x[0]);
            // :: error: (argument.type.incompatible)
            signed(x[0]);
        }
        if (b instanceof Box<? extends Number[]>(var x)) {
            unsigned(x[0]);
            // :: error: (argument.type.incompatible)
            signed(x[0]);
        }
    }

    static void unannotated(Box<Integer> b) {
        if (b instanceof Box<Integer>(var x)) {
            signed(x);
        }
        if (b instanceof Box<? extends Number>(var x)) {
            signed(x);
        }
    }
}
