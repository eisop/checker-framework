// Test case for eisop#2294: override checks and member accesses in an inner class that extends its
// outer class with a type argument that refers to the outer class's type variable.

import java.util.Set;

import viewpointtest.quals.*;

public class Issue2294<V> {
    V get() {
        return null;
    }

    void put(V v) {}

    // The supertype Issue2294<Set<V>> refers to the type variable V of the enclosing instance.
    class Inner extends Issue2294<Set<V>> {
        @Override
        Set<V> get() {
            return null;
        }

        @Override
        void put(Set<V> v) {}
    }

    // The overrider's types nest the type variable one level deeper.
    static class Nested<V> {
        Set<V> get() {
            return null;
        }

        class Inner extends Nested<Set<V>> {
            @Override
            Set<Set<V>> get() {
                return null;
            }
        }
    }

    // Qualifiers on the uses of the type variable are kept after substitution.
    static class Qualified<V> {
        @A V getA() {
            return null;
        }

        @B V getB() {
            return null;
        }

        void putA(@A V v) {}

        class Inner extends Qualified<Set<V>> {
            @Override
            @A Set<V> getA() {
                return null;
            }

            @Override
            // :: error: (override.return.invalid)
            @A Set<V> getB() {
                return null;
            }

            @Override
            void putA(@A Set<V> v) {}
        }

        class WrongParam extends Qualified<Set<V>> {
            @Override
            // :: error: (override.param.invalid)
            void putA(@B Set<V> v) {}
        }
    }

    // A qualifier on the type argument of the supertype is substituted for the type variable.
    static class QualifiedArgument<V> {
        V get() {
            return null;
        }

        class InnerA extends QualifiedArgument<@A Set<V>> {
            @Override
            @A Set<V> get() {
                return null;
            }
        }

        class InnerB extends QualifiedArgument<@A Set<V>> {
            @Override
            // :: error: (override.return.invalid)
            @B Set<V> get() {
                return null;
            }
        }

        void use(InnerA a) {
            @A Set<V> s = a.get();
            // :: error: (assignment.type.incompatible)
            @B Set<V> t = a.get();
        }

        // Inherited does not override get(), so its return type is the type argument substituted
        // into the declaration of get() in QualifiedArgument.
        class Inherited extends QualifiedArgument<@A Set<V>> {}

        void useInherited(Inherited a) {
            @A Set<V> s = a.get();
            // :: error: (assignment.type.incompatible)
            @B Set<V> t = a.get();
        }

        // A qualifier on a concrete type argument of the enclosing type survives the substitution
        // into the nested Set, whose type argument is invariant.
        void useConcrete(QualifiedArgument<@B String>.InnerA a) {
            @A Set<@B String> s = a.get();
            // :: error: (assignment.type.incompatible)
            @A Set<@A String> t = a.get();
        }
    }

    // A receiver-dependent qualifier in the overridden method is adapted to the overrider's
    // receiver.
    static class ReceiverDependent<V> {
        @ReceiverDependentQual V get(@ReceiverDependentQual ReceiverDependent<V> this) {
            return null;
        }

        // The diagnostics for the default constructor of an @A class are not the subject here.
        @SuppressWarnings({"inconsistent.constructor.type", "super.invocation.invalid"})
        @A class Inner extends ReceiverDependent<Set<V>> {
            @Override
            @A Set<V> get(ReceiverDependent<V>.@A Inner this) {
                return null;
            }
        }

        // The diagnostics for the default constructor of an @A class are not the subject here.
        @SuppressWarnings({"inconsistent.constructor.type", "super.invocation.invalid"})
        @A class Wrong extends ReceiverDependent<Set<V>> {
            @Override
            // :: error: (override.return.invalid)
            @B Set<V> get(ReceiverDependent<V>.@A Wrong this) {
                return null;
            }
        }
    }
}
