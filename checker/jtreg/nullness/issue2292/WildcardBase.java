import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

abstract class WildcardBase<E> implements Iterable<List<? extends @Nullable E>> {}
