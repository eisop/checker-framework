// @below-java14-jdk-skip-test
// A later argument can change the value of an earlier one through a method call that is not
// written.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue3201ImplicitCalls {
    static @Nullable Object field;

    @EnsuresNonNull("#1")
    static void ensure(@Nullable Object o, int other) {
        if (o == null) {
            throw new Error();
        }
    }

    static class Resource implements AutoCloseable {
        @Override
        public void close() {
            field = null;
        }
    }

    static class PureResource implements AutoCloseable {
        @SideEffectFree
        @Override
        public void close() {}
    }

    void tryWithResources(int i) {
        ensure(
                field,
                switch (i) {
                    default -> {
                        try (Resource r = new Resource()) {
                            yield 1;
                        }
                    }
                });
        // :: error: (dereference.of.nullable)
        field.toString();
        ensure(
                field,
                switch (i) {
                    default -> {
                        try (PureResource r = new PureResource()) {
                            yield 1;
                        }
                    }
                });
        field.toString();
    }

    void enhancedFor(int i, Iterable<String> iterable, String[] array) {
        ensure(
                field,
                switch (i) {
                    default -> {
                        for (String s : iterable) {}
                        yield 1;
                    }
                });
        // :: error: (dereference.of.nullable)
        field.toString();
        ensure(
                field,
                switch (i) {
                    default -> {
                        for (String s : array) {}
                        yield 1;
                    }
                });
        field.toString();
    }
}
