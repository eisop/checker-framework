// The type arguments in an extends or implements clause are checked against the bounds of the type
// parameters with the defaults of the class that declares the clause, also if the clause is a
// qualified name.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.DefaultQualifier;

class EisopIssue3021Bounds {
    static class Outer<T extends @NonNull Object> {
        class Inner {}

        @DefaultQualifier(Nullable.class)
        class NullableInner {}

        class GenericInner<U extends @NonNull Object> {}
    }

    // The defaults of NullableInner do not apply to String.
    static class DefaultOfInner extends Outer<String>.NullableInner {
        DefaultOfInner(Outer<String> outer) {
            outer.super();
        }
    }

    @DefaultQualifier(Nullable.class)
    static class DefaultOfSubclass
            // :: error: (type.argument.type.incompatible)
            extends Outer<String>.Inner {
        DefaultOfSubclass(@NonNull Outer<@NonNull String> outer) {
            // :: error: (enclosingexpr.type.incompatible)
            outer.super();
        }
    }

    @DefaultQualifier(Nullable.class)
    static class ExplicitNonNull extends Outer<@NonNull String>.Inner {
        ExplicitNonNull(@NonNull Outer<@NonNull String> outer) {
            outer.super();
        }
    }

    static class ExplicitNullable
            // :: error: (type.argument.type.incompatible)
            extends Outer<@Nullable String>.Inner {
        ExplicitNullable(Outer<String> outer) {
            // :: error: (enclosingexpr.type.incompatible)
            outer.super();
        }
    }

    static class GenericInnerNonNull extends Outer<String>.GenericInner<String> {
        GenericInnerNonNull(Outer<String> outer) {
            outer.super();
        }
    }

    @DefaultQualifier(Nullable.class)
    static class GenericInnerNullable
            extends Outer<
                                    // :: error: (type.argument.type.incompatible)
                                    String>
                            .GenericInner<
                    // :: error: (type.argument.type.incompatible)
                    String> {
        GenericInnerNullable(@NonNull Outer<@NonNull String> outer) {
            // :: error: (enclosingexpr.type.incompatible)
            outer.super();
        }
    }

    // The type arguments of the enclosing type are not written in these creations. They are those
    // of
    // the enclosing instance, whatever the defaults are.
    Object anonymous(Outer<String> outer) {
        return outer.new NullableInner() {};
    }

    @DefaultQualifier(Nullable.class)
    static class AnonymousWithDefault {
        Object inner(@NonNull Outer<@NonNull String> outer) {
            return outer.new Inner() {};
        }

        Object genericInner(@NonNull Outer<@NonNull String> outer) {
            return outer.new GenericInner<@NonNull String>() {};
        }

        Object genericInnerDefault(@NonNull Outer<@NonNull String> outer) {
            // :: error: (type.argument.type.incompatible)
            return outer.new GenericInner<String>() {};
        }
    }
}
