// An annotation on one use of a type variable in the bound of another type parameter applies to
// that use only.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

import java.util.List;
import java.util.Map;

public class EisopIssue2723 {
    static class TPair<A, B> {
        A first;
        B second;

        TPair(A a, B b) {
            first = a;
            second = b;
        }
    }

    static class TReader<T, U extends TPair<T, @Untainted T>, V extends TPair<@Untainted T, T>> {
        void m(U u, V v, T t) {
            // :: error: (assignment.type.incompatible)
            @Untainted Object a = u.first;
            @Untainted Object b = u.second;
            @Untainted Object c = v.first;
            // :: error: (assignment.type.incompatible)
            @Untainted Object d = v.second;
        }

        void use() {
            new TReader<
                    String, TPair<String, @Untainted String>, TPair<@Untainted String, String>>();
            new TReader<
                    String,
                    // :: error: (type.argument.type.incompatible)
                    TPair<@Untainted String, @Untainted String>,
                    TPair<@Untainted String, String>>();
        }
    }

    static <T, U extends TPair<@Tainted T, @Untainted T>> void method(U u) {
        // :: error: (assignment.type.incompatible)
        @Untainted Object a = u.first;
        @Untainted Object b = u.second;
    }

    static <T, W extends Map<T, List<@Untainted T>>> void nested(W w, T t) {
        @Untainted Object e = w.get(t).get(0);
        for (T k : w.keySet()) {
            // :: error: (assignment.type.incompatible)
            @Untainted Object f = k;
        }
    }
}
