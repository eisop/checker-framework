// An annotated simple name of a generic member class, as @Nullable Inner<Integer> in a subclass of
// Outer<@Nullable String>, has the enclosing type Outer<@Nullable String> in the method body and in
// the method signature.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class EisopIssue2746AnnotatedName {
    static class Outer<V extends @Nullable Object> {
        class Inner<W> {}
    }

    static class Sub extends Outer<@Nullable String> {
        List<@Nullable Inner<Integer>> identity(List<@Nullable Inner<Integer>> x) {
            return x;
        }

        void use(List<Outer<@Nullable String>.@Nullable Inner<Integer>> values) {
            List<Outer<@Nullable String>.@Nullable Inner<Integer>> result = identity(values);
        }

        <X extends @Nullable Inner<Integer>> void bounded(X value) {}

        void useBound(Outer<@Nullable String>.@Nullable Inner<Integer> value) {
            bounded(value);
        }

        List<Inner<Integer>> plain(List<Inner<Integer>> value) {
            return value;
        }
    }
}
