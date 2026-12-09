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
            case Integer i when b:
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
}
