// The receiver of Optional.ifPresent is present in the lambda, also if it is a call to a pure
// method whose arguments the CFG passes in an implicit array. An argument that is boxed can be
// another object in the lambda.

import org.checkerframework.dataflow.qual.Pure;

import java.util.Optional;

public class EisopIssue2771 {
    @Pure
    Optional<String> varargs(String... ks) {
        return Optional.empty();
    }

    @Pure
    Optional<String> boxed(Integer i) {
        return Optional.empty();
    }

    void useVarargs(String a, String b) {
        varargs(a, b).ifPresent(v -> varargs(a, b).get().length());
        // :: error: (method.invocation.invalid)
        varargs(a, b).ifPresent(v -> varargs(b, a).get().length());
    }

    void useBoxed(int a) {
        // :: error: (method.invocation.invalid)
        boxed(a).ifPresent(v -> boxed(a).get().length());
    }
}
