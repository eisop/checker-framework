// An inner class instance creation whose enclosing instance has a type variable type gets the type
// arguments of the bound of that type variable.
// EisopIssue2749Anonymous.java has the instance creations with a class body.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.io.Serializable;
import java.util.List;

public class EisopIssue2749 {
    static class Outer<V extends @Nullable Object> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class Inner {
            Inner() {}

            Inner(V v) {}

            V get() {
                return f;
            }
        }

        class GInner<W extends @Nullable Object> {
            GInner(W w) {}

            V get() {
                return f;
            }
        }
    }

    static class Sub<S extends @Nullable Object> extends Outer<S> {
        Sub(S f) {
            super(f);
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

    <T extends Sub<@Nullable String>> void inherited(T t) {
        Object o = t.new Inner().get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    void captured(List<? extends Outer<@Nullable String>> l) {
        Object o = l.get(0).new Inner().get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    @SuppressWarnings("unchecked") // javac types the instance creation as raw `Outer.Inner`
    <T extends Outer<String>> void constructorArgument(T t) {
        // :: error: (argument.type.incompatible)
        t.new Inner(null);
    }

    @SuppressWarnings("unchecked") // javac types the instance creation as raw `Outer.Inner`
    <T extends Outer<@Nullable String>> void nullableConstructorArgument(T t) {
        t.new Inner(null);
    }

    <T extends Outer<String>> void nullableReceiver(@Nullable T t) {
        // :: error: (dereference.of.nullable)
        t.new Inner();
    }

    <T extends Outer<@Nullable String>> void diamond(T t) {
        Outer<@Nullable String>.GInner<String> g = t.new GInner<>("");
        Object o = g.get();
        // :: error: (dereference.of.nullable)
        o.toString();
    }

    <T extends Outer<String>> void diamondNonNull(T t) {
        // :: error: (assignment.type.incompatible) :: error: (type.arguments.not.inferred)
        Outer<@Nullable String>.GInner<String> g = t.new GInner<>("");
    }
}
