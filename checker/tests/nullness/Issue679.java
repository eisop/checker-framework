import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

// Testcase for Issue #679
// https://github.com/typetools/checker-framework/issues/679
public class Issue679 {
    interface Interface<T> {}

    class B implements Interface<@NonNull Number> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    class A extends B implements Interface<@Nullable Number> {}
}
