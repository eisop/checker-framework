// `this` and `Outer.this` are different objects when a nested class and the class that encloses it
// have a common superclass. Also covers the contracts of overridden methods, interfaces, generic
// classes, and postconditions of constructors.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

public class EisopIssue2835Enclosing {
    static class Base {
        @Nullable Object f;

        @Pure
        @Nullable Object m() {
            return f;
        }

        @SideEffectFree
        @RequiresNonNull("m()")
        void needM() {}

        @SideEffectFree
        @RequiresNonNull("#1")
        void needArg(@Nullable Object o) {}

        @EnsuresNonNullIf(result = true, expression = "m()")
        boolean hasM() {
            return m() != null;
        }

        @EnsuresNonNull("m()")
        void ensM() {
            if (m() == null) {
                throw new RuntimeException();
            }
        }
    }

    // The contract of an overridden method is checked against the body of the overriding one.
    static class Overrider extends Base {
        @Override
        boolean hasM() {
            return m() != null;
        }

        @Override
        void ensM() {
            if (this.m() == null) {
                throw new RuntimeException();
            }
        }
    }

    static class BadOverrider extends Base {
        @Override
        boolean hasM() {
            // :: error: (contracts.conditional.postcondition.not.satisfied)
            return true;
        }

        @Override
        // :: error: (contracts.postcondition.not.satisfied)
        void ensM() {}
    }

    static class Outer extends Base {
        void anonymous() {
            Object o =
                    new Base() {
                        void outerThenThis() {
                            if (Outer.this.m() != null) {
                                // :: error: (contracts.precondition.not.satisfied)
                                needM();
                                Outer.this.needM();
                            }
                        }

                        void thisThenOuter() {
                            if (m() != null) {
                                // :: error: (contracts.precondition.not.satisfied)
                                Outer.this.needM();
                                needM();
                            }
                        }

                        void arguments() {
                            if (Outer.this.m() != null) {
                                // :: error: (contracts.precondition.not.satisfied)
                                needArg(m());
                                needArg(Outer.this.m());
                            }
                        }

                        void conditionalPostconditions() {
                            if (Outer.this.hasM()) {
                                // :: error: (dereference.of.nullable)
                                m().toString();
                                Outer.this.m().toString();
                            }
                            if (hasM()) {
                                // :: error: (dereference.of.nullable)
                                Outer.this.m().toString();
                                m().toString();
                            }
                        }

                        void postconditions() {
                            ensM();
                            // :: error: (dereference.of.nullable)
                            Outer.this.m().toString();
                        }

                        void postconditionsOuter() {
                            Outer.this.ensM();
                            // :: error: (dereference.of.nullable)
                            m().toString();
                        }

                        void lambda() {
                            Runnable r =
                                    () -> {
                                        if (Outer.this.m() != null) {
                                            // :: error: (dereference.of.nullable)
                                            m().toString();
                                        }
                                        if (m() != null) {
                                            this.m().toString();
                                            needM();
                                        }
                                    };
                        }
                    };
        }

        void local() {
            class Local extends Base {
                void u() {
                    if (Outer.this.hasM()) {
                        // :: error: (dereference.of.nullable)
                        this.m().toString();
                    }
                }
            }
        }

        static class StaticNested extends Base {
            void u() {
                if (m() != null) {
                    needM();
                    this.m().toString();
                }
            }
        }
    }

    interface I {
        @Pure
        @Nullable Object im();

        @SideEffectFree
        @RequiresNonNull("im()")
        default void needIm() {}

        default void inDefaultMethod() {
            if (im() != null) {
                needIm();
                this.im().toString();
            }
            Runnable r =
                    new Runnable() {
                        @Override
                        public void run() {
                            if (im() != null) {
                                needIm();
                                I.this.needIm();
                            }
                        }
                    };
        }
    }

    interface J extends I {
        default void inSubinterface() {
            if (im() != null) {
                needIm();
                this.im().toString();
            }
        }
    }

    abstract static class Impl implements J {
        void inImplementation() {
            if (im() != null) {
                needIm();
                this.needIm();
            }
        }

        class Inner {
            void enclosing() {
                if (im() != null) {
                    needIm();
                    Impl.this.needIm();
                }
            }
        }

        abstract class InnerImpl implements I {
            void outerThenThis() {
                if (Impl.this.im() != null) {
                    // :: error: (contracts.precondition.not.satisfied)
                    needIm();
                }
            }
        }
    }

    static class Generic<T> extends Base {
        class GenericInner<S> extends Base {
            void outerThenThis() {
                if (Generic.this.m() != null) {
                    // :: error: (dereference.of.nullable)
                    m().toString();
                    Generic.this.needM();
                }
            }

            void same() {
                if (m() != null) {
                    needM();
                    this.needM();
                }
            }
        }

        class PlainInner {
            void enclosing() {
                if (m() != null) {
                    needM();
                    Generic.this.needM();
                    Generic.this.m().toString();
                }
            }
        }
    }

    static class Created {
        @EnsuresNonNull("#1.m()")
        Created(Base b) {
            if (b.m() == null) {
                throw new RuntimeException();
            }
        }
    }

    static class Creator extends Base {
        void create() {
            new Created(this);
            m().toString();
        }

        class Inner extends Base {
            void createThis() {
                new Created(this);
                m().toString();
            }

            void createThisUseOuter() {
                new Created(this);
                // :: error: (dereference.of.nullable)
                Creator.this.m().toString();
            }

            void createOuter() {
                new Created(Creator.this);
                Creator.this.m().toString();
            }
        }

        class PlainInner {
            void createOuter() {
                new Created(Creator.this);
                m().toString();
            }
        }
    }
}
