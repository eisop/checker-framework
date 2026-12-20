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

// The enclosing instance of a superclass constructor invocation must have the type arguments of the
// enclosing type of the superclass. The constructor is that of the superclass, so its parameter
// types do not depend on the type of the enclosing instance.
class EisopIssue2446Enclosing extends EisopIssue2446Outer<@Nullable String> {
    EisopIssue2446Enclosing() {
        super(null);
    }

    // The implicit enclosing instance, EisopIssue2446Enclosing.this, is an
    // EisopIssue2446Outer<@Nullable String>.
    class Explicit extends EisopIssue2446Outer<String>.Inner {
        Explicit() {
            // :: error: (enclosingexpr.type.incompatible)
            super("");
        }
    }

    class Qualified extends Inner {
        Qualified(EisopIssue2446Outer<String> o) {
            // :: error: (enclosingexpr.type.incompatible)
            o.super(null);
        }
    }

    // A static nested class has no enclosing instance; Inner is the member of this class.
    static class StaticNested extends Inner {
        StaticNested(EisopIssue2446Enclosing e) {
            e.super(null);
        }

        void use() {
            // :: error: (dereference.of.nullable)
            get().length();
        }
    }

    // No enclosing instance of an inner class of a static nested class is a subclass of
    // EisopIssue2446Outer; Inner is the member of the lexically enclosing class.
    static class StaticHolder {
        class InHolder extends Inner {
            InHolder(EisopIssue2446Enclosing e) {
                e.super(null);
            }

            void use() {
                // :: error: (dereference.of.nullable)
                get().length();
            }
        }
    }

    class TypeVariable extends Inner {
        <T extends EisopIssue2446Outer<String>> TypeVariable(T o) {
            // :: error: (enclosingexpr.type.incompatible)
            o.super(null);
        }
    }

    class QualifiedOk extends Inner {
        QualifiedOk(EisopIssue2446Outer<@Nullable String> o) {
            o.super(null);
        }
    }
}

// A superclass named through two levels: Mid as a member of EisopIssue2446MidSub is
// EisopIssue2446Mid<@Nullable String>.Mid.
class EisopIssue2446Mid<V extends @Nullable Object> {
    V f;

    EisopIssue2446Mid(V v) {
        f = v;
    }

    class Mid {
        class Deep {
            V get() {
                return f;
            }
        }
    }
}

class EisopIssue2446MidSub extends EisopIssue2446Mid<@Nullable String> {
    EisopIssue2446MidSub() {
        super(null);
    }
}

class EisopIssue2446Deeper extends EisopIssue2446MidSub.Mid.Deep {
    EisopIssue2446Deeper(EisopIssue2446MidSub s) {
        s.new Mid().super();
    }

    void use() {
        // :: error: (dereference.of.nullable)
        get().length();
    }
}

// Inner as a member of EisopIssue2446Enclosing is EisopIssue2446Outer<@Nullable String>.Inner.
class EisopIssue2446Top extends EisopIssue2446Enclosing.Inner {
    EisopIssue2446Top(EisopIssue2446Enclosing e) {
        e.super(null);
    }

    void use() {
        // :: error: (dereference.of.nullable)
        get().length();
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
