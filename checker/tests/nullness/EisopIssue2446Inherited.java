// The superclass of a class that extends an inner class of a generic superclass has the type
// argument of that superclass, not the defaulted type argument of the Java type.

import org.checkerframework.checker.nullness.qual.Nullable;

class EisopIssue2446Outer<V extends @Nullable Object> {
    V f;

    EisopIssue2446Outer(V v) {
        f = v;
    }

    class Inner {
        V outerV;

        Inner(V v) {
            outerV = v;
        }

        V get() {
            return f;
        }
    }
}

public class EisopIssue2446Inherited extends EisopIssue2446Outer<@Nullable String> {
    EisopIssue2446Inherited() {
        super(null);
    }

    class SubInner extends Inner {
        SubInner() {
            super(null);
        }

        void use() {
            // :: error: (dereference.of.nullable)
            get().length();
            // :: error: (dereference.of.nullable)
            outerV.length();
        }
    }

    static void client(SubInner s) {
        // :: error: (dereference.of.nullable)
        s.get().length();
        // :: error: (dereference.of.nullable)
        s.outerV.length();
    }

    void local() {
        class Local extends Inner {
            Local() {
                super(null);
            }

            void use() {
                // :: error: (dereference.of.nullable)
                get().length();
            }
        }
    }

    static void explicitEnclosingInstance(EisopIssue2446Outer<@Nullable String> on) {
        on.new Inner(null) {
            void use() {
                // :: error: (dereference.of.nullable)
                get().length();
            }
        };
    }

    static void nonNullEnclosingInstance(EisopIssue2446Outer<String> on) {
        on.new Inner("") {
            void use() {
                get().length();
                outerV.length();
            }
        };
        // :: error: (argument.type.incompatible)
        on.new Inner(null);
    }
}

class EisopIssue2446NonNull extends EisopIssue2446Outer<String> {
    EisopIssue2446NonNull() {
        super("");
    }

    class SubInner extends Inner {
        SubInner() {
            // :: error: (argument.type.incompatible)
            super(null);
        }

        void use() {
            get().length();
            outerV.length();
        }
    }
}

// Two levels: Deeper is an inner class of Inner, which extends its own outer class.
class EisopIssue2446Deep<V extends @Nullable Object> {
    V f;

    EisopIssue2446Deep(V v) {
        f = v;
    }

    class Inner extends EisopIssue2446Deep<EisopIssue2446Deep<V>> {
        V o;

        Inner(EisopIssue2446Deep<V> p, V v) {
            super(p);
            o = v;
        }

        V m() {
            return o;
        }

        class Deeper extends Inner {
            Deeper(EisopIssue2446Deep<EisopIssue2446Deep<V>> p, EisopIssue2446Deep<V> q) {
                super(p, q);
            }

            V ov() {
                return EisopIssue2446Deep.Inner.this.o;
            }
        }
    }

    static void client(EisopIssue2446Deep<@Nullable String>.Inner.Deeper d) {
        // :: error: (dereference.of.nullable)
        d.o.f.length();
        // :: error: (dereference.of.nullable)
        d.m().f.length();
        // :: error: (dereference.of.nullable)
        d.ov().length();
        d.o.toString();
        d.f.toString();
    }
}
