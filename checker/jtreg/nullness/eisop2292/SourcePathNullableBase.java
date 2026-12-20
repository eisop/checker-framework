import org.checkerframework.checker.nullness.qual.Nullable;

// Not a test by itself: SourcePathNullable.java reads this file from the source path.
abstract class SourcePathNullableBase<E> implements SourcePathNullableIterable<@Nullable E> {}
