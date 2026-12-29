import org.checkerframework.checker.nullness.qual.Nullable;

abstract class WrittenEnclosingOwner extends WrittenEnclosingOuter<String> {
    abstract class Explicit<E> extends WrittenEnclosingOuter<@Nullable String>.Inner<E> {
        Explicit(WrittenEnclosingOuter<@Nullable String> outer) {
            outer.super();
        }
    }

    // The annotation is not on a type argument of the enclosing type.
    abstract class Implicit extends Inner<@Nullable Integer> {}

    static class NullableOuter extends WrittenEnclosingOuter<@Nullable String> {
        abstract class Inherited<E> extends Inner<E> {}
    }

    static class NullableDeepOwner extends WrittenEnclosingOuter<@Nullable String> {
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
