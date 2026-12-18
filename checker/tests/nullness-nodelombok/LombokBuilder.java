// The Nullness Checker checks code that Lombok has changed in the same invocation of javac,
// without running delombok first.

@lombok.Builder
class LombokBuilder {
    @lombok.NonNull Object foo;
    @lombok.NonNull Object bar;

    static void test() {
        // :: error: (argument.type.incompatible)
        builder().foo(null).build();
    }
}
