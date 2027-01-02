// Test case for https://github.com/eisop/checker-framework/issues/3256 :
// if a later argument changes the value of the receiver, then the called method is not one that was
// called on the new value.

import org.checkerframework.checker.calledmethods.qual.CalledMethods;
import org.checkerframework.common.returnsreceiver.qual.This;

class EisopIssue3256 {
    static class Builder {
        @This Builder a(Object o) {
            return this;
        }

        @This Builder b(Object o) {
            return this;
        }

        void build(@CalledMethods({"a", "b"}) Builder this) {}
    }

    static class Setter {
        void set(Object o) {}

        void build(@CalledMethods("set") Setter this) {}
    }

    void receiver(Setter setter, Setter other) {
        setter.set(setter = other);
        // :: error: (finalizer.invocation.invalid)
        setter.build();
    }

    void receiverUnchanged(Setter setter, Setter other) {
        setter.set(other = setter);
        setter.build();
    }

    Object compute() {
        return "";
    }

    void later(Builder builder, Builder other) {
        builder.a("").b(builder = other);
        // :: error: (finalizer.invocation.invalid)
        builder.build();
    }

    // `compute` has no purity annotation, so it might change the value of the call `builder.a("")`.
    // The assignment changes the value of `builder`.
    void laterInChain(Builder builder, Builder other) {
        builder.a("").a(compute()).b(builder = other);
        // :: error: (finalizer.invocation.invalid)
        builder.build();
    }

    void unchanged(Builder builder, Builder other) {
        builder.a("").b(other = builder);
        builder.build();
    }

    // `compute` might change the value of the call `builder.a(...)`, but not that of the parameter
    // `builder`.
    void chain(Builder builder) {
        builder.a(compute()).b(compute());
        builder.build();
    }

    void inChain() {
        new Builder().a(compute()).b(compute()).build();
    }
}
