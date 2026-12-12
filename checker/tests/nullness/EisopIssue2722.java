// The type of this in a field initializer or initializer block keeps the annotations written on the
// uses of type variables in the bounds of the type parameters of the class, as @Nullable E in
// F extends @Nullable E.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2722 {
    static class Box<T extends @Nullable Object> {
        T content;

        Box(T content) {
            this.content = content;
        }
    }

    static class LabeledBox<E extends Object, F extends @Nullable E> extends Box<F> {
        // :: error: (assignment.type.incompatible)
        Object label = this.content;

        // :: error: (assignment.type.incompatible)
        Object label2 = content;

        Object label3;

        {
            // :: error: (assignment.type.incompatible)
            label3 = this.content;
        }

        Object label4;

        LabeledBox(F content) {
            super(content);
            // :: error: (assignment.type.incompatible)
            label4 = this.content;
        }
    }

    static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    static class Reader<T extends Object, U extends Pair<T, @Nullable T>> extends Box<U> {
        // :: error: (assignment.type.incompatible)
        Object second = this.content.second;
        Object first = this.content.first;

        Reader(U u) {
            super(u);
        }
    }

    // No false override.receiver.invalid for the implicit receiver of an override.
    static class FalseOverride<E extends Object, F extends @Nullable E> {
        @Override
        public String toString() {
            return "";
        }
    }
}
