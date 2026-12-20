import java.io.IOException;
import java.io.Reader;
import java.util.concurrent.Callable;

// Type argument inference for a lambda whose functional interface throws a type variable.
public class EisopIssue2398 {
    interface Op<X extends Throwable> {
        void run() throws X;
    }

    static <X extends Throwable> void run(Op<X> op) throws X {
        op.run();
    }

    static <X extends Throwable> X thrown(Op<X> op) {
        throw new Error();
    }

    static Reader open() throws IOException {
        throw new IOException();
    }

    void emptyTry() {
        run(() -> {
            try {
            } finally {
            }
        });
        run(() -> {
            try {
            } catch (RuntimeException e) {
            }
        });
    }

    void caught() {
        RuntimeException e1 =
                thrown(() -> {
                    try {
                        throw new IOException();
                    } catch (IOException e) {
                    }
                });
        // The catch clause also catches the exceptions of the resources and of close.
        RuntimeException e2 =
                thrown(() -> {
                    try (Reader r = open()) {
                    } catch (IOException e) {
                    }
                });
    }

    void nested() {
        // The exceptions of a nested lambda or of a method of an anonymous class are not thrown
        // by the enclosing lambda.
        RuntimeException e1 =
                thrown(() -> {
                    Callable<Object> c =
                            () -> {
                                throw new IOException();
                            };
                });
        RuntimeException e2 =
                thrown(() -> {
                    Object o =
                            new Object() {
                                void m() throws IOException {
                                    throw new IOException();
                                }
                            };
                });
    }

    static void io() throws IOException {}

    static void noThrow() {}

    static <E extends Exception> void generic() throws E {}

    void preciseRethrow() {
        // A final or effectively final exception parameter rethrows only what its try block
        // throws and it catches.
        RuntimeException e1 =
                thrown(() -> {
                    try {
                    } catch (Exception e) {
                        throw e;
                    }
                });
        IOException e2 =
                thrown(() -> {
                    try {
                        io();
                    } catch (Exception e) {
                        throw e;
                    }
                });
        IOException e3 =
                thrown(() -> {
                    try {
                        io();
                    } catch (IOException | RuntimeException e) {
                        throw e;
                    }
                });
        Exception e4 =
                thrown(() -> {
                    try {
                        io();
                    } catch (Exception e) {
                        e = new Exception();
                        throw e;
                    }
                });
    }

    void methodReference() {
        // The exceptions of a method reference are those of the referenced method.
        RuntimeException e1 = thrown(EisopIssue2398::noThrow);
        IOException e2 = thrown(EisopIssue2398::io);
        RuntimeException e3 = thrown(EisopIssue2398::generic);
        run(EisopIssue2398::noThrow);
    }
}
