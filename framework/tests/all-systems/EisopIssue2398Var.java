// @below-java10-jdk-skip-test

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.Scanner;

// The type argument inferred for a type variable in the throws clause of a functional interface,
// observed through var: RuntimeException if the lambda throws no checked exception, and the
// exceptions of the implicit call to close in a try-with-resources statement otherwise.
public class EisopIssue2398Var {
    interface Op<X extends Throwable> {
        void run() throws X;
    }

    // The Lock Checker requires a different receiver annotation on an override of close.
    @SuppressWarnings("lock:override.receiver.invalid")
    interface Resource<E extends Exception> extends AutoCloseable {
        @Override
        void close() throws E;
    }

    static <X extends Throwable> X thrown(Op<X> op) {
        throw new Error();
    }

    static <E extends Exception> Resource<E> resource() {
        throw new Error();
    }

    void nothing() {
        var e = thrown(() -> {});
        RuntimeException r = e;
    }

    void close() {
        var e1 =
                thrown(() -> {
                    try (Reader r = new StringReader("")) {}
                });
        IOException io1 = e1;
        var e2 =
                thrown(() -> {
                    try (Resource<IOException> r = resource()) {}
                });
        IOException io2 = e2;
        var e3 =
                thrown(() -> {
                    try (Scanner s = new Scanner("")) {}
                });
        RuntimeException r3 = e3;
    }
}
