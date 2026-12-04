// An inner class instance creation whose enclosing instance has a type variable type gets the type
// arguments of the bound of that type variable.
// EisopIssue2749Anonymous.java has the instance creations with a class body.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;

public class EisopIssue2749 {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            V get() {
                return f;
            }
        }
    }

    <T extends Outer<@Nullable String>> void nullable(T t) {
        Object o = t.new Inner().get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    <T extends Outer<String>> void nonNull(T t) {
        Object o = t.new Inner().get();
        o.toString();
    }

    <T extends Outer<@Nullable String> & Serializable> void intersection(T t) {
        Object o = t.new Inner().get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    <U extends Outer<@Nullable String>, T extends U> void nested(T t) {
        Object o = t.new Inner().get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }
}
