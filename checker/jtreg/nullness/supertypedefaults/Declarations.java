import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;

public class Declarations {
    public interface It<T extends @Nullable Object> {}

    @DefaultQualifier(Nullable.class)
    public abstract static class NullableDefault implements It<String> {}

    public abstract static class NoDefault implements It<String> {
        public abstract Object fromStub();
    }

    public static class Outer<T extends @Nullable Object> {
        public class Inner {
            public void set(T t) {}
        }
    }

    // The superclass is Outer<@Nullable String>.Inner.
    @DefaultQualifier(Nullable.class)
    public abstract static class QualifiedName extends Outer<String>.Inner {
        QualifiedName(@NonNull Outer<String> outer) {
            outer.super();
        }
    }
}
