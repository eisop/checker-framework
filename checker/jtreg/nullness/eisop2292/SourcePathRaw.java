/*
 * @test
 * @summary The annotations of an interface of a raw supertype are applied to its type as written.
 * @compile -implicit:none -Werror -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathRaw.java
 * @compile -Werror -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathWildcard.java SourcePathRaw.java
 * @compile SourcePathWildcard.java
 * @compile -Werror -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathRaw.java
 */

@SuppressWarnings("rawtypes")
abstract class RawSub extends SourcePathWildcard {}

@SuppressWarnings("rawtypes")
abstract class RawSuperBound implements SourcePathWildcard.SuperBound {}

@SuppressWarnings("rawtypes")
abstract class RawWithinBound extends SourcePathWildcard.WithinBound {}

@SuppressWarnings("rawtypes")
abstract class RawSecondInterface extends SourcePathWildcard.SecondInterface {}

class SourcePathRaw {
    Iterable<?> subclass(RawSub sub) {
        return sub;
    }

    @SuppressWarnings("rawtypes")
    Iterable<?> direct(SourcePathWildcard raw) {
        return raw;
    }

    Iterable<?> superBound(RawSuperBound sub) {
        return sub;
    }

    Iterable<?> withinBound(RawWithinBound sub) {
        return sub;
    }

    Iterable<?> secondInterface(RawSecondInterface sub) {
        return sub;
    }
}
