// @below-java21-jdk-skip-test

// None of the WPI formats supports the new Java 21 languages features, so skip inference until they
// do.
// @infer-jaifs-skip-test
// @infer-ajava-skip-test
// @infer-stubs-skip-test

import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

// A case guard of type Boolean is unboxed, like the condition of an if statement.
public class NullableBooleanCaseGuard {

    record Box(@Nullable Boolean flag) {}

    record Pair(Object first, @Nullable Boolean second) {}

    @Nullable Boolean field;

    static @Nullable Boolean staticField;

    @Nullable Boolean nullableMethod() {
        return null;
    }

    Boolean nonNullMethod() {
        return true;
    }

    void switchStatement(Object o, @Nullable Boolean b) {
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when b -> {}
            default -> {}
        }
    }

    int switchExpression(Object o, @Nullable Boolean b) {
        return switch (o) {
            // :: error: (condition.nullable)
            case Integer i when b -> 1;
            default -> 2;
        };
    }

    void oldStyleCase(Object o, @Nullable Boolean b) {
        switch (o) {
            case Integer i
            // :: error: (condition.nullable)
            when b:
                break;
            default:
                break;
        }
    }

    int parenthesized(Object o, @Nullable Boolean b, @Nullable Boolean b2) {
        return switch (o) {
            // :: error: (condition.nullable)
            case Integer i when (b) -> 1;
            // :: error: (condition.nullable)
            case String s when ((b2)) -> 2;
            default -> 3;
        };
    }

    void nonNull(Object o, Boolean b, boolean p) {
        switch (o) {
            case Integer i when b -> {}
            case String s when p -> {}
            case Long l when nonNullMethod() -> {}
            default -> {}
        }
    }

    void fieldGuard(Object o) {
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when field -> {}
            // :: error: (condition.nullable)
            case Long l when staticField -> {}
            default -> {}
        }
    }

    void thisFieldGuard(Object o) {
        switch (o) {
            // :: error: (condition.nullable)
            case String s when this.field -> {}
            default -> {}
        }
    }

    void methodGuard(Object o) {
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when nullableMethod() -> {}
            default -> {}
        }
    }

    // An operand of a logical operator is not itself the condition, as in `if (b && p)`.
    void operators(
            Object o,
            boolean p,
            @Nullable Boolean b1,
            @Nullable Boolean b2,
            @Nullable Boolean b3,
            @Nullable Boolean b4) {
        switch (o) {
            // :: error: (unboxing.of.nullable)
            case Integer i when b1 && p -> {}
            // :: error: (unboxing.of.nullable)
            case String s when p || b2 -> {}
            // :: error: (unboxing.of.nullable)
            case Long l when !b3 -> {}
            // :: error: (unboxing.of.nullable)
            case Character c when (p && (b4)) -> {}
            default -> {}
        }
    }

    void conditionalGuard(Object o, @Nullable Boolean b, boolean p, Boolean nn) {
        switch (o) {
            // The conditional expression has type boolean; its second operand is unboxed where
            // the conditional expression is used.
            // :: error: (condition.nullable)
            case Integer i when p ? b : false -> {}
            // The conditional expression has type Boolean.
            // :: error: (condition.nullable)
            case String s when p ? b : nn -> {}
            // The condition of the conditional expression.
            // :: error: (condition.nullable)
            case Long l when b ? p : false -> {}
            default -> {}
        }
    }

    int switchExpressionGuard(Object o, int k, @Nullable Boolean b) {
        return switch (o) {
            // The error is reported at the possibly-null result expression.
            case Integer i
                    when switch (k) {
                        // :: error: (condition.nullable)
                        case 1 -> b;
                        default -> true;
                    } ->
                    1;
            default -> 2;
        };
    }

    int yieldGuard(Object o, @Nullable Boolean b) {
        return switch (o) {
            case Integer i
            // :: error: (condition.nullable)
            when b:
                yield 1;
            default:
                yield 2;
        };
    }

    <T extends @Nullable Boolean> void typeVariable(Object o, T t) {
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when t -> {}
            default -> {}
        }
    }

    void refined(Object o, @Nullable Boolean b) {
        switch (o) {
            case Integer i when b != null && b -> {}
            // :: error: (unboxing.of.nullable)
            case String s when b != null || b -> {}
            default -> {}
        }
    }

    void refinedBefore(Object o, @Nullable Boolean b) {
        if (b != null) {
            switch (o) {
                case Integer i when b -> {}
                default -> {}
            }
        }
    }

    // A guard is evaluated only if the labels of its case match, so an earlier guard that unboxed
    // the value need not have been evaluated.
    void laterGuard(Object o, @Nullable Boolean b) {
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when b -> {}
            // :: error: (condition.nullable)
            case String s when b -> {}
            default -> {}
        }
    }

    // The same holds for a dereference in a guard.
    void laterDereference(Object o, @Nullable String n) {
        switch (o) {
            // :: error: (dereference.of.nullable)
            case Integer i when n.isEmpty() -> n.length();
            // :: error: (dereference.of.nullable)
            case String s -> n.length();
            default -> {}
        }
    }

    // The facts that a guard establishes hold in the body of its case.
    void guardRefinesBody(Object o, @Nullable String n, @Nullable Boolean b) {
        switch (o) {
            case Integer i when n != null -> n.length();
            case String s when n != null && s.isEmpty() -> n.length();
            // :: error: (condition.nullable)
            case Long l when b -> b.booleanValue();
            default -> {}
        }
    }

    void recordPattern(Object o) {
        switch (o) {
            // :: error: (condition.nullable)
            case Box(Boolean flag) when flag -> {}
            // :: error: (condition.nullable)
            case Pair(Integer first, var second) when second -> {}
            case Pair(String first, Boolean second) when second != null && second -> {}
            // :: error: (condition.nullable)
            case Box box when box.flag() -> {}
            default -> {}
        }
    }

    sealed interface Shape permits Circle, Square {}

    record Circle(@Nullable Boolean filled) implements Shape {}

    record Square(@Nullable Boolean filled) implements Shape {}

    int sealedSwitch(Shape shape) {
        return switch (shape) {
            // :: error: (condition.nullable)
            case Circle c when c.filled() -> 1;
            // :: error: (condition.nullable)
            case Square(var filled) when filled -> 2;
            case Circle c -> 3;
            case Square s -> 4;
        };
    }

    void inLambda(Object o, @Nullable Boolean b) {
        Runnable r =
                () -> {
                    switch (o) {
                        // :: error: (condition.nullable)
                        case Integer i when b -> {}
                        default -> {}
                    }
                };
        Function<Object, Integer> f =
                x ->
                        switch (x) {
                            // :: error: (condition.nullable)
                            case Integer i when b -> 1;
                            default -> 2;
                        };
        Supplier<@Nullable Boolean> supplier = this::nullableMethod;
        switch (o) {
            // :: error: (condition.nullable)
            case Integer i when supplier.get() -> {}
            default -> {}
        }
    }

    // The last case of an exhaustive switch is tested if it has a guard. If it does not match, the
    // switch throws a MatchException, as for a KindBox(null) here.
    sealed interface Kind permits KindA, KindB {}

    record KindA() implements Kind {}

    record KindB() implements Kind {}

    record KindBox(@Nullable Kind kind) {}

    int lastGuarded(KindBox box, @Nullable Boolean b) {
        return switch (box) {
            case KindBox(KindA a) -> 1;
            case KindBox(KindB kb) -> 2;
            // :: error: (condition.nullable)
            case KindBox kb when b -> 3;
        };
    }

    int lastGuardedColon(KindBox box, @Nullable Boolean b) {
        return switch (box) {
            case KindBox(KindA a):
                yield 1;
            case KindBox(KindB kb):
                yield 2;
            case KindBox kb
            // :: error: (condition.nullable)
            when b:
                yield 3;
        };
    }

    String lastGuardedRefines(KindBox box, @Nullable String n) {
        String r =
                switch (box) {
                    case KindBox(KindA a) -> "a";
                    case KindBox(KindB kb) -> "b";
                    case KindBox kb when n != null -> n;
                };
        return r.toString();
    }

    void lastGuardedStatement(KindBox box, @Nullable String n) {
        switch (box) {
            case KindBox(KindA a) -> {}
            case KindBox(KindB kb) -> {}
            case KindBox kb when n != null -> n.length();
        }
    }

    // A guard that is false does not establish facts for the following cases either: a String
    // does not evaluate the guard.
    void falseGuard(Object o, @Nullable String n) {
        switch (o) {
            case Integer i when n == null -> {}
            // :: error: (dereference.of.nullable)
            case String s -> n.length();
            default -> {}
        }
    }

    // A guard sees the refinement of the selector by the labels of its case.
    void selectorInGuard(@Nullable Object o) {
        switch (o) {
            case String s when o.hashCode() == 0 -> {}
            case null, default -> {}
        }
    }

    // A guard that is a constant expression with the value true is unguarded (JLS 14.11.1), so the
    // last case of an exhaustive switch with such a guard matches every non-null selector: no
    // MatchException reaches the catch clause, as for a case without a guard.
    static final boolean ON = true;

    void unguardedLastCase(Object o) {
        @Nullable String n = null;
        try {
            switch (o) {
                case Object x -> n = "x";
            }
        } catch (MatchException e) {
        }
        n.length();
    }

    void constantTrueGuard(Object o) {
        @Nullable String n = null;
        try {
            switch (o) {
                case Object x when true -> n = "x";
            }
        } catch (MatchException e) {
        }
        n.length();
    }

    void namedConstantTrueGuard(Object o) {
        final boolean local = true;
        @Nullable String n = null;
        try {
            switch (o) {
                case Integer i when ON -> n = "i";
                case Object x when NullableBooleanCaseGuard.ON && local -> n = "x";
            }
        } catch (MatchException e) {
        }
        n.length();
    }

    String constantTrueGuardExpression(Object o) {
        @Nullable String n = null;
        try {
            n =
                    switch (o) {
                        case Object x when (1 + 1 == 2) -> "x";
                    };
        } catch (MatchException e) {
        }
        return n.toString();
    }

    // A guard whose value is always true but that is not a constant expression is evaluated.
    @Nullable String cleared;

    boolean clear() {
        cleared = null;
        return true;
    }

    void alwaysTrueGuard(KindBox box, @Nullable Boolean b) {
        cleared = "c";
        switch (box) {
            case KindBox(KindA a) -> {}
            case KindBox(KindB kb) -> {}
            // :: error: (dereference.of.nullable)
            case KindBox kb when clear() || true -> cleared.length();
        }
        switch (box) {
            case KindBox(KindA a) -> {}
            case KindBox(KindB kb) -> {}
            // :: error: (unboxing.of.nullable)
            case KindBox kb when b || true -> {}
        }
    }

    // A guard that does not match the last case of an exhaustive switch throws a MatchException.
    void unmatchedLastCase(KindBox box, @Nullable String n) {
        @Nullable String m = null;
        try {
            switch (box) {
                case KindBox(KindA a) -> m = "a";
                case KindBox(KindB kb) -> m = "b";
                case KindBox kb when n != null -> m = n;
            }
            m.length();
        } catch (MatchException e) {
            // :: error: (dereference.of.nullable)
            m.length();
        }
    }

    void unmatchedLastCaseFinally(KindBox box, @Nullable String n) {
        @Nullable String m = null;
        try {
            switch (box) {
                case KindBox(KindA a) -> m = "a";
                case KindBox(KindB kb) -> m = "b";
                case KindBox kb when n != null -> m = n;
            }
        } finally {
            // :: error: (dereference.of.nullable)
            m.length();
        }
    }

    // A guard of type Boolean that calls a method with a conditional postcondition.
    @Nullable String value;

    @EnsuresNonNullIf(expression = "value", result = true)
    Boolean present() {
        return value != null;
    }

    @EnsuresNonNullIf(expression = "value", result = false)
    Boolean absent() {
        return value == null;
    }

    void conditionalPostconditions(Object o) {
        switch (o) {
            case String s when present() -> value.length();
            case Integer i when !absent() -> value.length();
            default -> {}
        }
    }

    void conditionalPostconditionNotInLaterCase(Object o) {
        switch (o) {
            case String s when absent() -> {}
            // :: error: (dereference.of.nullable)
            default -> value.length();
        }
    }
}
