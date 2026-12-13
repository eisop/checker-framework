/*
 * @test
 * @summary Apply annotations to interface type arguments before erasing a raw supertype.
 * @clean WildcardBase
 * @compile -implicit:none -Werror -processor org.checkerframework.checker.nullness.NullnessChecker RawSupertype.java
 * @compile -proc:none WildcardBase.java
 * @compile -Werror -processor org.checkerframework.checker.nullness.NullnessChecker RawSupertype.java
 */

abstract class RawSub extends WildcardBase {}

class RawSupertype {
    Iterable<?> values(RawSub sub) {
        return sub;
    }
}
