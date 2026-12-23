import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;

public class Declarations {
    public interface It<T extends @Nullable Object> {}

    @DefaultQualifier(Nullable.class)
    public abstract static class NullableDefault implements It<String> {}

    public abstract static class NoDefault implements It<String> {}
}
