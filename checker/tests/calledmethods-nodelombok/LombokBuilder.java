// The Called Methods Checker checks code that Lombok has changed in the same invocation of javac,
// without running delombok first.
// On JDK 8, a checker after Lombok does not check the classes of the first round.
// @below-java9-jdk-skip-test

@lombok.Builder
class LombokBuilder {
    @lombok.NonNull Object foo;
    @lombok.NonNull Object bar;

    static void test() {
        // :: error: (finalizer.invocation.invalid)
        builder().build();
    }

    static void test2() {
        builder().foo(null).bar(null).build();
    }
}
