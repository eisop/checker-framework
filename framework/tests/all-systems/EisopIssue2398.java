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
}
