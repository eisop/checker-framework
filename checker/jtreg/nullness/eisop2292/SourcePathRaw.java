/*
 * @test
 * @summary The annotations of an interface of a raw supertype are applied to its type as written.
 * @compile -implicit:none -Werror -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathRaw.java
 * @compile SourcePathWildcard.java
 * @compile -Werror -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathRaw.java
 */

@SuppressWarnings("rawtypes")
abstract class RawSub extends SourcePathWildcard {}

class SourcePathRaw {
    Iterable<?> values(RawSub sub) {
        return sub;
    }
}
