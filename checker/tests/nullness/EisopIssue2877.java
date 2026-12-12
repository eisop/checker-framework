// The bounds of a wildcard written in the target type of a cast are validated, as are those of a
// wildcard written elsewhere, and so are the type arguments written in a wildcard bound.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;
import java.util.Map;

public class EisopIssue2877 {
    static class Box<A extends @NonNull Object> {}

    @SuppressWarnings("unchecked")
    void cast(Object o) {
        // :: error: (bound.type.incompatible)
        Object c = (List<@NonNull ? super @Nullable String>) o;
        // :: error: (bound.type.incompatible)
        List<@NonNull ? super @Nullable String> f = null;
        Object ok = (List<@Nullable ? super @Nullable String>) o;
        // :: error: (type.argument.type.incompatible)
        Object upper = (List<? extends Box<@Nullable String>>) o;
        // :: error: (type.argument.type.incompatible)
        Object lower = (List<? super Box<@Nullable String>>) o;
        Object unbounded = (List<?>) o;
    }

    // The type arguments in the bound of a wildcard in other positions.
    // :: error: (type.argument.type.incompatible)
    void direct(List<Box<@Nullable String>> list) {}

    // :: error: (type.argument.type.incompatible)
    void upper(List<? extends Box<@Nullable String>> list) {}

    // :: error: (type.argument.type.incompatible)
    void lower(List<? super Box<@Nullable String>> list) {}

    // The bound of the type parameter is the implicit upper bound of a lower-bounded wildcard.
    @SuppressWarnings("unchecked")
    void implicitBound(Object o) {
        // :: error: (bound.type.incompatible)
        Object b = (Box<? super @Nullable String>) o;
        Object ok = (Box<? super String>) o;
    }

    // Two spellings of the same dependent-type expression are the same.
    @SuppressWarnings("unchecked")
    void dependentTypes(Object o, Map<String, String> map) {
        Object a = (List<@KeyFor("map") ? super @KeyFor("#2") String>) o;
        Object b = (List<@KeyFor("map") ? extends @KeyFor("map") String>) o;
    }
}
