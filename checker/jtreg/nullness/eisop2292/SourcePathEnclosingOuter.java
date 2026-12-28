abstract class SourcePathEnclosingOuter<T> {
    abstract class Inner<E> {
        abstract T get();
    }

    abstract class Mid<M> {
        abstract class Deep {
            abstract T outer();

            abstract M mid();
        }
    }
}
