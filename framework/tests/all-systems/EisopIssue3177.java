// The upper bound of the capture of `? extends B` is the intersection type `B & Named`.  Members of
// the bound of B are used through it.

import java.util.function.Consumer;

public class EisopIssue3177 {
    interface Named {}

    interface Box<T extends Named> {
        T get();

        void each(Consumer<T> c);
    }

    static <B extends Comparable<String>> int call(Box<? extends B> b, String s) {
        return b.get().compareTo(s);
    }

    static <B extends Comparable<C>, C extends B> int recursive(Box<? extends C> b, C c) {
        return b.get().compareTo(c);
    }

    static <B extends Iterable<String>> void enhancedFor(Box<? extends B> b) {
        for (String s : b.get()) {}
    }

    static <B extends AutoCloseable> void tryWithResources(Box<? extends B> b) throws Exception {
        try (AutoCloseable r = b.get()) {}
    }

    static <B> void lambdaParameter(Box<? extends B> b) {
        b.each(e -> {
            B x = e;
            Object o = e;
        });
    }
}
