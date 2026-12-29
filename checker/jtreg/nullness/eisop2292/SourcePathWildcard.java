import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;

abstract class SourcePathWildcard<E> implements Iterable<List<? extends @Nullable E>> {

    interface SuperBound<E> extends Iterable<List<? super @Nullable E>> {}

    abstract static class WithinBound<E> implements Iterable<List<? extends List<@Nullable E>>> {}

    abstract static class SecondInterface<E>
            implements Runnable, Iterable<Map<String, ? extends @Nullable E>> {}
}
