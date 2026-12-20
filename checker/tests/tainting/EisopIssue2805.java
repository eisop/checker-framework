// The receiver of an unbound method reference keeps the qualifier that the class gives it; the
// qualifier of the reference type as written is not checked here, as for a lambda.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.DefaultQualifier;

import java.util.function.Function;

public class EisopIssue2805 {
    static class Box<T> {
        int size() {
            return 0;
        }
    }

    static <A> int app(A a, Function<A, Integer> f) {
        throw new Error();
    }

    @DefaultQualifier(Untainted.class)
    static class Inner {
        void scopedDefault(@Tainted Box<@Tainted String> b) {
            app(b, Box<@Tainted String>::size);
        }
    }

    int explicit(@Tainted Box<String> b) {
        return app(b, @Untainted Box<String>::size);
    }
}
