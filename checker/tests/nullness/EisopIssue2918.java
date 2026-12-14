// Test case for EISOP issue 2918:
// https://github.com/eisop/checker-framework/issues/2918

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2918 {
    interface I<T extends @Nullable Object> {}

    static class Acyc<X extends Y, Y extends @Nullable I<?>> {}

    static class Acyc2<X extends Y, Y extends @NonNull I<?>> {}

    static class Chain<X extends Y, Y extends Z, Z extends @Nullable Object> {}

    void use(
            Acyc<? extends @NonNull Object, ?> a1,
            Acyc<? extends @Nullable Object, ?> a2,
            Acyc<?, ?> a3,
            Acyc<@NonNull ? extends @Nullable Object, ?> a4,
            Acyc<? extends @NonNull Object, ? extends @NonNull I<?>> a5,
            Acyc2<? extends @Nullable Object, ?> b1,
            Chain<? extends @NonNull Object, ?, ?> c1,
            Chain<? extends @NonNull Object, ? extends @Nullable Object, ?> c2) {}
}
