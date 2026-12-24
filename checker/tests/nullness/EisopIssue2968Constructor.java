// A contract on a constructor can be about the new object, as `this.f`, or about its enclosing
// instance, as `Outer.this.f`. In `i.new Inner()`, the enclosing instance is `i`, also if `i` is an
// Inner itself. The new object cannot be named at the invocation, so a contract about it must not
// apply to `i` or to the `this` of the caller. Each error is a NullPointerException at run time.

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

public class EisopIssue2968Constructor {
    @Nullable Object f;
    @Nullable Object g;

    static class TopLevel {
        @Nullable Object f;

        TopLevel() {}

        @EnsuresNonNull("this.f")
        TopLevel(int i) {
            this.f = new Object();
        }

        // The new object is not `this`.
        void newObject() {
            new TopLevel(1);
            // :: error: (dereference.of.nullable)
            f.toString();
        }
    }

    class Inner extends EisopIssue2968Constructor {
        @EnsuresNonNull("this.f")
        Inner(int own) {
            this.f = new Object();
        }

        @EnsuresNonNull("Inner.this.f")
        Inner(long ownQualified) {
            this.f = new Object();
        }

        @EnsuresNonNull("f")
        Inner(char ownUnqualified) {
            f = new Object();
        }

        @EnsuresNonNull("EisopIssue2968Constructor.this.f")
        Inner(String outer) {
            EisopIssue2968Constructor.this.f = new Object();
        }

        @EnsuresNonNull({"this.f", "EisopIssue2968Constructor.this.g"})
        Inner(Object both) {
            this.f = new Object();
            EisopIssue2968Constructor.this.g = new Object();
        }

        @EnsuresNonNull("#1.f")
        Inner(EisopIssue2968Constructor p, int parameter) {
            p.f = new Object();
        }

        void implicitOwn() {
            new Inner(1);
            // :: error: (dereference.of.nullable)
            f.toString();
        }

        // Inner inherits the member class Inner, so the enclosing instance is `this`.
        void implicitOuter() {
            new Inner("");
            f.toString();
        }

        void implicitOuterNotOuterThis() {
            new Inner("");
            // :: error: (dereference.of.nullable)
            EisopIssue2968Constructor.this.f.toString();
        }

        void explicitThisOwn() {
            this.new Inner(1);
            // :: error: (dereference.of.nullable)
            f.toString();
        }

        void explicitThisOuter() {
            this.new Inner("");
            f.toString();
        }
    }

    static void own(Inner i) {
        i.new Inner(1);
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void ownQualified(Inner i) {
        i.new Inner(1L);
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void ownUnqualified(Inner i) {
        i.new Inner('c');
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void outer(Inner i) {
        i.new Inner("");
        i.f.toString();
    }

    static void bothOuter(Inner i) {
        i.new Inner(new Object());
        i.g.toString();
    }

    static void bothOwn(Inner i) {
        i.new Inner(new Object());
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void anonymousOwn(Inner i) {
        i.new Inner(1) {};
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static void anonymousOuter(Inner i) {
        i.new Inner("") {};
        i.f.toString();
    }

    // The enclosing instance is not a parameter of the constructor of Inner.
    static void anonymousParameter(Inner i, EisopIssue2968Constructor p) {
        i.new Inner(p, 1) {};
        p.f.toString();
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    static <T extends Inner> void typeVariableOwn(T i) {
        i.new Inner(1);
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    void implicitInOuter() {
        new Inner("");
        f.toString();
    }

    // A local class captures the lexically enclosing instance, also where it is instantiated or
    // extended in a subclass of the enclosing class. The same holds for a member of a local class.
    void localClasses() {
        class Local {
            @Nullable Object h;

            @EnsuresNonNull("EisopIssue2968Constructor.this.f")
            Local() {
                EisopIssue2968Constructor.this.f = new Object();
            }

            @EnsuresNonNull("EisopIssue2968Constructor.this.f")
            void method() {
                EisopIssue2968Constructor.this.f = new Object();
            }

            class Member {
                @EnsuresNonNull("Local.this.h")
                Member() {
                    Local.this.h = new Object();
                }
            }

            class LocalSub extends Local {
                void memberWrongInstance() {
                    new Member();
                    // :: error: (dereference.of.nullable)
                    this.h.toString();
                }

                void memberCorrectInstance() {
                    new Member();
                    Local.this.h.toString();
                }
            }
        }

        class Sub extends EisopIssue2968Constructor {
            void wrongInstance() {
                new Local();
                // :: error: (dereference.of.nullable)
                this.f.toString();
            }

            void correctInstance() {
                new Local();
                EisopIssue2968Constructor.this.f.toString();
            }

            void anonymousWrongInstance() {
                new Local() {};
                // :: error: (dereference.of.nullable)
                this.f.toString();
            }

            void anonymousCorrectInstance() {
                new Local() {};
                EisopIssue2968Constructor.this.f.toString();
            }

            // The enclosing instance of the member class Inner is `this`.
            void anonymousMember() {
                new Inner("") {};
                this.f.toString();
            }

            class SubLocal extends Local {
                void methodWrongInstance() {
                    method();
                    // :: error: (dereference.of.nullable)
                    Sub.this.f.toString();
                }

                void methodCorrectInstance() {
                    method();
                    EisopIssue2968Constructor.this.f.toString();
                }
            }
        }
    }

    // A local class in a static method has no enclosing instance.
    static void localInStaticMethod() {
        class Local {
            @Nullable Object h;

            @EnsuresNonNull("this.h")
            Local() {
                this.h = new Object();
            }

            void newObject() {
                this.h = null;
                new Local();
                // :: error: (dereference.of.nullable)
                this.h.toString();
            }
        }
    }
}
