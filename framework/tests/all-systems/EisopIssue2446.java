// An inner class that is a subclass of its own outer class: the type variable of the outer class
// has one type argument in the enclosing type and a different one in the superclass.

class EisopIssue2446<V> {
    V field;

    EisopIssue2446(V v) {
        field = v;
    }

    V get() {
        return field;
    }

    class Inner extends EisopIssue2446<EisopIssue2446<V>> {
        V outerV;

        Inner(EisopIssue2446<V> p, V v) {
            super(p);
            outerV = v;
        }

        // Members of Inner: V is the type argument of the enclosing type.
        EisopIssue2446<V> m() {
            return m();
        }

        V useOuterV(EisopIssue2446<V>.Inner other) {
            V v1 = this.outerV;
            V v2 = other.outerV;
            return other.useOuterV(this);
        }

        // Inherited members: V is the type argument of the superclass.
        EisopIssue2446<V> inherited() {
            EisopIssue2446<V> f = field;
            EisopIssue2446<V> g = this.get();
            return get();
        }

        // Members of the enclosing instance.
        V enclosing() {
            V f = EisopIssue2446.this.field;
            return EisopIssue2446.this.get();
        }
    }

    EisopIssue2446<V> client(Inner i) {
        V v = i.outerV;
        EisopIssue2446<V> f = i.field;
        EisopIssue2446<V> g = i.get();
        return i.m();
    }

    static EisopIssue2446<String> client2(EisopIssue2446<String>.Inner i) {
        String v = i.outerV;
        EisopIssue2446<String> f = i.field;
        EisopIssue2446<String> g = i.get();
        return i.m();
    }
}

class EisopIssue2446A<T> {
    class B {
        T f;

        B(T t) {
            f = t;
        }

        T getT() {
            return f;
        }
    }
}

// The enclosing instance of the superclass is the enclosing instance of the subclass.
class EisopIssue2446C extends EisopIssue2446A<String> {
    class D extends B {
        D() {
            super("");
        }

        String m() {
            String s = f;
            return getT();
        }
    }

    String client(D d) {
        String s = d.f;
        return d.getT();
    }
}

// The enclosing type of the superclass is only known from the extends clause.
class EisopIssue2446E extends EisopIssue2446A<String>.B {
    EisopIssue2446E(EisopIssue2446A<String> a) {
        a.super("");
    }

    String m() {
        String s = f;
        return getT();
    }

    static String client(EisopIssue2446E e) {
        String s = e.f;
        return e.getT();
    }
}
