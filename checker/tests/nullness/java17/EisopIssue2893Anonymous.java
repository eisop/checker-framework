// @below-java17-jdk-skip-test

// Test case for EISOP issue #2893:
// https://github.com/eisop/checker-framework/issues/2893

// An anonymous diamond, which needs Java 9, whose argument is an erased generic method invocation.
@SuppressWarnings({"unchecked", "rawtypes"})
class EisopIssue2893Anonymous {
    static class Box<T> {
        <M> M gm(M m) {
            return m;
        }
    }

    static class Gen<T> {
        <M> Gen(M m, T t) {}
    }

    static <T> T id(T t) {
        return t;
    }

    void anonymous(Box rb) {
        id(new Gen<>(rb.gm(id("x")), "y") {});
    }
}
