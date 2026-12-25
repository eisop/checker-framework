// A cast to a primitive type that unboxes a possibly-null value is reported, and so are the errors
// within the expression that is cast and the type that it is cast to.

import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2552 {
    @Nullable Integer boxed(Object o) {
        return null;
    }

    void argument(@Nullable Object n) {
        // :: error: (unboxing.of.nullable) :: error: (dereference.of.nullable)
        int a = (int) boxed(n.toString());
    }

    void receiver(@Nullable EisopIssue2552 n) {
        // :: error: (unboxing.of.nullable) :: error: (dereference.of.nullable)
        int a = (int) n.boxed("");
    }

    void nested(@Nullable Object n) {
        // :: error: (unboxing.of.nullable) :: error: (dereference.of.nullable)
        long a = (long) (int) boxed(n.toString());
    }

    void conditional(@Nullable Object n, @Nullable Integer i) {
        // :: error: (unboxing.of.nullable) :: error: (unboxing.of.nullable)
        // :: error: (dereference.of.nullable)
        int a = (int) (n.hashCode() > 0 ? i : i);
    }

    void annotatedType(@Nullable Integer i, Integer j) {
        // :: error: (unboxing.of.nullable) :: error: (nullness.on.primitive)
        int a = (@Nullable int) i;
        // :: error: (nullness.on.primitive)
        int b = (@Nullable int) j;
    }

    void lambda(@Nullable Integer i) {
        // :: error: (unboxing.of.nullable) :: error: (dereference.of.nullable)
        int a = (int) apply(() -> i.toString());
    }

    @Nullable Integer apply(Runnable r) {
        return null;
    }

    void onlyUnboxing(@Nullable Integer i) {
        // :: error: (unboxing.of.nullable)
        int a = (int) i;
        // :: error: (unboxing.of.nullable)
        int b = (int) boxed("");
    }

    void nonNull(Integer i, @Nullable Object n) {
        int a = (int) i;
        // :: error: (dereference.of.nullable)
        int b = (int) Integer.valueOf(n.hashCode());
    }
}
