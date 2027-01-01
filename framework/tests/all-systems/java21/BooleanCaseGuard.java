// @below-java21-jdk-skip-test

// None of the WPI formats supports the new Java 21 languages features, so skip inference until they
// do.
// @infer-jaifs-skip-test
// @infer-ajava-skip-test
// @infer-stubs-skip-test

// A case guard of type Boolean is unboxed.
@SuppressWarnings("all") // Just check for crashes.
public class BooleanCaseGuard {

    record Box(Boolean flag) {}

    Boolean field = true;

    Boolean method() {
        return true;
    }

    void switchStatement(Object o, Boolean b) {
        switch (o) {
            case Integer i when b -> {}
            case String s when (field) -> {}
            case Long l when method() -> {}
            case Box(Boolean flag) when flag -> {}
            case Box box when box.flag() && b -> {}
            case Character c when b ? field : method() -> {}
            default -> {}
        }
    }

    int switchExpression(Object o, Boolean b) {
        return switch (o) {
            case Integer i when b -> 1;
            case String s when Boolean.valueOf(s) -> 2;
            default -> 3;
        };
    }

    int oldStyleSwitchExpression(Object o, Boolean b) {
        return switch (o) {
            case Integer i
            when b:
                yield 1;
            default:
                yield 2;
        };
    }

    <T extends Boolean> void typeVariable(Object o, T t) {
        switch (o) {
            case Integer i when t -> {}
            default -> {}
        }
    }

    sealed interface Kind permits KindA, KindB {}

    record KindA() implements Kind {}

    record KindB() implements Kind {}

    record KindBox(Kind kind) {}

    // The last case of an exhaustive switch has a guard.
    int lastGuarded(KindBox box, Boolean b) {
        return switch (box) {
            case KindBox(KindA a) -> 1;
            case KindBox(KindB kb) -> 2;
            case KindBox kb when b -> 3;
        };
    }

    void lastGuardedStatement(KindBox box, Boolean b) {
        switch (box) {
            case KindBox(KindA a):
                break;
            case KindBox(KindB kb):
                break;
            case KindBox kb
            when b:
                break;
        }
    }

    static final boolean ON = true;

    // The last case of an exhaustive switch has a guard that is a constant expression with the
    // value true, so it is unguarded.
    int constantTrueLast(Object o) {
        return switch (o) {
            case Integer i when ON -> 1;
            case Object x when true -> 2;
        };
    }

    // An exception handler for the MatchException that a guarded last case can throw.
    int guardedLastInTry(KindBox box, Boolean b) {
        int r = 0;
        try {
            switch (box) {
                case KindBox(KindA a) -> r = 1;
                case KindBox(KindB kb) -> r = 2;
                case KindBox kb when b -> r = 3;
            }
        } catch (MatchException e) {
            r = -1;
        } finally {
            r++;
        }
        return r;
    }
}
