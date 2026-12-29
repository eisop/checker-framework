// The Called Methods Checker checks code that Lombok has changed in the same invocation of javac,
// without running delombok first.
// Lombok claims all annotations of the first round of annotation processing, so javac first runs
// the checker in the second round. On JDK 8, the checker cannot recover the root elements of the
// first round, so it does not check this class.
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
