// @below-java21-jdk-skip-test

// The type arguments written in a record pattern cannot be annotated. Their qualifiers are those of
// the matched value, as if the type arguments were not written.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.ArrayList;
import java.util.List;

public class RecordPatternTypeArguments {
    sealed interface Sup<T extends @Nullable Object> permits Box {}

    record Box<T extends @Nullable Object>(T value) implements Sup<T> {}

    record Pair<A extends @Nullable Object, B extends @Nullable Object>(A a, B b) {}

    static void written(Box<@Nullable String> b) {
        if (b instanceof Box<String>(var x)) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
        if (b instanceof Box<String>(String x)) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
    }

    static int inSwitch(Box<@Nullable String> b) {
        return switch (b) {
            // :: error: (dereference.of.nullable)
            case Box<String>(String x) -> x.length();
        };
    }

    static void supertype(Sup<@Nullable String> s) {
        if (s instanceof Box<String>(var x)) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
    }

    static void nested(Box<Pair<String, @Nullable String>> b) {
        if (b instanceof Box<Pair<String, String>>(Pair<String, String>(var x, var y))) {
            x.length();
            // :: error: (dereference.of.nullable)
            y.length();
        }
    }

    static void nestedTypeArgument(Box<List<@Nullable String>> b) {
        // :: error: (assignment.type.incompatible)
        if (b instanceof Box<List<String>>(List<String> l)) {
            l.get(0).length();
        }
        if (b instanceof Box<List<String>>(List<@Nullable String> l)) {
            // :: error: (dereference.of.nullable)
            l.get(0).length();
        }
    }

    static void wildcard(
            Box<? extends @Nullable String> b, Box<@Nullable String> n, Box<String> nonNull) {
        if (b instanceof Box<? extends String>(var x)) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
        if (n instanceof Box<? extends CharSequence>(var x)) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
        if (nonNull instanceof Box<?>(var x)) {
            x.toString();
        }
    }

    static <U extends @Nullable Object> U typeVariable(Box<U> b, Box<@Nullable U> n) {
        if (n instanceof Box<U>(var x)) {
            // :: error: (return.type.incompatible)
            return x;
        }
        if (b instanceof Box<U>(var x)) {
            return x;
        }
        throw new AssertionError();
    }

    static <U extends @Nullable Object> U typeVariableBound(Box<? extends U> b, Box<U> u) {
        if (b instanceof Box<? extends U>(var x)) {
            return x;
        }
        if (u instanceof Box<? extends U>(var x)) {
            return x;
        }
        throw new AssertionError();
    }

    // The bound of the written wildcard has other type arguments than the matched value.
    static void nestedWildcard(
            Box<@Nullable ArrayList<String>> list,
            Box<Box<@Nullable String>> box,
            Box<List<String>> ok) {
        if (list instanceof Box<? extends List<?>>(var x)) {
            // :: error: (dereference.of.nullable)
            x.size();
        }
        if (box instanceof Box<? extends Box<? extends CharSequence>>(var inner)) {
            // :: error: (dereference.of.nullable)
            inner.value().length();
        }
        if (box
                instanceof
                Box<? extends Box<? extends CharSequence>>(Box<? extends CharSequence>(var x))) {
            // :: error: (dereference.of.nullable)
            x.length();
        }
        if (ok instanceof Box<? extends List<? extends CharSequence>>(var x)) {
            x.get(0).length();
        }
    }

    record ListBox<T extends @Nullable Object>(T value, List<T> list) {}

    static void lowerBound(ListBox<@Nullable String> n, ListBox<String> nonNull) {
        if (n instanceof ListBox<? super String>(var x, var l)) {
            // :: error: (dereference.of.nullable)
            x.toString();
            l.add(null);
        }
        if (nonNull instanceof ListBox<? super String>(var x, var l)) {
            x.toString();
            // :: error: (argument.type.incompatible)
            l.add(null);
        }
    }

    static void lowerBoundTypeArgument(
            ListBox<List<@Nullable String>> b, List<String> nonNull, List<@Nullable String> n) {
        if (b instanceof ListBox<? super List<String>>(var x, var l)) {
            l.add(n);
            // :: error: (argument.type.incompatible)
            l.add(nonNull);
        }
    }

    static <U extends @Nullable Object> void typeVariableLowerBound(ListBox<U> b, U u) {
        if (b instanceof ListBox<? super U>(var x, var l)) {
            // :: error: (dereference.of.nullable)
            x.toString();
            l.add(u);
        }
    }

    // The type variable of the written lower bound is a subtype of that of the matched value.
    static <T extends @Nullable Object, U extends T> void otherTypeVariableLowerBound(
            ListBox<T> type, ListBox<? super T> wildcard, U u) {
        if (type instanceof ListBox<? super U>(var x, var l)) {
            // :: error: (dereference.of.nullable)
            x.toString();
            l.add(u);
        }
        if (wildcard instanceof ListBox<? super U>(var x, var l)) {
            l.add(u);
        }
    }

    static <T extends @Nullable Object, U extends @Nullable T> void nullableTypeVariableLowerBound(
            ListBox<T> b, U u) {
        if (b instanceof ListBox<? super U>(var x, var l)) {
            // :: error: (argument.type.incompatible)
            l.add(u);
        }
    }
}
