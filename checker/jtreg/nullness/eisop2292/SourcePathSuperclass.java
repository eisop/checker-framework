/*
 * @test
 * @summary A generic superclass that javac reads from the source path and, because of
 *   -implicit:none, does not generate a class file for, keeps its type arguments.  javac erases
 *   the tree of SourcePathBase when it desugars SourcePathSub, which is before
 *   SourcePathSuperclass is checked, and it keeps the erased tree.  jtreg puts the directory of
 *   the test on the source path.
 *
 * @compile -implicit:none -processor org.checkerframework.checker.nullness.NullnessChecker SourcePathSuperclass.java
 */

interface SourcePathIterable<T> {}

interface SourcePathBox {
    int size();
}

// This class has to be declared before SourcePathSuperclass, so that javac desugars it first.
abstract class SourcePathSub<E> extends SourcePathBase<E> {
    SourcePathSub(E e) {
        super(e);
    }
}

public class SourcePathSuperclass {
    static <T> T first(SourcePathIterable<T> it) {
        throw new AssertionError();
    }

    static int supertype(SourcePathSub<SourcePathBox> s) {
        return first(s).size();
    }

    static int nested(SourcePathBase.Nested<SourcePathBox> n) {
        return first(n).size();
    }
}
