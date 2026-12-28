import org.checkerframework.checker.nullness.qual.Nullable;

abstract class SourcePathEnclosingOwner extends SourcePathEnclosingOuter<String> {
    abstract class Explicit<E> extends SourcePathEnclosingOuter<@Nullable String>.Inner<E> {
        Explicit(SourcePathEnclosingOuter<@Nullable String> outer) {
            outer.super();
        }
    }

    // The annotation is not on a type argument of the enclosing type.
    abstract class Implicit extends Inner<@Nullable Integer> {}

    static class NullableOuter extends SourcePathEnclosingOuter<@Nullable String> {
        abstract class Inherited<E> extends Inner<E> {}
    }

    static class NullableDeepOwner extends SourcePathEnclosingOuter<@Nullable String> {
        abstract class MidOwner extends Mid<Integer> {
            // Only the type argument of Mid is written.
            abstract class DeepSub extends Mid<@Nullable Integer>.Deep {
                DeepSub(Mid<@Nullable Integer> mid) {
                    mid.super();
                }
            }
        }
    }
}
