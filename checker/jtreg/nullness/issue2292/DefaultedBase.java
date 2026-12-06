import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;
import org.checkerframework.framework.qual.TypeUseLocation;

@DefaultQualifier(value = Nullable.class, locations = TypeUseLocation.TYPE_VARIABLE_USE)
class DefaultedBase<E> extends DefaultParent<E> implements ValueSource<E> {
    @Override
    public E get() {
        return null;
    }
}
