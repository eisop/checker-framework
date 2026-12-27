// The upper bound of the capture of `? extends B` is the intersection type `B & Named`.  Members of
// the bound of B are used through it.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Consumer;

public class EisopIssue3177 {
    interface Named {}

    interface Box<T extends @Nullable Named> {
        T get();

        void each(Consumer<T> c);
    }

    interface Source<E extends @Nullable Object> {
        E next();
    }

    interface Resource extends AutoCloseable {
        @Override
        void close();
    }

    static <B extends Source<@Nullable String>> void typeArgument(Box<? extends B> b) {
        // :: error: (dereference.of.nullable)
        b.get().next().toString();
    }

    static <B extends Source<String>> void nonNullTypeArgument(Box<? extends B> b) {
        b.get().next().toString();
    }

    static <B extends @Nullable Source<String>> void nullableReceiver(Box<? extends B> b) {
        // :: error: (dereference.of.nullable)
        b.get().next();
    }

    static <B extends Iterable<@Nullable String>> void enhancedFor(Box<? extends B> b) {
        for (String s : b.get()) {
            // :: error: (dereference.of.nullable)
            s.toString();
        }
    }

    static <B extends @Nullable Iterable<String>> void nullableIterable(Box<? extends B> b) {
        // :: error: (iterating.over.nullable)
        for (String s : b.get()) {
            s.toString();
        }
    }

    static <B extends Resource> void tryWithResources(Box<? extends B> b) {
        try (Resource r = b.get()) {
            r.toString();
        }
    }

    static <B extends @Nullable Object> void lambdaParameter(Box<? extends B> b) {
        b.each(e -> {
            Object o = e;
            // :: error: (dereference.of.nullable)
            o.toString();
            // :: error: (dereference.of.nullable)
            e.toString();
        });
    }

    static <B extends Object> void nonNullLambdaParameter(Box<? extends B> b) {
        b.each(e -> {
            Object o = e;
            o.toString();
            e.toString();
        });
    }

    static <B extends @Nullable Object> void lambdaResult(Box<? extends B> b, Consumer<B> c) {
        b.each(e -> c.accept(e));
    }
}
