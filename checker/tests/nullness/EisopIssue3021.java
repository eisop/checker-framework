// The supertypes of a class get the defaults of that class, whether they are computed from the
// class tree or from the class element. javac generates EisopIssue3021Base before the checker
// visits EisopIssue3021, so its supertypes come from the element. EisopIssue3021First comes before
// the classes that it uses, so their supertypes come from the tree. The errors must be the same.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;

import java.util.List;

class EisopIssue3021First {
    EisopIssue3021It<String> g(EisopIssue3021Base b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Base b) {
        return b;
    }

    EisopIssue3021It<String> g(EisopIssue3021Enum b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable String> h(EisopIssue3021Enum b) {
        return b;
    }

    EisopIssue3021It<List<? extends String>> g(EisopIssue3021Args b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable List<? extends @Nullable String>> h(EisopIssue3021Args b) {
        return b;
    }

    EisopIssue3021Super<String> g(EisopIssue3021Class b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021Super<@Nullable String> h(EisopIssue3021Class b) {
        return b;
    }

    Enum<EisopIssue3021Enum> enumSupertype(EisopIssue3021Enum b) {
        return b;
    }

    EisopIssue3021Outer<String>.Inner g(EisopIssue3021Qualified b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021Outer<@Nullable String>.Inner h(EisopIssue3021Qualified b) {
        return b;
    }

    EisopIssue3021It<String> nonNull(EisopIssue3021NonNull b) {
        return b;
    }
}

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

@DefaultQualifier(Nullable.class)
abstract class EisopIssue3021Args implements EisopIssue3021It<List<? extends String>> {}

class EisopIssue3021Super<T> {}

@DefaultQualifier(Nullable.class)
class EisopIssue3021Class extends EisopIssue3021Super<String> {}

// An annotation that is written on the type argument takes precedence.
@DefaultQualifier(Nullable.class)
abstract class EisopIssue3021NonNull implements EisopIssue3021It<@NonNull String> {}

class EisopIssue3021Outer<T> {
    class Inner {}
}

// The defaults of this class apply although the superclass is written as a qualified name.
@DefaultQualifier(Nullable.class)
class EisopIssue3021Qualified extends EisopIssue3021Outer<String>.Inner {
    EisopIssue3021Qualified(@NonNull EisopIssue3021Outer<@NonNull String> outer) {
        // :: error: (enclosingexpr.type.incompatible)
        outer.super();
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

    EisopIssue3021It<List<? extends String>> g(EisopIssue3021Args b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021It<@Nullable List<? extends @Nullable String>> h(EisopIssue3021Args b) {
        return b;
    }

    EisopIssue3021Super<String> g(EisopIssue3021Class b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021Super<@Nullable String> h(EisopIssue3021Class b) {
        return b;
    }

    Enum<EisopIssue3021Enum> enumSupertype(EisopIssue3021Enum b) {
        return b;
    }

    EisopIssue3021It<String> nonNull(EisopIssue3021NonNull b) {
        return b;
    }

    EisopIssue3021Outer<String>.Inner g(EisopIssue3021Qualified b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    EisopIssue3021Outer<@Nullable String>.Inner h(EisopIssue3021Qualified b) {
        return b;
    }
}
