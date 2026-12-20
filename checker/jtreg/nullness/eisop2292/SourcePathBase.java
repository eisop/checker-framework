// Not a test by itself: SourcePathSuperclass.java reads this file from the source path.
abstract class SourcePathBase<E> implements SourcePathIterable<E> {
    SourcePathBase(E e) {}

    // javac erases the tree of a nested class along with that of its enclosing class.
    static class Nested<F> implements SourcePathIterable<F> {}
}
