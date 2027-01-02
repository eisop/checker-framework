// An unqualified field access or method call has the same receiver as the one written with an
// explicit `this`, `super`, or `Outer.this`, so refinements and contracts must carry over between
// them. Covers inherited members in subclasses, anonymous, local, and inner classes, lambdas, and
// enum constant bodies.
//
// The `need*` methods are side-effect-free so that a call to one keeps the refinements for the
// next.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue2835Receivers {
    static class Super {
        @Nullable Object f;
        @MonotonicNonNull Object g;

        @SideEffectFree
        @RequiresNonNull("f")
        void needF() {}

        @SideEffectFree
        @RequiresNonNull("this.f")
        void needThisF() {}

        @EnsuresNonNull("f")
        void setF() {
            f = new Object();
        }

        @EnsuresNonNullIf(result = true, expression = "f")
        boolean hasF() {
            return f != null;
        }

        @Pure
        @Nullable Object m() {
            return f;
        }

        @SideEffectFree
        @RequiresNonNull("m()")
        void needM() {}

        @EnsuresNonNullIf(result = true, expression = "m()")
        boolean hasM() {
            return m() != null;
        }

        @SideEffectFree
        @RequiresNonNull("#1")
        void needArg(@Nullable Object o) {}
    }

    static class Sub extends Super {
        void fields() {
            if (f != null) {
                needF();
                this.needF();
                super.needF();
            }
            if (this.f != null) {
                needF();
            }
            if (super.f != null) {
                needF();
            }
            if (g != null) {
                this.g.toString();
            }
            if (this.g != null) {
                g.toString();
            }
            f = new Object();
            needThisF();
        }

        void postconditions() {
            setF();
            f.toString();
            this.f.toString();
            needF();
        }

        void postconditionsThis() {
            this.setF();
            f.toString();
            needF();
        }

        void postconditionsSuper() {
            super.setF();
            f.toString();
        }

        void conditionalPostconditions() {
            if (hasF()) {
                f.toString();
                this.f.toString();
            }
            if (this.hasF()) {
                f.toString();
            }
        }

        void pureCalls() {
            if (m() != null) {
                m().toString();
                this.m().toString();
                // super.m() calls the implementation of the superclass without dynamic dispatch;
                // m() dispatches to an override in a subclass of this class, if there is one.
                // :: error: (dereference.of.nullable)
                super.m().toString();
                needM();
                this.needM();
            }
            if (this.m() != null) {
                m().toString();
                needM();
            }
            if (super.m() != null) {
                // :: error: (dereference.of.nullable)
                m().toString();
            }
            if (hasM()) {
                m().toString();
                this.m().toString();
                needM();
            }
            if (m() != null) {
                super.needM();
            }
            if (super.m() != null) {
                // :: error: (contracts.precondition.not.satisfied)
                super.needM();
            }
            // The contract of super.hasM() is about m(), which dispatches dynamically.
            if (super.hasM()) {
                m().toString();
                needM();
                super.needM();
                // :: error: (dereference.of.nullable)
                super.m().toString();
            }
        }

        void arguments() {
            if (m() != null) {
                needArg(m());
                needArg(this.m());
                this.needArg(m());
            }
            if (this.m() != null) {
                needArg(m());
            }
        }

        void anonymous() {
            Object o =
                    new Super() {
                        void u() {
                            if (f != null) {
                                needF();
                            }
                            if (m() != null) {
                                needM();
                            }
                            setF();
                            f.toString();
                            this.f.toString();
                            if (hasM()) {
                                m().toString();
                            }
                        }
                    };
        }

        void local() {
            class Local extends Super {
                void u() {
                    if (f != null) {
                        needF();
                    }
                    if (m() != null) {
                        needM();
                    }
                }
            }
        }

        void lambda() {
            Runnable r =
                    () -> {
                        if (f != null) {
                            needF();
                        }
                        if (m() != null) {
                            needM();
                        }
                        if (hasM()) {
                            m().toString();
                        }
                    };
        }

        class Inner {
            void enclosingMembers() {
                if (f != null) {
                    needF();
                }
                if (m() != null) {
                    needM();
                }
                setF();
                f.toString();
                Sub.this.f.toString();
                if (hasM()) {
                    m().toString();
                    Sub.this.m().toString();
                }
                if (Sub.this.hasM()) {
                    m().toString();
                }
                if (m() != null) {
                    needArg(m());
                    needArg(Sub.this.m());
                }
            }
        }
    }

    static class Generic<T> {
        @Nullable T f;

        @Pure
        @Nullable T m() {
            return f;
        }

        @SideEffectFree
        @RequiresNonNull("m()")
        void needM() {}

        @EnsuresNonNullIf(result = true, expression = "m()")
        boolean hasM() {
            return m() != null;
        }
    }

    static class GenericSub extends Generic<String> {
        void pureCalls() {
            if (m() != null) {
                needM();
                this.needM();
            }
            if (this.m() != null) {
                needM();
            }
            if (hasM()) {
                m().toString();
                this.m().toString();
                needM();
            }
        }
    }

    enum E {
        X {
            void u() {
                if (f != null) {
                    needF();
                }
                if (m() != null) {
                    needM();
                }
                if (hasM()) {
                    m().toString();
                }
            }
        },
        Y;

        @Nullable Object f;

        @Pure
        @Nullable Object m() {
            return f;
        }

        @SideEffectFree
        @RequiresNonNull("f")
        void needF() {}

        @SideEffectFree
        @RequiresNonNull("m()")
        void needM() {}

        @EnsuresNonNullIf(result = true, expression = "m()")
        boolean hasM() {
            return m() != null;
        }

        void u() {}
    }

    // An inner class whose superclass is the inner class of the outer class's superclass.
    static class Outer {
        @Nullable Object f;

        @Pure
        @Nullable Object m() {
            return f;
        }

        class Inner {
            @EnsuresNonNull("f")
            void ens() {
                f = new Object();
            }

            @RequiresNonNull("f")
            void req() {}

            @EnsuresNonNullIf(result = true, expression = "m()")
            boolean has() {
                return m() != null;
            }
        }
    }

    static class Outer2 extends Outer {
        class Inner2 extends Inner {
            void use() {
                ens();
                f.toString();
                req();
                if (has()) {
                    m().toString();
                }
            }

            void refine() {
                if (f != null) {
                    req();
                }
            }
        }
    }
}
