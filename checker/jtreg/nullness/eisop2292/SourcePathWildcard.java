import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

abstract class SourcePathWildcard<E> implements Iterable<List<? extends @Nullable E>> {}
