// The capture of `? extends B` has the upper bound `B & @Fenum("A") Named`. A value of that type is
// a value of B and a `@Fenum("A")` value.

import org.checkerframework.checker.fenum.qual.Fenum;
import org.checkerframework.checker.fenum.qual.FenumTop;

public class EisopIssue3161 {
    interface Named {
        String name();
    }

    interface Box<T extends @Fenum("A") Named> {
        T get();
    }

    interface UnannotatedBox<T extends Named> {
        T get();
    }

    static void useA(@Fenum("A") Named n) {}

    static void useB(@Fenum("B") Named n) {}

    static <B extends @FenumTop Object> void argument(Box<? extends B> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
    }

    static <B extends @FenumTop Object> B direct(Box<? extends B> b) {
        return b.get();
    }

    static <B extends @FenumTop Object> B local(Box<? extends B> b) {
        B y = b.get();
        return y;
    }

    static <B extends @FenumTop Object> B conditional(Box<? extends B> b, B other, boolean c) {
        return c ? b.get() : other;
    }

    static <B extends @FenumTop Object, C extends B, D extends C> B subtype(Box<? extends D> b) {
        useA(b.get());
        // :: error: (argument.type.incompatible)
        useB(b.get());
        return b.get();
    }

    // A dataflow value cannot express both that a value is one of B and that it has the qualifier
    // of `Named`, see https://github.com/eisop/checker-framework/issues/3176.

    static <B extends @FenumTop Object> void localOfOtherBound(Box<? extends B> b) {
        Named x = b.get();
        // TODO: This is a false positive, see
        // https://github.com/eisop/checker-framework/issues/3176.
        // :: error: (argument.type.incompatible)
        useA(x);
        // :: error: (argument.type.incompatible)
        useB(x);
    }

    static <B> void withoutAnnotations(UnannotatedBox<? extends B> b) {
        b.get().name();
        Named x = b.get();
        // TODO: This is a false positive, see
        // https://github.com/eisop/checker-framework/issues/3176.
        // :: error: (method.invocation.invalid)
        x.name();
    }

    // The captured type has the same Java type and the same upper bound as above, but its values
    // are not values of B.

    static <B extends @FenumTop Object> B annotated(Box<? extends @Fenum("A") B> b) {
        // :: error: (return.type.incompatible)
        return b.get();
    }

    static <B extends @FenumTop Object> B annotatedLocal(Box<? extends @Fenum("A") B> b) {
        B y = b.get();
        // :: error: (return.type.incompatible)
        return y;
    }

    static <B extends @FenumTop Object> void annotatedLocalOfOtherBound(
            Box<? extends @Fenum("A") B> b) {
        Named x = b.get();
        useA(x);
        // :: error: (argument.type.incompatible)
        useB(x);
    }

    // Other values are not `@Fenum("A")` values.

    static <B extends @FenumTop Named> void typeVariable(B b) {
        // :: error: (argument.type.incompatible)
        useA(b);
    }

    static void declared(Named unqualified) {
        // :: error: (argument.type.incompatible)
        useA(unqualified);
    }
}
