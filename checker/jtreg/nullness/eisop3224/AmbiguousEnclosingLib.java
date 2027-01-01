import org.checkerframework.checker.nullness.qual.Nullable;

abstract class AmbiguousEnclosingLib<T, U> {
    abstract class Inner {
        abstract T first();

        abstract U second();
    }

    abstract class Mid<M> {
        abstract class Deep {
            abstract U outer();

            abstract M mid();
        }
    }

    abstract static class Swap<A, B> extends AmbiguousEnclosingLib<B, A> {}

    abstract static class Owner extends AmbiguousEnclosingLib<@Nullable String, String> {
        // The position of the annotation in the class file is that in Swap.
        abstract class Swapped extends Swap<String, @Nullable String>.Inner {
            Swapped(Swap<String, @Nullable String> s) {
                s.super();
            }
        }
    }

    abstract static class NullableOwner extends AmbiguousEnclosingLib<String, @Nullable String> {
        // These two classes have the same signature and annotations in the class file.
        abstract class Written
                extends AmbiguousEnclosingLib<String, String>.Mid<@Nullable Integer>.Deep {
            Written(AmbiguousEnclosingLib<String, String>.Mid<@Nullable Integer> m) {
                m.super();
            }
        }

        abstract class Simple extends Mid<@Nullable Integer>.Deep {
            Simple(Mid<@Nullable Integer> m) {
                m.super();
            }
        }
    }
}
