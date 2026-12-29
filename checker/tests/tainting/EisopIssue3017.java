// The inferred type arguments of a class instance creation with a diamond are within the bounds of
// the type parameters of the class.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

import java.util.List;

class EisopIssue3017 {
    static class Box<E> {
        E val;

        Box(E e) {
            val = e;
        }
    }

    // The lower bound of A is @Tainted, so the constructor may store a tainted value.
    static class Tainter<@Tainted A> {
        Tainter(Box<A> b) {}
    }

    void capture(Box<? extends List<String>> p) {
        // :: error: (type.argument.type.incompatible)
        new Tainter<>(p);
    }

    void tainted(Box<@Tainted List<String>> p) {
        new Tainter<>(p);
    }

    void untainted(Box<@Untainted List<String>> p) {
        // :: error: (type.arguments.not.inferred)
        new Tainter<>(p);
    }

    @HasQualifierParameter(Tainted.class)
    static class Buffer {}

    // As for explicit type arguments, a type with a qualifier parameter is not allowed as an
    // inferred type argument.
    void hasQualifierParameter(@Tainted Buffer tb) {
        // :: error: (type.argument.invalid.hasqualparam)
        new Box<>(tb);
        // :: error: (type.argument.invalid.hasqualparam)
        new Box<@Tainted Buffer>(tb);
    }

    static class Bounded<T extends Buffer> {
        Bounded(T t) {}
    }

    // A type with a qualifier parameter is allowed as the bound of a type parameter.
    void bounded(@Tainted Buffer tb) {
        new Bounded<>(tb);
    }
}
