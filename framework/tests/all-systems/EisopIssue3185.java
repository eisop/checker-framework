// @below-java9-jdk-skip-test
// Test case for https://github.com/eisop/checker-framework/issues/3185 :
// an intersection type can be a functional interface although none of its components is one.

public class EisopIssue3185 {
    interface C {
        void c();
    }

    interface A extends C {
        void a();
    }

    interface B extends C {
        default void c() {}
    }

    <T extends Object & A & B> void consume(T arg) {}

    static void run() {}

    void methodReference() {
        consume(EisopIssue3185::run);
    }

    void lambda() {
        Object o = (A & B) () -> {};
    }

    void castMethodReference() {
        Object o = (A & B) EisopIssue3185::run;
    }
}
