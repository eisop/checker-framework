// A class must not inherit a generic class or interface along several paths whose type arguments
// differ in their qualifiers: its type would depend on the path along which it is viewed.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class EisopIssue3068 {
    static final Map<String, Integer> real = new HashMap<>();

    interface NullableList<E extends @Nullable Object> extends List<@Nullable E> {}

    // A List<E> through ArrayList, and a List<@Nullable E> through NullableList.
    // :: error: (declaration.inconsistent.supertype.arguments)
    static class Both<E extends @Nullable Object> extends ArrayList<E> implements NullableList<E> {}

    // The conflict is only reported at the declaration of Both.
    static class SubBoth<E extends @Nullable Object> extends Both<E> implements Serializable {}

    static class SubBothList<E extends @Nullable Object> extends Both<E> implements List<E> {}

    // The paths agree.
    static class Same<E extends @Nullable Object> extends ArrayList<@Nullable E>
            implements NullableList<E>, List<@Nullable E> {}

    interface RealKeys<@KeyForBottom E> extends List<@KeyFor("EisopIssue3068.real") E> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class Keys<@KeyForBottom E> extends ArrayList<E> implements RealKeys<E> {}

    interface Source<T extends @Nullable Object> {}

    static class NonNullSource implements Source<@NonNull Number> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    static class NullableSource extends NonNullSource implements Source<@Nullable Number> {}

    interface NullableStrings extends Source<@Nullable String> {}

    interface NonNullStrings extends Source<String> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    interface Strings extends NullableStrings, NonNullStrings {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    enum StringsEnum implements NullableStrings, NonNullStrings {}

    void localClass() {
        // :: error: (declaration.inconsistent.supertype.arguments)
        class Local extends ArrayList<String> implements NullableList<String> {}
    }

    // The type parameter of Supplier is covariant, so Supplier<String> is a subtype of
    // Supplier<@Nullable String>. See InheritedCovariantTypeArguments.java.
    interface NullableSupplier extends Supplier<@Nullable String> {}

    abstract static class StringSupplier implements Supplier<String>, NullableSupplier {}

    // A raw type has no type arguments to compare.
    @SuppressWarnings("rawtypes")
    abstract static class RawList extends ArrayList implements List {}
}
