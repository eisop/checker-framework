import org.checkerframework.checker.nullness.qual.Nullable;

abstract class Owner extends Outer<String> {
    abstract class Explicit<E> extends Outer<@Nullable String>.Inner<E> {
        Explicit(Outer<@Nullable String> outer) {
            outer.super();
        }
    }

    static class NullableOuter extends Outer<@Nullable String> {
        abstract class Inherited<E> extends Inner<E> {}
    }
}
