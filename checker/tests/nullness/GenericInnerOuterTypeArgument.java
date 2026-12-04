// A member of a generic inner class that uses the type variable of the outer class has the type
// argument of the enclosing type of the receiver.

import org.checkerframework.checker.nullness.qual.Nullable;

public class GenericInnerOuterTypeArgument {
    class A<X extends @Nullable Object> {
        X field;

        A(X val) {
            this.field = val;
        }

        class B<Y extends @Nullable Object> {
            X get() {
                return A.this.field;
            }

            Y id(Y y) {
                return y;
            }
        }
    }

    void nullableOuter(A<@Nullable String>.B<String> b) {
        // :: error: (dereference.of.nullable)
        b.get().hashCode();
        b.id("").hashCode();
    }

    void nonNullOuter(A<String>.B<@Nullable String> b) {
        b.get().hashCode();
        // :: error: (dereference.of.nullable)
        b.id(null).hashCode();
    }

    void create() {
        A<@Nullable String>.B<String> b = new A<@Nullable String>(null).new B<String>();
        // :: error: (argument.type.incompatible)
        new A<String>(null).new B<String>();
    }
}
