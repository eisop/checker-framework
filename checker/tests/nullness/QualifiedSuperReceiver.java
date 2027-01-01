// The receiver of `Outer.super.m()` is `Outer.this`, also if an inner class has the same superclass
// as Outer, with other type arguments.

import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.function.Supplier;

class QualifiedSuperReceiver {
    static class Base<T extends @Nullable Object> {
        T field;

        Base(T field) {
            this.field = field;
        }

        T get() {
            return field;
        }
    }

    static class NullableOuter extends Base<@Nullable String> {
        NullableOuter() {
            super(null);
        }

        class Inner extends Base<String> {
            Inner() {
                super("");
            }

            void outerSuper() {
                // :: error: (dereference.of.nullable)
                NullableOuter.super.get().length();
                // :: error: (dereference.of.nullable)
                NullableOuter.super.field.length();
                // :: error: (methodref.return.invalid)
                Supplier<String> s = NullableOuter.super::get;
            }

            void innerSuper() {
                super.get().length();
                Inner.super.get().length();
                Supplier<String> s = Inner.super::get;
            }
        }
    }

    static class NonNullOuter extends Base<String> {
        NonNullOuter() {
            super("");
        }

        class Inner extends Base<@Nullable String> {
            Inner() {
                super(null);
            }

            void outerSuper() {
                NonNullOuter.super.get().length();
                NonNullOuter.super.field.length();
                Supplier<String> s = NonNullOuter.super::get;
            }

            void innerSuper() {
                // :: error: (dereference.of.nullable)
                super.get().length();
                // :: error: (dereference.of.nullable)
                Inner.super.get().length();
            }
        }
    }
}
