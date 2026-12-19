// The Nullness Checker checks code that Lombok has changed in the same invocation of javac,
// without running delombok first.
// On JDK 8, a checker after Lombok checks only the classes that Lombok does not claim.
// @below-java9-jdk-skip-test

@lombok.Builder
class LombokBuilder {
    @lombok.NonNull Object foo;
    @lombok.NonNull Object bar;

    static void test() {
        // :: error: (argument.type.incompatible)
        builder().foo(null).build();
    }
}
