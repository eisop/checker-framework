import org.checkerframework.checker.nullness.qual.Nullable;

// Not a test by itself: SourcePathExtends.java reads this file from the source path.
abstract class SourcePathGenericBase<E> extends SourcePathParent<@Nullable E> {}
