// The type arguments of an outer class as seen from a member of an inner class: through the
// enclosing type of the receiver, an implicit receiver, a qualified this, and a qualified super,
// also for an inner class that is a subclass of its own outer class, and in the receiver of an
// overrider in such an inner class.

import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EnclosingInstanceTypeArguments {
    class Outer<V extends @Nullable Object> {
        V field;

        Outer(V v) {
            this.field = v;
        }

        V get() {
            return field;
        }

        class Inner<W extends @Nullable Object> {
            V outerGet() {
                return Outer.this.field;
            }

            W id(W w) {
                return w;
            }
        }
    }

    void nullableOuter(Outer<@Nullable String>.Inner<String> inner) {
        // :: error: (dereference.of.nullable)
        inner.outerGet().hashCode();
        inner.id("").hashCode();
    }

    void nonNullOuter(Outer<String>.Inner<@Nullable String> inner) {
        inner.outerGet().hashCode();
        // :: error: (dereference.of.nullable)
        inner.id(null).hashCode();
    }

    void create() {
        Outer<@Nullable String>.Inner<String> inner =
                new Outer<@Nullable String>(null).new Inner<String>();
        // :: error: (argument.type.incompatible)
        new Outer<String>(null).new Inner<String>();
    }

    class Sub extends Outer<@Nullable String> {
        Sub() {
            super(null);
        }

        class Member {
            void implicitReceiver() {
                // :: error: (dereference.of.nullable)
                field.hashCode();
                // :: error: (dereference.of.nullable)
                get().hashCode();
            }

            void qualifiedThis() {
                // :: error: (dereference.of.nullable)
                Sub.this.field.hashCode();
            }

            void qualifiedSuper() {
                // :: error: (dereference.of.nullable)
                Sub.super.get().hashCode();
            }
        }
    }

    class NonNullSub extends Outer<String> {
        NonNullSub() {
            super("");
        }

        class Member {
            void use() {
                field.hashCode();
                get().hashCode();
                NonNullSub.this.field.hashCode();
                NonNullSub.super.get().hashCode();
            }
        }
    }

    interface Source<T extends @Nullable Object> {
        default @Nullable T value() {
            return null;
        }

        default T orElse(T t) {
            return t;
        }
    }

    class Implementer implements Source<String> {
        class Member {
            void qualifiedThis() {
                Implementer.this.orElse("").hashCode();
                // :: error: (dereference.of.nullable)
                Implementer.this.value().hashCode();
            }
        }

        void qualifiedInterfaceSuper() {
            Source.super.orElse("").hashCode();
            // :: error: (dereference.of.nullable)
            Source.super.value().hashCode();
        }
    }

    static class SelfOuter<T extends @Nullable Object> {
        T f;

        SelfOuter(T t) {
            this.f = t;
        }

        T get() {
            return f;
        }

        // The innermost enclosing type that is a subtype of SelfOuter is SubInner itself, but
        // SelfOuter.this is the enclosing instance.
        class SubInner extends SelfOuter<String> {
            SubInner() {
                super("");
            }

            void m() {
                f.hashCode();
                get().hashCode();
                SubInner.this.f.hashCode();
                SubInner.super.get().hashCode();
                // :: error: (dereference.of.nullable)
                SelfOuter.this.f.hashCode();
                // :: error: (dereference.of.nullable)
                SelfOuter.this.get().hashCode();
            }
        }
    }

    static class ReceiverOuter<O extends @Nullable Object> {
        void m(ReceiverOuter<@NonNull O> this) {}

        class Inner extends ReceiverOuter<O> {
            // The overridden receiver ReceiverOuter<@NonNull O> does not fix the type argument of
            // the enclosing type of the overrider's receiver.
            @Override
            // :: error: (override.receiver.invalid)
            void m(ReceiverOuter<@NonNull O>.Inner this) {}
        }
    }
}
