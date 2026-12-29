// The inferred type arguments of a class instance creation with a diamond, and of a constructor
// reference, are within the bounds of the type parameters of the class, here a range of regular
// expressions.

import org.checkerframework.checker.regex.qual.Regex;

import java.util.function.Consumer;

class EisopIssue3017 {
    static class Box<T> {}

    static class Range<@Regex(3) T extends @Regex(1) String> {
        Range(Box<T> t) {}
    }

    <T extends @Regex(1) String> void tooFewGroups(Box<T> p) {
        // :: error: (type.argument.type.incompatible)
        new Range<>(p);
        // :: error: (type.argument.type.incompatible)
        Consumer<Box<T>> f = Range::new;
    }

    <@Regex(3) T extends @Regex(1) String> void enoughGroups(Box<T> p) {
        new Range<>(p);
        Consumer<Box<T>> f = Range::new;
    }
}
