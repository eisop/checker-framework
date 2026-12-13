// The type of this in a field initializer or initializer block keeps the annotations written on the
// uses of type variables in the bounds of the type parameters of the class, as @Untainted E in
// F extends @Untainted E, so a read through this is not a false positive.

import org.checkerframework.checker.tainting.qual.Untainted;

public class EisopIssue2722 {
    static class Box<T> {
        T content;

        Box(T content) {
            this.content = content;
        }
    }

    static class CleanBox<E, F extends @Untainted E> extends Box<F> {
        @Untainted Object label = this.content;

        @Untainted Object label2 = content;

        @Untainted Object label3;

        {
            label3 = this.content;
        }

        @Untainted Object label4;

        CleanBox(F content) {
            super(content);
            label4 = this.content;
        }
    }

    // An annotated use of a type variable in its own bound.
    static class SelfBound<C extends SelfBound<@Untainted C>> {}
}
