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

    static class Holder<X extends @Nullable Object> {
        X x;

        Holder(X x) {
            this.x = x;
        }
    }

    // An annotated use of a type variable in a wildcard bound.
    static class WildcardBound<S extends Object, T extends Holder<? extends @Nullable S>>
            extends Box<T> {
        WildcardBound(T t) {
            super(t);
        }

        // :: error: (dereference.of.nullable)
        int hash = this.content.x.hashCode();
    }

    // No false override.receiver.invalid for the implicit receiver of an override.
    static class FalseOverride<E extends Object, F extends @Nullable E> {
        @Override
        public String toString() {
            return "";
        }
    }

    // The type of the enclosing instance in inner, anonymous and local classes.
    static class Outer<E extends Object, F extends @Nullable E> {
        F f;

        Outer(F f) {
            this.f = f;
        }

        class Inner {
            Object read() {
                // :: error: (return.type.incompatible)
                return Outer.this.f;
            }
        }

        Object anonymous() {
            return new Object() {
                // :: error: (assignment.type.incompatible)
                Object o = Outer.this.f;
            };
        }

        Object local() {
            class Local {
                // :: error: (assignment.type.incompatible)
                Object o = Outer.this.f;
            }
            return new Local();
        }
    }
}
