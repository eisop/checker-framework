// An inner class that is a subclass of its own outer class: the type variable V of the outer class
// has the type argument of the enclosing type in the members of the inner class, and the type
// argument of the superclass in the inherited members.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2446<V extends @Nullable Object> {
    V field;

    EisopIssue2446(V v) {
        field = v;
    }

    V get() {
        return field;
    }

    class Inner extends EisopIssue2446<EisopIssue2446<V>> {
        V outerV;

        Inner(EisopIssue2446<V> p, V v) {
            super(p);
            outerV = v;
        }

        EisopIssue2446<V> m() {
            return get();
        }
    }

    static void nullableArgument(EisopIssue2446<@Nullable String>.Inner i) {
        // V of the enclosing type: @Nullable String.
        // :: error: (dereference.of.nullable)
        i.outerV.length();
        // V of the superclass: EisopIssue2446<@Nullable String>.
        i.field.toString();
        i.get().toString();
        i.m().toString();
        // :: error: (dereference.of.nullable)
        i.field.get().length();
        // :: error: (dereference.of.nullable)
        i.m().get().length();
    }

    static void nonNullArgument(EisopIssue2446<String>.Inner i) {
        i.outerV.length();
        i.field.get().length();
        i.m().get().length();
    }
}
