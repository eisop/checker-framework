// @below-java21-jdk-skip-test

// The type arguments written in a record pattern cannot be annotated. Their qualifiers are those of
// the matched value, as if the type arguments were not written.

import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;

public class RecordPatternTypeArguments {
    sealed interface Sup<T> permits Box {}

    record Box<T>(T value) implements Sup<T> {}

    record Pair<A, B>(A a, B b) {}

    static void untainted(@Untainted Object x) {}

    static void inferred(Box<@Untainted String> b) {
        if (b instanceof Box(var x)) {
            untainted(x);
        }
    }

    static void written(Box<@Untainted String> b, Box<String> tainted) {
        if (b instanceof Box<String>(var x)) {
            untainted(x);
        }
        if (tainted instanceof Box<String>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x);
        }
    }

    static void supertype(Sup<@Untainted String> s) {
        if (s instanceof Box<String>(var x)) {
            untainted(x);
        }
    }

    static void nested(Box<Pair<@Untainted String, String>> b) {
        if (b instanceof Box<Pair<String, String>>(Pair<String, String>(var x, var y))) {
            untainted(x);
            // :: error: (argument.type.incompatible)
            untainted(y);
        }
    }

    // The written type argument is a wildcard, and that of the value is a type.
    static void wildcard(Box<@Untainted String> b, Box<String> tainted) {
        if (b instanceof Box<? extends String>(var x)) {
            untainted(x);
        }
        if (b instanceof Box<? extends CharSequence>(var x)) {
            untainted(x);
        }
        if (b instanceof Box<?>(var x)) {
            untainted(x);
        }
        if (tainted instanceof Box<? extends CharSequence>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x);
        }
    }

    static void array(Box<@Untainted String[]> b, Box<String[]> tainted) {
        if (b instanceof Box<? extends CharSequence[]>(var x)) {
            untainted(x[0]);
        }
        if (tainted instanceof Box<? extends CharSequence[]>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x[0]);
        }
    }

    // The matched value determines the type argument of the record, so its qualifier also holds for
    // a value that is read.
    static void lowerBound(Box<@Untainted String> b, Box<String> tainted) {
        if (b instanceof Box<? super String>(var x)) {
            untainted(x);
        }
        if (tainted instanceof Box<? super String>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x);
        }
    }

    // The qualifier of a lower bound does not hold for a value that is read.
    static void matchedLowerBound(Box<? super @Untainted String> b) {
        if (b instanceof Box<? super String>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x);
        }
        if (b instanceof Box(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x);
        }
    }

    static void nestedLowerBound(Box<List<@Untainted String>> b, Box<List<String>> tainted) {
        if (b instanceof Box<? extends List<? super String>>(var x)) {
            untainted(x.get(0));
        }
        if (tainted instanceof Box<? extends List<? super String>>(var x)) {
            // :: error: (argument.type.incompatible)
            untainted(x.get(0));
        }
    }

    record ListBox<T>(T value, List<T> list) {}

    // The type variable of the written lower bound is a subtype of that of the matched value.
    static <T, U extends T> void typeVariableLowerBound(ListBox<T> b, U u) {
        if (b instanceof ListBox<? super U>(var x, var l)) {
            l.add(u);
        }
    }
}
