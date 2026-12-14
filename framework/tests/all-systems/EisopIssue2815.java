// An inner class instance creation whose enclosing instance was itself created through an enclosing
// instance of a type variable or intersection type. javac's type of such a creation is a member
// type of a raw type. javac erases the generic methods of such a creation and of u.new One().

import java.io.Serializable;
import java.util.Collections;
import java.util.function.Function;

@SuppressWarnings("unchecked") // javac types the nested instance creations as raw
public class EisopIssue2815 {
    static class Outer<V> {
        V f;

        Outer(V f) {
            this.f = f;
        }

        class One {
            <M extends V> M pick(M m) {
                return m;
            }

            <M> M any(M m) {
                return m;
            }
        }

        class Inner {
            class Deeper {
                V h;

                Deeper() {
                    h = f;
                }

                Deeper(V v) {
                    h = v;
                }

                V dget() {
                    return f;
                }

                void dset(V v) {}

                <M extends V> M pick(M m) {
                    return m;
                }

                <M> M any(M m) {
                    return m;
                }

                class Deepest {
                    V zget() {
                        return f;
                    }
                }
            }

            class GDeeper<X> {
                V gget() {
                    return f;
                }
            }
        }

        class SubInner extends Inner {}
    }

    @SuppressWarnings("rawtypes")
    static class SubRaw extends Outer {
        SubRaw(Object f) {
            super(f);
        }
    }

    static <T> T id(T t) {
        return t;
    }

    <U extends Outer<String>> void genericMethods(U u, String s, Integer i) {
        Object o1 = u.new Inner().new Deeper().pick(s);
        Object o2 = id(u.new Inner().new Deeper().pick(s));
        Object o3 = id(u.new Inner().new Deeper().any(i));
        Object o4 = Collections.singletonList(u.new Inner().new Deeper().any(i));
        Function<String, Object> f1 = u.new Inner().new Deeper()::pick;
        Object o5 = u.new One().pick(s);
        Object o6 = id(u.new One().pick(s));
        Object o7 = id(u.new One().any(i));
        Object o8 = Collections.singletonList(u.new One().any(i));
        Function<String, Object> f2 = u.new One()::pick;
    }

    <U extends Outer<String>> void typeVariable(U u, String s) {
        Object o1 = u.new Inner().new Deeper().dget();
        Object o2 = u.new Inner().new Deeper().h;
        Object o3 = u.new Inner().new Deeper(s).new Deepest().zget();
        Object o4 = u.new SubInner().new Deeper().dget();
        u.new Inner().new Deeper().dset(s);
        u.new Inner().new Deeper().h = s;
        Outer<String>.Inner.Deeper d = u.new Inner().new Deeper();
        Object o5 = u.new Inner().new Deeper() {}.dget();
    }

    <U extends Outer<String> & Serializable> void intersection(U u, String s) {
        Object o1 = u.new Inner().new Deeper().dget();
        Object o2 = u.new Inner().new Deeper(s).new Deepest().zget();
        u.new Inner().new Deeper().dset(s);
    }

    <U extends Outer<? extends String>> void wildcardBound(U u) {
        Object o1 = u.new Inner().new Deeper().dget();
        Object o2 = u.new Inner().new Deeper().new Deepest().zget();
    }

    @SuppressWarnings("rawtypes")
    <U extends Outer, S extends SubRaw> void raw(U u, S s) {
        Object o1 = u.new Inner().new Deeper().dget();
        Object o2 = s.new Inner().new Deeper().dget();
        Object o3 = u.new Inner().new GDeeper().gget();
    }
}
