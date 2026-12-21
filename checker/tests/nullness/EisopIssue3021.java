// The supertypes of a class get the defaults of that class, whether they are computed from the
// class tree or from the class element. javac generates EisopIssue3021Base before the checker
// visits EisopIssue3021, so its supertypes come from the element.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;

interface EisopIssue3021It<T> {
    T get();
}

@DefaultQualifier(Nullable.class)
abstract class EisopIssue3021Base implements EisopIssue3021It<String> {
    abstract static class Nested implements EisopIssue3021It<String> {}
}

abstract class EisopIssue3021Sub extends EisopIssue3021Base {}

@DefaultQualifier(Nullable.class)
enum EisopIssue3021Enum implements EisopIssue3021It<String> {
    A;

    public String get() {
        return null;
    }
}

public class EisopIssue3021 {
    int f(EisopIssue3021Base b) {
        // :: error: (dereference.of.nullable)
        return b.get().length();
    }

    EisopIssue3021It<String> g(EisopIssue3021Base b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Base b) {
        return b;
    }

    int f(EisopIssue3021Base.Nested b) {
        // :: error: (dereference.of.nullable)
        return b.get().length();
    }

    EisopIssue3021It<String> g(EisopIssue3021Base.Nested b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Base.Nested b) {
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Sub b) {
        return b;
    }

    EisopIssue3021It<String> g(EisopIssue3021Enum b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Enum b) {
        return b;
    }
}
