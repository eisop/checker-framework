// The type arguments of an enclosing type are validated recursively, as those of the type itself.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue3096 {
    static class Box<T extends @NonNull Object> {}

    static class Outer<U> {
        class Inner<V> {
            class Innermost {}
        }

        class SimpleInner {}

        SimpleInner make() {
            return new SimpleInner();
        }
    }

    static class Sub<W> extends Outer<W> {}

    void parameters(
            // :: error: (type.argument.type.incompatible)
            Outer<Box<@Nullable String>>.Inner<String> inner,
            // :: error: (type.argument.type.incompatible)
            Outer<Box<@Nullable String>>.SimpleInner simple,
            // :: error: (type.argument.type.incompatible)
            Outer<Box<@Nullable String>>.Inner<String>.Innermost outermost,
            // :: error: (type.argument.type.incompatible)
            Outer<String>.Inner<Box<@Nullable String>>.Innermost middle,
            // :: error: (type.argument.type.incompatible)
            Outer<List<Box<@Nullable String>>>.SimpleInner nested,
            // :: error: (type.argument.type.incompatible)
            Outer<? extends Box<@Nullable String>>.SimpleInner wildcard,
            // :: error: (type.argument.type.incompatible)
            Outer<Box<@Nullable String>[]>.SimpleInner array,
            // :: error: (type.argument.type.incompatible)
            Sub<Box<@Nullable String>>.SimpleInner inherited,
            // :: error: (type.argument.type.incompatible)
            List<Outer<Box<@Nullable String>>.SimpleInner> asTypeArgument) {}

    void valid(
            Outer<Box<String>>.Inner<String> inner,
            Outer<Box<@NonNull String>>.SimpleInner simple,
            Outer<List<@Nullable String>>.SimpleInner list,
            Outer<? extends @Nullable Object>.SimpleInner wildcard) {}

    // :: error: (type.argument.type.incompatible)
    Outer<Box<@Nullable String>>.SimpleInner returned(Outer<Box<String>>.SimpleInner o) {
        throw new Error();
    }

    @SuppressWarnings("unchecked")
    void cast(Object o) {
        // :: error: (type.argument.type.incompatible)
        Object c = (Outer<Box<@Nullable String>>.SimpleInner) o;
    }
}
